package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.world.HomeLayoutProvider;
import com.pixroom.world.LifeBridge;
import com.pixroom.world.WorldLayouts;
import com.pixroom.world.WorldRepository;
import com.pixroom.world.WorldService;
import com.pixroom.world.WorldState;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LifeCoordinatorTest {

    private static final long USER = 1L;

    private record Fixture(JdbcTemplate jdbc, LifeRepository repository, WorldService world,
                           PetLifeService life, LifeCoordinator coordinator,
                           LifeContextBuilder contextBuilder, LifePlanner planner,
                           PlanValidator validator, LifePlanStore planStore,
                           LifeTestSupport.MutableClock clock) {
    }

    private Fixture fixture(String name) {
        return fixture(name, true);
    }

    private Fixture fixture(String name, boolean modelAvailable) {
        JdbcTemplate jdbc = LifeTestSupport.h2(name);
        ObjectMapper json = new ObjectMapper();
        LifeTestSupport.MutableClock clock = new LifeTestSupport.MutableClock(Instant.parse("2026-11-05T03:00:00Z"));
        LifeRepository repository = new LifeRepository(jdbc);
        HomeLayoutProvider home = mock(HomeLayoutProvider.class);
        when(home.load(anyLong())).thenAnswer(invocation -> WorldLayouts.homeFallback());
        PetLifeService life = mock(PetLifeService.class);
        when(life.recent(anyLong(), anyInt())).thenReturn(List.of());
        AtomicLong eventIds = new AtomicLong(100);
        when(life.recordWorldEvent(anyLong(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> new PetLifeEventVO(eventIds.incrementAndGet(),
                        invocation.getArgument(1), invocation.getArgument(2), "WORLD",
                        invocation.getArgument(3), invocation.getArgument(4), null, LocalDateTime.now()));
        LifeBridge bridge = new LifeBridge() {
            @Override public boolean aiManaged(long userId) { return true; }
            @Override public void userChanged(long userId, String reason) { }
        };
        WorldService world = new WorldService(new WorldRepository(jdbc, json), home, life, clock, bridge);
        initWorld(jdbc, json, clock);
        LifeRuntimeService runtimeService = mock(LifeRuntimeService.class);
        ModelAvailability availability = mock(ModelAvailability.class);
        when(availability.available(USER)).thenReturn(modelAvailable);
        LifeContextBuilder contextBuilder = mock(LifeContextBuilder.class);
        LifePlanner planner = mock(LifePlanner.class);
        PlanValidator validator = mock(PlanValidator.class);
        LifePlanStore planStore = mock(LifePlanStore.class);
        ActionExecutor executor = new ActionExecutor(repository, world, json, clock,
                com.pixroom.pet.MemoryTestSupport.passingSources());
        LifeCoordinator coordinator = new LifeCoordinator(LifeTestSupport.props(), repository,
                runtimeService, availability, world, contextBuilder, planner, validator, planStore,
                executor, json, clock);
        return new Fixture(jdbc, repository, world, life, coordinator, contextBuilder, planner,
                validator, planStore, clock);
    }

    private void initWorld(JdbcTemplate jdbc, ObjectMapper json, LifeTestSupport.MutableClock clock) {
        WorldState state = new WorldState();
        state.version = 1;
        state.actor.scene = "BEACH";
        state.actor.state = "IDLE";
        state.actor.x = 8;
        state.actor.y = 5;
        state.actor.activity = "REST";
        state.actor.activityLabel = "歇一会儿";
        state.actor.nextDecisionAt = clock.millis() + 30_000;
        state.lastReconciledAt = clock.millis();
        new WorldRepository(jdbc, json).initialize(USER, state);
    }

    private void activePlan(Fixture fixture, String... stepPayloads) {
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setNextWake(USER, now, now);
        long thoughtId = fixture.repository().insertThought(USER, "想回家看看。", "INTENTION",
                "MODEL", "xiaojing-v1", now, now + 3_600_000);
        long planId = fixture.repository().insertPlan(USER, thoughtId, "回家看看", "MODEL",
                7, 12, now, now + 1_800_000);
        fixture.repository().linkThoughtPlan(thoughtId, planId);
        int index = 1;
        for (String payload : stepPayloads) {
            String type = payload.contains("waitSeconds") ? "WAIT"
                    : payload.contains("scene") ? "TRAVEL" : "ACTIVITY";
            fixture.repository().insertStep(planId, USER, index++, type, payload);
        }
        fixture.repository().updateAfterRun(USER, planId, now, now, now);
    }

    @Test
    void realTravelFromBeachToHomeThenActivityWritesEventsAndCompletesPlan() {
        Fixture fixture = fixture("coord-success");
        activePlan(fixture, "{\"scene\":\"HOME\"}", "{\"activity\":\"REST\"}");
        LifeRepository repository = fixture.repository();
        long planId = repository.findActivePlan(USER).id();

        fixture.coordinator().process(USER);
        assertThat(fixture.world().get(USER).actor().state).isEqualTo("TRAVELING");
        assertThat(repository.findPlan(planId).status()).isEqualTo("RUNNING");
        assertThat(repository.findSteps(planId).get(0).status()).isEqualTo("RUNNING");

        fixture.clock().plus(45_000);
        fixture.coordinator().process(USER);
        assertThat(fixture.world().get(USER).actor().scene).isEqualTo("HOME");
        assertThat(repository.findSteps(planId).get(0).status()).isEqualTo("SUCCEEDED");
        assertThat(repository.findSteps(planId).get(1).status()).isEqualTo("RUNNING");
        assertThat(repository.findPlan(planId).status()).isEqualTo("RUNNING");

        fixture.clock().plus(120_000);
        fixture.coordinator().process(USER);
        assertThat(repository.findPlan(planId).status()).isEqualTo("SUCCEEDED");
        assertThat(repository.findSteps(planId)).extracting(LifeRepository.Step::status)
                .containsExactly("SUCCEEDED", "SUCCEEDED");
        assertThat(repository.findRuntime(USER).activePlanId()).isNull();
        ArgumentCaptor<String> scenes = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> types = ArgumentCaptor.forClass(String.class);
        verify(fixture.life(), atLeast(2)).recordWorldEvent(anyLong(), scenes.capture(), types.capture(),
                anyString(), anyString(), anyString());
        assertThat(scenes.getAllValues()).contains("HOME");
        assertThat(types.getAllValues()).contains("TRAVEL", "REST");
        assertThat(repository.findSteps(planId)).allMatch(step -> step.resultEventId() != null);
    }

    @Test
    void idlePlannerWaitsForRealTravelOrActivityToFinish() {
        Fixture fixture = fixture("coord-busy");
        fixture.clock().plus(1_000);
        fixture.world().activity(USER, "REST");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setNextWake(USER, now, now);

        fixture.coordinator().process(USER);

        assertThat(fixture.world().get(USER).actor().state).isEqualTo("ACTING");
        assertThat(fixture.jdbc().queryForObject("SELECT COUNT(*) FROM pet_plan", Integer.class)).isZero();
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt()).isGreaterThan(now);
    }

    @Test
    void waitOnlyPlanCompletesAfterItsDurationWithoutWorldAction() {
        Fixture fixture = fixture("coord-wait");
        activePlan(fixture, "{\"waitSeconds\":30}");
        long planId = fixture.repository().findActivePlan(USER).id();

        fixture.coordinator().process(USER);
        assertThat(fixture.repository().findPlan(planId).status()).isEqualTo("RUNNING");
        assertThat(fixture.repository().findSteps(planId).get(0).status()).isEqualTo("RUNNING");
        assertThat(fixture.world().get(USER).actor().state).isEqualTo("IDLE");

        fixture.clock().plus(31_000);
        fixture.coordinator().process(USER);
        assertThat(fixture.repository().findPlan(planId).status()).isEqualTo("SUCCEEDED");
        assertThat(fixture.repository().findSteps(planId).get(0).status()).isEqualTo("SUCCEEDED");
        verify(fixture.life(), never()).recordWorldEvent(anyLong(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void quietLevelDefersNextPlanningUntilItsOwnInterval() {
        Fixture fixture = fixture("coord-quiet");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setActivityLevel(USER, "QUIET", now);
        fixture.repository().updateAfterRun(USER, null, now, now, now);

        fixture.coordinator().process(USER);

        assertThat(fixture.repository().findRuntime(USER).nextWakeAt()).isEqualTo(now + 600_000L);
        verify(fixture.contextBuilder(), never()).buildForPlanning(USER);
        assertThat(fixture.jdbc().queryForObject("SELECT COUNT(*) FROM pet_plan", Integer.class)).isZero();
    }

    @Test
    void runningSharedActivitySkipsPlanningAndResumesAfterCancellation() {
        Fixture fixture = fixture("coord-shared-activity");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setActivityLevel(USER, "LIVELY", now);
        fixture.repository().updateAfterRun(USER, null, now, now - 61_000L, now);
        fixture.jdbc().update("INSERT INTO shared_activity(user_id,kind,state,started_at,last_heartbeat_at,progress_json)"
                + " VALUES (?,'LISTEN','RUNNING',NOW(3),NOW(3),'{}')", USER);

        fixture.coordinator().process(USER);

        // 有 RUNNING 共同活动期间：不规划、不写计划、不冒领租约。
        verify(fixture.contextBuilder(), never()).buildForPlanning(USER);
        assertThat(fixture.jdbc().queryForObject("SELECT COUNT(*) FROM pet_plan", Integer.class)).isZero();
        assertThat(fixture.repository().findRuntime(USER).leaseOwner()).isNull();

        fixture.jdbc().update("UPDATE shared_activity SET state='CANCELLED',ended_at=NOW(3) WHERE user_id=?", USER);
        fixture.coordinator().process(USER);

        // 活动结束后自主规划恢复。
        verify(fixture.contextBuilder()).buildForPlanning(USER);
    }

    @Test
    void livelyLevelAttemptsPlanningAfterSixtySeconds() {        Fixture fixture = fixture("coord-lively");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setActivityLevel(USER, "LIVELY", now);
        fixture.repository().updateAfterRun(USER, null, now, now - 61_000L, now);

        fixture.coordinator().process(USER);

        verify(fixture.contextBuilder()).buildForPlanning(USER);
    }

    @Test
    void completedPlanSchedulesNextWakeWithCurrentLevelInterval() {
        Fixture fixture = fixture("coord-complete-quiet");
        activePlan(fixture, "{\"waitSeconds\":30}");
        long planId = fixture.repository().findActivePlan(USER).id();
        fixture.coordinator().process(USER);
        fixture.repository().setActivityLevel(USER, "QUIET", fixture.clock().millis());

        fixture.clock().plus(31_000);
        fixture.coordinator().process(USER);

        assertThat(fixture.repository().findPlan(planId).status()).isEqualTo("SUCCEEDED");
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt())
                .isEqualTo(fixture.clock().millis() + 600_000L);
    }

    @Test
    void changingLevelPersistsAndWakesWithoutTouchingRunningPlan() {
        Fixture fixture = fixture("coord-settings");
        activePlan(fixture, "{\"scene\":\"HOME\"}");
        long planId = fixture.repository().findActivePlan(USER).id();
        fixture.coordinator().process(USER);

        fixture.clock().plus(1_000);
        long wake = fixture.clock().millis();
        fixture.coordinator().updateSettings(USER, true, null, LifeActivityLevel.LIVELY);

        LifeRepository.Runtime runtime = fixture.repository().findRuntime(USER);
        assertThat(runtime.activityLevel()).isEqualTo("LIVELY");
        assertThat(runtime.nextWakeAt()).isEqualTo(wake);
        assertThat(fixture.repository().findPlan(planId).status()).isEqualTo("RUNNING");
        assertThat(fixture.repository().findSteps(planId).get(0).status()).isEqualTo("RUNNING");
    }

    @Test
    void settingsWithoutLevelKeepTheCurrentLevel() {
        Fixture fixture = fixture("coord-settings-keep");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setActivityLevel(USER, "QUIET", now);

        fixture.coordinator().updateSettings(USER, true, 24, null);

        assertThat(fixture.repository().findRuntime(USER).activityLevel()).isEqualTo("QUIET");
    }

    @Test
    void noModelStillAdvancesRealWorldActionsAndSettlesThem() {
        Fixture fixture = fixture("coord-nomodel", false);
        fixture.clock().plus(1_000);
        fixture.world().activity(USER, "REST");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setNextWake(USER, now, now);

        fixture.coordinator().process(USER);
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt()).isLessThanOrEqualTo(now + 5_000);

        fixture.clock().plus(120_000);
        fixture.coordinator().process(USER);
        assertThat(fixture.world().get(USER).actor().state).isEqualTo("IDLE");
        verify(fixture.life(), atLeast(1)).recordWorldEvent(anyLong(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt())
                .isGreaterThan(fixture.clock().millis());
    }

    @Test
    void pausedUserStillCompletesPhysicalActionWithoutPlanning() {
        Fixture fixture = fixture("coord-paused");
        fixture.clock().plus(1_000);
        fixture.world().activity(USER, "REST");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setEnabled(USER, false, now + 86_400_000L, now);
        fixture.repository().setNextWake(USER, now, now);

        fixture.coordinator().process(USER);
        fixture.clock().plus(120_000);
        fixture.coordinator().process(USER);

        assertThat(fixture.world().get(USER).actor().state).isEqualTo("IDLE");
        verify(fixture.life(), atLeast(1)).recordWorldEvent(anyLong(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        assertThat(fixture.jdbc().queryForObject("SELECT COUNT(*) FROM pet_plan", Integer.class)).isZero();
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt())
                .isGreaterThan(fixture.clock().millis() + 3_600_000L);
    }

    @Test
    void blockedStepFailsPlanWithoutFabricatingEvent() {
        Fixture fixture = fixture("coord-fail");
        activePlan(fixture, "{\"scene\":\"MOON\"}");
        long planId = fixture.repository().findActivePlan(USER).id();

        fixture.coordinator().process(USER);

        assertThat(fixture.repository().findPlan(planId).status()).isEqualTo("FAILED");
        assertThat(fixture.repository().findPlan(planId).cancelReason()).contains("未知的私人场景");
        assertThat(fixture.repository().findSteps(planId).get(0).status()).isEqualTo("FAILED");
        assertThat(fixture.repository().findRuntime(USER).activePlanId()).isNull();
        verify(fixture.life(), never()).recordWorldEvent(anyLong(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void leaseAllowsOnlyOneSchedulerAndRecoversAfterExpiry() {
        Fixture fixture = fixture("coord-lease");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setNextWake(USER, now, now);
        assertThat(fixture.repository().claimLease(USER, "a", now, now + 1_000)).isTrue();
        assertThat(fixture.repository().claimLease(USER, "b", now + 100, now + 1_000)).isFalse();
        fixture.repository().setNextWake(USER, now + 60_000, now);
        assertThat(fixture.repository().claimLease(USER, "b", now + 2_000, now + 3_000)).isTrue();
        assertThat(fixture.repository().dueUserIds(now + 100, 10)).isEmpty();
        fixture.repository().releaseLease(USER, "b");
        fixture.repository().setNextWake(USER, now + 100, now + 100);
        assertThat(fixture.repository().dueUserIds(now + 200, 10)).containsExactly(USER);
    }

    @Test
    void planStoreRejectsStaleRevisionInsteadOfOverwritingUserAction() throws Exception {
        Fixture fixture = fixture("coord-stale");
        LifeRepository repository = fixture.repository();
        long now = fixture.clock().millis();
        repository.ensureRuntime(USER, now);
        com.fasterxml.jackson.databind.JsonNode node = new ObjectMapper().readTree("""
                {"schemaVersion":1,"thought":{"text":"想回去看看那盏新灯。","kind":"INTENTION"},
                 "evidenceEventIds":[321],"evidenceMemoryIds":[18],"goal":"看看新摆的灯",
                 "steps":[{"type":"TRAVEL","scene":"HOME"},
                          {"type":"ACTIVITY","activity":"EXPLORE","targetPlacementId":"room:67"}],
                 "share":false}
                """);
        PlanValidator.Result validation = new PlanValidator(LifeTestSupport.props())
                .validate(node, LifeTestSupport.context(7));
        assertThat(validation.ok()).isTrue();
        repository.bumpRevisionAndWake(USER, now);
        LifePlanStore store = new LifePlanStore(repository, LifeTestSupport.props(),
                new ObjectMapper(), fixture.clock(), com.pixroom.pet.MemoryTestSupport.passingSources());
        LifePlanStore.Accepted accepted = store.accept(USER, LifeTestSupport.context(7),
                validation.plan(), false);
        assertThat(accepted).isNull();
        assertThat(fixture.jdbc().queryForObject("SELECT COUNT(*) FROM pet_thought", Integer.class)).isZero();
        assertThat(fixture.jdbc().queryForObject("SELECT COUNT(*) FROM pet_plan", Integer.class)).isZero();
    }

    @Test
    void pausedLevelChangeDoesNotReplayPauseSideEffects() {
        Fixture fixture = fixture("coord-paused-level");
        fixture.clock().plus(1_000);
        fixture.world().activity(USER, "REST");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setEnabled(USER, false, now + 86_400_000L, now);
        fixture.repository().setNextWake(USER, now + 3_000L, now);

        // 旧客户端仍会回传 enabled=false；状态没变时不得取消计划/停世界/把唤醒推到 +1 天。
        fixture.coordinator().updateSettings(USER, false, null, LifeActivityLevel.LIVELY);

        assertThat(fixture.repository().findRuntime(USER).activityLevel()).isEqualTo("LIVELY");
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt()).isEqualTo(now);
        assertThat(fixture.world().get(USER).actor().state).isEqualTo("ACTING");
    }

    @Test
    void changingLevelWithoutEnabledDoesNotTouchPausedState() {
        Fixture fixture = fixture("coord-paused-level-null");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setEnabled(USER, false, now + 86_400_000L, now);

        fixture.coordinator().updateSettings(USER, null, null, LifeActivityLevel.QUIET);

        assertThat(fixture.repository().findRuntime(USER).activityLevel()).isEqualTo("QUIET");
        assertThat(fixture.repository().findRuntime(USER).enabled()).isFalse();
    }

    @Test
    void resumingFromPausedStillWorksWithNullableEnabled() {
        Fixture fixture = fixture("coord-resume-nullable");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setEnabled(USER, false, now + 86_400_000L, now);

        fixture.coordinator().updateSettings(USER, true, null, null);

        assertThat(fixture.repository().findRuntime(USER).enabled()).isTrue();
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt()).isEqualTo(now);
    }

    private void idlePlannerAt(Fixture fixture, String level, long lastPlanAgoMs) {
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setActivityLevel(USER, level, now);
        fixture.repository().updateAfterRun(USER, null, now, now - lastPlanAgoMs, now);
        when(fixture.contextBuilder().buildForPlanning(USER)).thenReturn(LifeTestSupport.context(1));
        when(fixture.planner().plan(eq(USER), any(), anyInt()))
                .thenReturn(new LifePlanner.Outcome(LifePlanner.Status.LIMIT, null, "fake", 0,
                        "LIMIT", null));
    }

    @Test
    void quietLevelPassesItsDailyLimitToPlanner() {
        Fixture fixture = fixture("coord-limit-quiet");
        idlePlannerAt(fixture, "QUIET", 601_000L);

        fixture.coordinator().process(USER);

        verify(fixture.planner()).plan(eq(USER), any(), eq(12));
        assertThat(fixture.repository().findRuntime(USER).nextWakeAt())
                .isEqualTo(fixture.clock().millis() + 3_600_000L); // LIMIT 仍是 1 小时退避
    }

    @Test
    void livelyLevelPassesItsDailyLimitToPlanner() {
        Fixture fixture = fixture("coord-limit-lively");
        idlePlannerAt(fixture, "LIVELY", 61_000L);

        fixture.coordinator().process(USER);

        verify(fixture.planner()).plan(eq(USER), any(), eq(80));
    }

    @Test
    void reflectionDoesNotOverwriteNextWakeWrittenByPlanStore() throws Exception {
        Fixture fixture = fixture("coord-reflection-wake");
        long now = fixture.clock().millis();
        fixture.repository().ensureRuntime(USER, now);
        fixture.repository().setActivityLevel(USER, "QUIET", now);
        when(fixture.contextBuilder().buildForPlanning(USER)).thenReturn(LifeTestSupport.context(1));
        when(fixture.planner().plan(eq(USER), any(), anyInt()))
                .thenReturn(new LifePlanner.Outcome(LifePlanner.Status.SUCCEEDED,
                        new ObjectMapper().createObjectNode(), "fake", 0, null, null));
        PlanValidator.ValidatedPlan reflection = new PlanValidator.ValidatedPlan(
                "今天就这样慢慢过。", "REFLECTION", List.of(), List.of(), "发一会儿呆", List.of());
        when(fixture.validator().validate(any(), any()))
                .thenReturn(new PlanValidator.Result(reflection, null, null));
        // 真实 LifePlanStore 会在行锁内按最新档位写 next_wake_at；这里用它写入的值模拟最新决策。
        doAnswer(invocation -> {
            fixture.repository().setNextWake(USER, now + 300_000L, now);
            return new LifePlanStore.Accepted(1L, null, "今天就这样慢慢过。", "REFLECTION");
        }).when(fixture.planStore()).accept(eq(USER), any(), any(), eq(false), anyString());

        fixture.coordinator().process(USER);

        assertThat(fixture.repository().findRuntime(USER).nextWakeAt()).isEqualTo(now + 300_000L);
    }
}
