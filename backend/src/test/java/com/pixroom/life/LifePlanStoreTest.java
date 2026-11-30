package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.pet.MemoryTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class LifePlanStoreTest {
    @Test
    void rejectsModelOutputWhenOneOfItsSourcesExpiredDuringGeneration() {
        var jdbc = LifeTestSupport.h2("planstore-expired-evidence");
        var repository = new LifeRepository(jdbc);
        var clock = new LifeTestSupport.MutableClock(Instant.parse("2026-11-05T03:00:00Z"));
        repository.ensureRuntime(3L, clock.millis());
        var sources = MemoryTestSupport.passingSources();
        when(sources.allowed(eq(3L), any())).thenReturn(false);
        var store = new LifePlanStore(repository, LifeTestSupport.props(), new ObjectMapper(), clock, sources);
        var plan = new PlanValidator.ValidatedPlan("想等一会。", "INTENTION", List.of(), List.of(), "等待",
                List.of(new PlanValidator.PlannedStep("WAIT", null, null, null, 30)));
        assertThat(store.accept(3L, LifeTestSupport.context(1), plan, false)).isNull();
        assertThat(repository.findActiveThought(3L, clock.millis())).isNull();
    }

    @Test
    void expiredWorkerCannotAcceptAfterLeaseIsReclaimed() {
        var jdbc = LifeTestSupport.h2("lease-fencing");
        var repository = new LifeRepository(jdbc);
        var clock = new LifeTestSupport.MutableClock(Instant.parse("2026-11-05T03:00:00Z"));
        long now = clock.millis();
        repository.ensureRuntime(3L, now);
        assertThat(repository.claimLease(3L, "old", now, now + 1)).isTrue();
        assertThat(repository.claimLease(3L, "new", now + 2, now + 90000)).isTrue();
        var store = new LifePlanStore(repository, LifeTestSupport.props(), new ObjectMapper(), clock, com.pixroom.pet.MemoryTestSupport.passingSources());
        var plan = new PlanValidator.ValidatedPlan("想一想。", "REFLECTION", List.of(), List.of(), null, List.of());
        assertThat(store.accept(3L, LifeTestSupport.context(1), plan, false, "old")).isNull();
        assertThat(repository.findActiveThought(3L, now)).isNull();
        repository.releaseLease(3L, "old");
        assertThat(repository.findRuntime(3L).leaseOwner()).isEqualTo("new");
        assertThat(store.accept(3L, LifeTestSupport.context(1), plan, false, "new")).isNotNull();
    }

    @Test
    void actionPlanRetainsContextEvidenceEvenWhenModelOmitsReferences() {
        JdbcTemplate jdbc = LifeTestSupport.h2("planstore-full-evidence");
        LifeRepository repository = new LifeRepository(jdbc);
        LifeTestSupport.MutableClock clock =
                new LifeTestSupport.MutableClock(Instant.parse("2026-11-05T03:00:00Z"));
        repository.ensureRuntime(3L, clock.millis());
        LifePlanStore store = new LifePlanStore(repository, LifeTestSupport.props(), new ObjectMapper(), clock, com.pixroom.pet.MemoryTestSupport.passingSources());
        var plan = new PlanValidator.ValidatedPlan(
                "想回家看看灯。", "INTENTION", List.of(), List.of(), "回家",
                List.of(new PlanValidator.PlannedStep("TRAVEL", "HOME", null, null, null)));
        var accepted = store.accept(3L, LifeTestSupport.context(1), plan, false);
        assertThat(repository.findEvidenceOwners(3L, "MEMORY", 18L))
                .containsExactlyInAnyOrder(new LifeRepository.EvidenceOwner("THOUGHT", accepted.thoughtId()),
                        new LifeRepository.EvidenceOwner("PLAN", accepted.planId()));
    }

    @Test
    void reflectionWithoutPlanUsesLevelIntervalFloor() {
        JdbcTemplate jdbc = LifeTestSupport.h2("planstore-reflection");
        LifeRepository repository = new LifeRepository(jdbc);
        LifeTestSupport.MutableClock clock =
                new LifeTestSupport.MutableClock(Instant.parse("2026-11-05T03:00:00Z"));
        repository.ensureRuntime(3L, clock.millis());
        repository.setActivityLevel(3L, "QUIET", clock.millis());
        LifePlanStore store = new LifePlanStore(repository, LifeTestSupport.props(),
                new ObjectMapper(), clock, com.pixroom.pet.MemoryTestSupport.passingSources());
        PlanValidator.ValidatedPlan reflection = new PlanValidator.ValidatedPlan(
                "今天就这样慢慢过。", "REFLECTION", List.of(), List.of(), "发一会儿呆", List.of());

        LifePlanStore.Accepted accepted = store.accept(3L, LifeTestSupport.context(1), reflection, false);

        assertThat(accepted).isNotNull();
        assertThat(accepted.planId()).isNull();
        // 即使模型没有自报引用，也必须记录实际提供给它的记忆与事件。
        assertThat(repository.findEvidenceOwners(3L, "MEMORY", 18L))
                .contains(new LifeRepository.EvidenceOwner("THOUGHT", accepted.thoughtId()));
        assertThat(repository.findEvidenceOwners(3L, "EVENT", 321L))
                .contains(new LifeRepository.EvidenceOwner("THOUGHT", accepted.thoughtId()));
        assertThat(repository.findEvidenceOwners(4L, "MEMORY", 18L)).isEmpty();
        assertThat(repository.findRuntime(3L).nextWakeAt())
                .isEqualTo(clock.millis() + 1_200_000L);
    }
}
