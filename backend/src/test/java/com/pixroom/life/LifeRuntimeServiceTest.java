package com.pixroom.life;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class LifeRuntimeServiceTest {

    @Test
    void deletingSourceMemoryCancelsDependentThoughtAndPlanButKeepsOtherData() {
        JdbcTemplate jdbc = LifeTestSupport.h2("runtime-evidence");
        LifeRepository repository = new LifeRepository(jdbc);
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T04:00:00Z"), ZoneOffset.UTC);
        LifeRuntimeService service = new LifeRuntimeService(repository, LifeTestSupport.props(), clock);
        long now = clock.millis();
        service.ensure(7L);
        long thoughtId = repository.insertThought(7L, "想再看看那盏灯。", "INTENTION", "MODEL",
                "xiaojing-v1", now, now + 3_600_000);
        long planId = repository.insertPlan(7L, thoughtId, "看看灯", "MODEL", 1, 12,
                now, now + 1_800_000);
        repository.linkThoughtPlan(thoughtId, planId);
        repository.insertEvidence(7L, "THOUGHT", thoughtId, "MEMORY", 18L, now);
        repository.insertEvidence(7L, "PLAN", planId, "MEMORY", 18L, now);
        repository.insertEvidence(7L, "PLAN", planId, "MEMORY", 19L, now);
        repository.insertEvidence(7L, "THOUGHT", thoughtId, "EVENT", 321L, now);

        service.memoryDeleted(7L, 18L);

        assertThat(repository.findThought(thoughtId).status()).isEqualTo("CANCELLED");
        assertThat(repository.findPlan(planId).status()).isEqualTo("CANCELLED");
        assertThat(repository.findEvidenceOwners(7L, "MEMORY", 18L)).isEmpty();
        assertThat(repository.findEvidenceOwners(7L, "MEMORY", 19L)).hasSize(1);
        assertThat(repository.findEvidenceOwners(7L, "EVENT", 321L)).hasSize(1);
        assertThat(repository.findRuntime(7L).contextRevision()).isEqualTo(2);
    }

    @Test
    void directWorldChangeCancelsAutonomousPlanInsteadOfLettingItContinueElsewhere() {
        JdbcTemplate jdbc = LifeTestSupport.h2("runtime-world-change");
        LifeRepository repository = new LifeRepository(jdbc);
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T04:00:00Z"), ZoneOffset.UTC);
        LifeRuntimeService service = new LifeRuntimeService(repository, LifeTestSupport.props(), clock);
        long now = clock.millis();
        service.ensure(9L);
        long thoughtId = repository.insertThought(9L, "想回家看看。", "INTENTION", "MODEL",
                "xiaojing-v1", now, now + 3_600_000);
        long planId = repository.insertPlan(9L, thoughtId, "回家", "MODEL", 1, 12,
                now, now + 1_800_000);
        repository.linkThoughtPlan(thoughtId, planId);
        repository.updateAfterRun(9L, planId, now, now, now);
        long revision = repository.findRuntime(9L).contextRevision();

        service.userChanged(9L, "world");

        assertThat(repository.findPlan(planId).status()).isEqualTo("CANCELLED");
        assertThat(repository.findThought(thoughtId).status()).isEqualTo("CANCELLED");
        assertThat(repository.findRuntime(9L).activePlanId()).isNull();
        assertThat(repository.findRuntime(9L).contextRevision()).isEqualTo(revision + 1);
    }

    @Test
    void pausedUserActionGetsOneTickButNoNewRevision() {
        JdbcTemplate jdbc = LifeTestSupport.h2("runtime-paused");
        LifeRepository repository = new LifeRepository(jdbc);
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T04:00:00Z"), ZoneOffset.UTC);
        LifeRuntimeService service = new LifeRuntimeService(repository, LifeTestSupport.props(), clock);
        long now = clock.millis();
        service.ensure(10L);
        repository.setEnabled(10L, false, now + 86_400_000L, now);
        repository.setNextWake(10L, now + 86_400_000L, now);
        long revision = repository.findRuntime(10L).contextRevision();

        service.userChanged(10L, "world");

        assertThat(repository.findRuntime(10L).nextWakeAt()).isEqualTo(now + 3_000L);
        assertThat(repository.findRuntime(10L).contextRevision()).isEqualTo(revision);
    }

    @Test
    void markingSeenDoesNotWakeThePlannerAndUserChangesDo() {
        JdbcTemplate jdbc = LifeTestSupport.h2("runtime-wake");
        LifeRepository repository = new LifeRepository(jdbc);
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T04:00:00Z"), ZoneOffset.UTC);
        LifeRuntimeService service = new LifeRuntimeService(repository, LifeTestSupport.props(), clock);
        long now = clock.millis();
        service.markSeen(8L);
        assertThat(repository.findRuntime(8L).nextWakeAt())
                .isEqualTo(now + LifeActivityLevel.NORMAL.planningMinIntervalMs());
        assertThat(repository.findRuntime(8L).contextRevision()).isEqualTo(1);

        service.userChanged(8L, "room-edit");
        assertThat(repository.findRuntime(8L).contextRevision()).isEqualTo(2);
        assertThat(repository.findRuntime(8L).lastSeenAt()).isEqualTo(now);
    }
}
