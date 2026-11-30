package com.pixroom.life;

import com.pixroom.common.exception.ApiException;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.world.WorldActor;
import com.pixroom.world.WorldService;
import com.pixroom.world.WorldSnapshot;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 对外生活状态：只暴露自然可观察的事实与系统连接状态，不返回完整提示词或模型内部推理。
 */
@Service
public class LifeStateService {

    private static final long TERMINAL_PLAN_VISIBLE_MS = 300_000L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    public record Connection(String state, String notice, Long nextWakeAt, Long lastRunAt,
                             Long lastFailureAt) {
    }

    public record ThoughtVO(long id, String text, String kind, String status,
                            long createdAt, long expiresAt, String personaVersion) {
    }

    public record PlanStepVO(int index, String type, String label, String status) {
    }

    public record PlanVO(long id, String goal, String status, String origin, String statusText,
                         Integer currentStep, long expiresAt, List<PlanStepVO> steps,
                         String blockedReason) {
    }

    public record LastResultVO(Long eventId, String title, String detail, LocalDateTime occurredAt) {
    }

    public record SettingsVO(boolean enabled, int backgroundWindowHours, String activityLevel,
                             int planningMinIntervalSeconds, int offlinePlanningIntervalMinutes,
                             int dailyPlanningLimit) {
    }

    public record LifeStateVO(long serverTime, long contextRevision, boolean enabled, String mode,
                              Connection connection, WorldActor actor, long worldVersion, int roomVersion,
                              ThoughtVO thought, PlanVO plan, LastResultVO lastResult,
                              SettingsVO settings, boolean requestQueued) {
    }

    private final LifeProperties properties;
    private final LifeRepository repository;
    private final LifeRuntimeService runtimeService;
    private final ModelAvailability modelAvailability;
    private final WorldService worldService;
    private final PetLifeService lifeService;
    private final Clock clock;

    public LifeStateService(LifeProperties properties, LifeRepository repository,
                            LifeRuntimeService runtimeService, ModelAvailability modelAvailability,
                            WorldService worldService, PetLifeService lifeService, Clock clock) {
        this.properties = properties;
        this.repository = repository;
        this.runtimeService = runtimeService;
        this.modelAvailability = modelAvailability;
        this.worldService = worldService;
        this.lifeService = lifeService;
        this.clock = clock;
    }

    public LifeStateVO state(long userId) {
        return state(userId, true);
    }

    public LifeStateVO snapshot(long userId) {
        return state(userId, false);
    }

    private LifeStateVO state(long userId, boolean seen) {
        long now = clock.millis();
        LifeRepository.Runtime runtime = seen ? runtimeService.markSeen(userId) : repository.findRuntime(userId);
        if (runtime == null) {
            // markSeen 已确保 runtime 存在；数据库异常时返回明确不可用状态而非伪造生活。
            LifeActivityLevel fallbackLevel = LifeActivityLevel.NORMAL;
            return new LifeStateVO(now, 0, false, "OFFLINE",
                    new Connection("OFFLINE", "生活状态暂时不可用", null, null, null),
                    null, 0, 0, null, null, null,
                    new SettingsVO(false, 24, fallbackLevel.name(),
                            fallbackLevel.planningMinIntervalSeconds(),
                            fallbackLevel.offlinePlanningIntervalMinutes(),
                            fallbackLevel.dailyPlanningLimit()), false);
        }
        WorldSnapshot snapshot = null;
        try {
            snapshot = worldService.get(userId);
        } catch (ApiException notInitialized) {
            try {
                snapshot = worldService.reconcile(userId);
            } catch (Exception ignored) {
                // 世界尚未准备好时仍返回宠物状态，不创建虚假位置。
            }
        }
        List<PetLifeEventVO> events = safeRecent(userId);
        LifeRepository.Thought thought = repository.findActiveThought(userId, now);
        LifeRepository.Plan plan = visiblePlan(userId, runtime, now);
        LifeRepository.AiRun run = repository.findLastAiRun(userId);
        LifeRepository.AiRun lastPlan = repository.findLastPlanRun(userId);
        boolean modelAvailable = modelAvailability.available(userId);
        String mode = !properties.enabled() ? "LEGACY"
                : !runtime.enabled() ? "PAUSED" : modelAvailable ? "AI" : "OFFLINE";
        boolean autonomyEnabled = properties.enabled() && runtime.enabled();
        LifeActivityLevel level = LifeActivityLevel.from(runtime.activityLevel());
        Connection connection = connection(runtime, run, lastPlan, now, modelAvailable, properties.enabled());
        return new LifeStateVO(now, runtime.contextRevision(), autonomyEnabled, mode, connection,
                snapshot == null ? null : snapshot.actor(),
                snapshot == null ? 0 : snapshot.version(),
                roomVersion(snapshot),
                thought == null ? null : new ThoughtVO(thought.id(), thought.text(), thought.kind(),
                        thought.status(), thought.createdAt(), thought.expiresAt(), thought.personaVersion()),
                plan == null ? null : planVO(plan, now),
                lastResult(userId, runtime, events, now),
                new SettingsVO(autonomyEnabled, runtime.backgroundWindowHours(), level.name(),
                        level.planningMinIntervalSeconds(), level.offlinePlanningIntervalMinutes(),
                        level.dailyPlanningLimit()),
                runtime.hasPendingRequest());
    }

    private LifeRepository.Plan visiblePlan(long userId, LifeRepository.Runtime runtime, long now) {
        LifeRepository.Plan active = repository.findActivePlan(userId);
        if (active != null) return active;
        // 用户刚提出新请求时，不再展示上一件已完成计划的旧结论，避免“她已经在做旧事”的误导。
        if (runtime.hasPendingRequest()) return null;
        LifeRepository.Plan latest = repository.findLatestPlan(userId);
        if (latest == null) return null;
        long completedAt = latest.completedAt();
        long visibleSince = completedAt > 0 ? completedAt : latest.createdAt();
        return now - visibleSince <= TERMINAL_PLAN_VISIBLE_MS ? latest : null;
    }

    private PlanVO planVO(LifeRepository.Plan plan, long now) {
        List<LifeRepository.Step> rows = repository.findSteps(plan.id());
        List<PlanStepVO> steps = rows.stream()
                .map(step -> new PlanStepVO(step.stepIndex(), step.type(),
                        StepPayloads.label(step, jsonMapper), step.status()))
                .toList();
        Integer current = rows.stream().filter(step -> "RUNNING".equals(step.status()))
                .map(LifeRepository.Step::stepIndex).findFirst().orElse(null);
        String statusText = statusText(plan, rows, now);
        return new PlanVO(plan.id(), plan.goal(), plan.status(), plan.origin(), statusText,
                current, plan.expiresAt(), steps, plan.cancelReason());
    }

    private String statusText(LifeRepository.Plan plan, List<LifeRepository.Step> steps, long now) {
        return switch (plan.status()) {
            case "PENDING" -> {
                LifeRepository.Step first = steps.isEmpty() ? null : steps.get(0);
                yield first == null ? "准备行动" : "准备" + StepPayloads.label(first, jsonMapper);
            }
            case "RUNNING" -> {
                LifeRepository.Step running = steps.stream()
                        .filter(step -> "RUNNING".equals(step.status())).findFirst().orElse(null);
                yield running == null ? "正在按计划行动" : "正在" + StepPayloads.label(running, jsonMapper);
            }
            case "SUCCEEDED" -> "刚完成：" + plan.goal();
            case "FAILED" -> "计划受阻：" + (plan.cancelReason() == null ? "暂时做不到" : plan.cancelReason());
            case "CANCELLED" -> "改变了主意";
            case "EXPIRED" -> "这个想法过期了";
            default -> "按计划行动";
        };
    }

    private Connection connection(LifeRepository.Runtime runtime, LifeRepository.AiRun run,
                                  LifeRepository.AiRun lastPlan, long now, boolean modelAvailable,
                                  boolean globalEnabled) {
        Long nextWakeAt = runtime.nextWakeAt();
        Long lastRunAt = run == null ? null : run.createdAt();
        if (!globalEnabled) {
            return new Connection("OK", "自主生活已关闭，小鲸按原有规则生活。", nextWakeAt, lastRunAt, null);
        }
        if (!runtime.enabled()) {
            return new Connection("PAUSED", "自主生活已暂停，小鲸仍会回应你的直接互动。",
                    nextWakeAt, lastRunAt, null);
        }
        if (!modelAvailable) {
            return new Connection("OFFLINE", "模型暂不可用，她仍按真实状态生活，但暂时不会产生新想法。",
                    nextWakeAt, lastRunAt, null);
        }
        // 只有「规划」失败才意味着她想不出下一步；看图/聊天偶尔失败不该把整体状态标成异常。
        boolean recentFailure = lastPlan != null && "FAILED".equals(lastPlan.status())
                && now - lastPlan.createdAt() <= 30 * 60_000L;
        if (recentFailure) {
            return new Connection("DEGRADED", "刚才没能想出下一步，她先按现在的状态生活。",
                    nextWakeAt, lastRunAt, lastPlan.createdAt());
        }
        return new Connection("OK", null, nextWakeAt, lastRunAt, null);
    }

    private LastResultVO lastResult(long userId, LifeRepository.Runtime runtime,
                                    List<PetLifeEventVO> events, long now) {
        if (runtime.hasPendingRequest()) return null;
        LifeRepository.Plan latest = repository.findLatestPlan(userId);
        if (latest == null || latest.active()) return null;
        if (latest.completedAt() > 0 && now - latest.completedAt() > TERMINAL_PLAN_VISIBLE_MS) return null;
        List<LifeRepository.Step> steps = repository.findSteps(latest.id());
        for (int i = steps.size() - 1; i >= 0; i--) {
            Long eventId = steps.get(i).resultEventId();
            if (eventId == null) continue;
            for (PetLifeEventVO event : events) {
                if (event.id().equals(eventId)) {
                    return new LastResultVO(event.id(), event.title(), event.detail(), event.occurredAt());
                }
            }
        }
        return null;
    }

    private List<PetLifeEventVO> safeRecent(long userId) {
        try {
            List<PetLifeEventVO> events = lifeService.recent(userId, 30);
            return events == null ? List.of() : events;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static int roomVersion(WorldSnapshot snapshot) {
        if (snapshot == null) return 0;
        return snapshot.scenes().stream().filter(scene -> "HOME".equals(scene.code))
                .map(scene -> (int) scene.version).findFirst().orElse(0);
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper jsonMapper =
            new com.fasterxml.jackson.databind.ObjectMapper();
}
