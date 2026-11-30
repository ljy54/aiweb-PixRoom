package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.exception.ApiException;
import com.pixroom.world.WorldOutcome;
import com.pixroom.world.WorldService;
import com.pixroom.world.WorldSnapshot;
import com.pixroom.world.WorldTick;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * 生活引擎编排器：租约 -> 真实世界推进 -> 计划步骤 -> 规划 -> 短事务落库。
 * 每个用户同一时刻最多一个调度器持有租约；模型调用永远在数据库行锁事务之外。
 */
@Service
public class LifeCoordinator {

    private static final Logger log = LoggerFactory.getLogger(LifeCoordinator.class);
    private static final long RESCHEDULE_MS = 5_000L;
    private static final long RETRY_MS = 120_000L;
    private static final long TIMEOUT_RETRY_MS = 300_000L;
    private static final long FORMAT_RETRY_MS = 30_000L;
    private static final long OFFLINE_RETRY_MS = 900_000L;
    private static final long LIMIT_RETRY_MS = 3_600_000L;
    private static final long SLEEP_RETRY_MS = 1_800_000L;
    private static final long RUNNING_STEP_RECOVERY_MS = 120_000L;
    private static final long STALE_RETRY_MS = 15_000L;
    private static final long REQUEST_CANCEL_COOLDOWN_MS = 30_000L;

    private final LifeProperties properties;
    private final LifeRepository repository;
    private final LifeRuntimeService runtimeService;
    private final ModelAvailability modelAvailability;
    private final WorldService worldService;
    private final LifeContextBuilder contextBuilder;
    private final LifePlanner planner;
    private final PlanValidator validator;
    private final LifePlanStore planStore;
    private final ActionExecutor executor;
    private final ObjectMapper json;
    private final Clock clock;

    public LifeCoordinator(LifeProperties properties, LifeRepository repository,
                           LifeRuntimeService runtimeService, ModelAvailability modelAvailability,
                           WorldService worldService, LifeContextBuilder contextBuilder,
                           LifePlanner planner, PlanValidator validator, LifePlanStore planStore,
                           ActionExecutor executor, ObjectMapper json, Clock clock) {
        this.properties = properties;
        this.repository = repository;
        this.runtimeService = runtimeService;
        this.modelAvailability = modelAvailability;
        this.worldService = worldService;
        this.contextBuilder = contextBuilder;
        this.planner = planner;
        this.validator = validator;
        this.planStore = planStore;
        this.executor = executor;
        this.json = json;
        this.clock = clock;
    }

    public void process(long userId) {
        process(userId, true);
    }

    /** 快通道只推进真实世界与已接受步骤，不等待模型。 */
    public void advance(long userId) {
        process(userId, false);
    }

    private void process(long userId, boolean allowPlanning) {
        if (!properties.enabled() || repository.sharedActivityRunning(userId)) return;
        long now = clock.millis();
        String owner = "life-" + UUID.randomUUID();
        if (!repository.claimLease(userId, owner, now, now + properties.leaseSeconds() * 1000L)) return;
        try {
            LifeRepository.Runtime runtime = repository.findRuntime(userId);
            if (runtime == null) return;
            WorldTick tick;
            try {
                tick = worldService.tick(userId);
            } catch (ApiException e) {
                repository.setNextWake(userId, now + RETRY_MS, now);
                return;
            } catch (Exception e) {
                log.warn("世界推进失败 userId={} : {}", userId, e.getMessage());
                repository.setNextWake(userId, now + RETRY_MS, now);
                return;
            }
            if (!runtime.enabled()) {
                // 用户暂停自主生活：仍结算已发生的物理动作，但不产生新计划。
                boolean busy = "TRAVELING".equals(tick.snapshot().actor().state)
                        || "ACTING".equals(tick.snapshot().actor().state);
                repository.setNextWake(userId, busy ? now + 3_000L : now + 86_400_000L, now);
                return;
            }
            repository.expireThoughts(userId, now);
            LifeRepository.Plan plan = repository.findActivePlan(userId);
            if (plan == null) {
                if (runtime.activePlanId() != null) {
                    repository.updateAfterRun(userId, null, now + RESCHEDULE_MS, null, now);
                }
                if (allowPlanning) handleIdle(userId, runtime, tick.snapshot(), now, owner);
            } else {
                handleActivePlan(userId, runtime, plan, tick, now);
            }
        } catch (Exception e) {
            log.warn("生活调度失败 userId={} : {}", userId, e.getMessage(), e);
            try {
                if (repository.ownsLease(userId, owner, clock.millis()))
                    repository.setNextWake(userId, now + RETRY_MS, now);
            } catch (Exception ignored) {
                // 释放租约仍由 finally 完成
            }
        } finally {
            repository.releaseLease(userId, owner);
        }
    }

    // ------------------------------------------------------------- active plan

    private void handleActivePlan(long userId, LifeRepository.Runtime runtime,
                                  LifeRepository.Plan plan, WorldTick tick, long now) {
        if (plan.expiresAt() <= now) {
            // PENDING 与 RUNNING 都按服务端有效期统一过期；过期步骤一并取消。
            repository.expirePlans(userId, now);
            repository.updateAfterRun(userId, null, now + RETRY_MS, null, now);
            return;
        }
        LifeRepository.Step running = repository.findRunningStep(plan.id());
        if (running != null && "WAIT".equals(running.type())) {
            int seconds = StepPayloads.waitSeconds(running, json);
            if (running.startedAt() != null && now >= running.startedAt() + seconds * 1000L) {
                repository.markStepSucceeded(running.id(), null, now);
            }
        } else if (running != null) {
            OutcomeMatch match = applyOutcomes(userId, plan, running, tick.outcomes(), now);
            if (match.failed()) return;
            if (!match.matched() && running.startedAt() != null
                    && now - running.startedAt() > RUNNING_STEP_RECOVERY_MS) {
                if (!recoverRunningStep(userId, plan, running, tick.snapshot(), now)) return;
            }
        }

        LifeRepository.Step runningNow = repository.findRunningStep(plan.id());
        int starts = 0;
        while (runningNow == null && starts < 3) {
            LifeRepository.Step next = repository.nextPendingStep(plan.id());
            if (next == null) break;
            starts++;
            ActionExecutor.StartResult result = executor.start(userId, plan, next);
            if (result.failed()) {
                failPlan(userId, plan, "BLOCKED", result.detail(), now);
                return;
            }
            if (result.status() == ActionExecutor.Status.STARTED) break;
            runningNow = repository.findRunningStep(plan.id());
        }
        if (starts > 0 && "PENDING".equals(plan.status())) {
            repository.updatePlanStatus(plan.id(), "RUNNING", null, null, now);
        }

        List<LifeRepository.Step> steps = repository.findSteps(plan.id());
        boolean anyFailed = steps.stream().anyMatch(step -> "FAILED".equals(step.status()));
        boolean anyCancelled = steps.stream().anyMatch(step -> "CANCELLED".equals(step.status()));
        boolean allSucceeded = !steps.isEmpty() && steps.stream()
                .allMatch(step -> "SUCCEEDED".equals(step.status()));
        if (allSucceeded) {
            repository.updatePlanStatus(plan.id(), "SUCCEEDED", null, now, now);
            repository.expireThoughtByPlan(plan.id(), now);
            repository.updateAfterRun(userId, null,
                    now + LifeActivityLevel.from(runtime.activityLevel()).planningMinIntervalMs(), null, now);
            log.info("计划完成 userId={} plan={} goal={}", userId, plan.id(), plan.goal());
        } else if (anyFailed) {
            String reason = steps.stream().filter(step -> "FAILED".equals(step.status()))
                    .map(LifeRepository.Step::failureDetail).filter(value -> value != null && !value.isBlank())
                    .findFirst().orElse("计划受阻");
            failPlan(userId, plan, "BLOCKED", reason, now);
        } else if (anyCancelled) {
            repository.updatePlanStatus(plan.id(), "CANCELLED", "改变了主意", now, now);
            repository.cancelThoughtByPlan(plan.id(), now);
            repository.updateAfterRun(userId, null, now + RETRY_MS, null, now);
        } else {
            repository.updateAfterRun(userId, plan.id(), now + RESCHEDULE_MS, null, now);
        }
    }

    private record OutcomeMatch(boolean matched, boolean failed) {
    }

    private OutcomeMatch applyOutcomes(long userId, LifeRepository.Plan plan, LifeRepository.Step running,
                                      List<WorldOutcome> outcomes, long now) {
        for (WorldOutcome outcome : outcomes) {
            if ("TRAVEL".equals(running.type()) && "TRAVEL".equals(outcome.type())) {
                String target = StepPayloads.scene(running, json);
                if (target == null || (!"OK".equals(outcome.status()) || target.equals(outcome.scene()))) {
                    if ("OK".equals(outcome.status())) {
                        repository.markStepSucceeded(running.id(), outcome.eventId(), now);
                    } else {
                        failPlan(userId, plan, "BLOCKED", outcome.detail(), now);
                    }
                    return new OutcomeMatch(true, "BLOCKED".equals(outcome.status()));
                }
            }
            if ("ACTIVITY".equals(running.type()) && "ACTIVITY".equals(outcome.type())) {
                String activity = StepPayloads.activity(running, json);
                if (activity == null || activity.equals(outcome.activity())) {
                    if ("OK".equals(outcome.status())) {
                        repository.markStepSucceeded(running.id(), outcome.eventId(), now);
                    } else {
                        failPlan(userId, plan, "BLOCKED", outcome.detail(), now);
                    }
                    return new OutcomeMatch(true, "BLOCKED".equals(outcome.status()));
                }
            }
        }
        return new OutcomeMatch(false, false);
    }

    /** 世界已经推进、但步骤回写被中断时的兜底：用真实位置/事件恢复，绝不重复执行。 */
    private boolean recoverRunningStep(long userId, LifeRepository.Plan plan, LifeRepository.Step running,
                                       WorldSnapshot snapshot, long now) {
        long since = running.startedAt() == null ? now : running.startedAt();
        if ("TRAVEL".equals(running.type())) {
            String target = StepPayloads.scene(running, json);
            if (target != null && target.equals(snapshot.actor().scene)
                    && !"TRAVELING".equals(snapshot.actor().state)) {
                Long eventId = repository.findEventAfter(userId, "TRAVEL", target, since);
                repository.markStepSucceeded(running.id(), eventId, now);
                return true;
            }
            if ("IDLE".equals(snapshot.actor().state)) {
                failPlan(userId, plan, "NO_RESULT", "没有收到到达结果", now);
                return false;
            }
            return true;
        }
        if ("ACTIVITY".equals(running.type())) {
            String activity = StepPayloads.activity(running, json);
            Long eventId = activity == null ? null : repository.findEventAfter(userId, activity, null, since);
            if (eventId != null) {
                repository.markStepSucceeded(running.id(), eventId, now);
                return true;
            }
            if ("IDLE".equals(snapshot.actor().state)) {
                failPlan(userId, plan, "NO_RESULT", "没有收到执行结果", now);
                return false;
            }
            return true;
        }
        return true;
    }

    private void failPlan(long userId, LifeRepository.Plan plan, String code, String detail, long now) {
        LifeRepository.Plan current = repository.findPlan(plan.id());
        if (current == null || !current.active()) return;
        String message = detail == null || detail.isBlank() ? "计划受阻" : detail;
        LifeRepository.Step running = repository.findRunningStep(plan.id());
        if (running != null) {
            repository.markStepFailed(running.id(), code, message, now);
        }
        repository.updatePlanStatus(plan.id(), "FAILED", message, now, now);
        repository.cancelThoughtByPlan(plan.id(), now);
        repository.updateAfterRun(userId, null, now + RETRY_MS, null, now);
        log.info("计划受阻 userId={} plan={} code={} reason={}", userId, plan.id(), code, message);
    }

    // ------------------------------------------------------------- idle planning

    private void handleIdle(long userId, LifeRepository.Runtime runtime, WorldSnapshot snapshot, long now, String owner) {
        String actorState = snapshot.actor().state;
        // 世界推进优先：正在旅行/活动时必须尽快回来结算，与模型是否可用、规划间隔无关。
        if ("TRAVELING".equals(actorState) || "ACTING".equals(actorState)) {
            repository.setNextWake(userId, now + 3_000L, now);
            return;
        }
        if (runtime.hasPendingRequest()) {
            planNow(userId, runtime, snapshot, now, true, owner);
            return;
        }
        if ("SLEEPING".equals(actorState)) {
            repository.setNextWake(userId, now + SLEEP_RETRY_MS, now);
            return;
        }
        if (!modelAvailability.available(userId)) {
            repository.setNextWake(userId, now + OFFLINE_RETRY_MS, now);
            return;
        }
        long recentWindowMs = 10 * 60_000L;
        LifeActivityLevel level = LifeActivityLevel.from(runtime.activityLevel());
        long interval = runtime.lastSeenAt() > 0 && now - runtime.lastSeenAt() <= recentWindowMs
                ? level.planningMinIntervalMs()
                : level.offlinePlanningIntervalMs();
        if (runtime.lastPlanAt() != null && runtime.lastPlanAt() + interval > now) {
            repository.setNextWake(userId, runtime.lastPlanAt() + interval, now);
            return;
        }
        if (runtime.lastSeenAt() > 0
                && now - runtime.lastSeenAt() > runtime.backgroundWindowHours() * 3_600_000L) {
            repository.setNextWake(userId, now + SLEEP_RETRY_MS, now);
            return;
        }
        planNow(userId, runtime, snapshot, now, false, owner);
    }

    private void planNow(long userId, LifeRepository.Runtime runtime, WorldSnapshot snapshot,
                         long now, boolean userRequest, String owner) {
        // 连续失败退避只认「规划」调用：看图/聊天/共读的成功调用不能再把下一轮自主思考往后推一小时。
        // 主人的明确请求不受退避限制：请求本身就是一次真实交互，失败走正常重试节奏。
        var lastPlan = repository.findLastPlanRun(userId);
        if (!userRequest && repository.recentFailureCount(userId) >= 5 && lastPlan != null
                && "FAILED".equals(lastPlan.status()) && now - lastPlan.createdAt() < 3_600_000L) {
            repository.setNextWakeOwned(userId, lastPlan.createdAt() + 3_600_000L, clock.millis(), owner);
            return;
        }
        LifeContextBuilder.BuiltContext context;
        try {
            context = contextBuilder.buildForPlanning(userId);
        } catch (Exception e) {
            log.warn("构建生活上下文失败 userId={} : {}", userId, e.getMessage());
            repository.setNextWakeOwned(userId, now + RETRY_MS, clock.millis(), owner);
            return;
        }
        if (context == null) {
            repository.setNextWakeOwned(userId, now + RETRY_MS, clock.millis(), owner);
            return;
        }
        LifePlanner.Outcome outcome = planner.plan(userId, context,
                LifeActivityLevel.from(runtime.activityLevel()).dailyPlanningLimit());
        // owner 是每轮随机 UUID；旧 worker 失去租约后不能写计划或覆盖唤醒时间。
        if (repository.sharedActivityRunning(userId) || !repository.ownsLease(userId, owner, clock.millis())) return;
        if (!outcome.ok()) {
            long wake = switch (outcome.status()) {
                case UNAVAILABLE -> now + OFFLINE_RETRY_MS;
                case LIMIT -> now + LIMIT_RETRY_MS;
                case TIMEOUT -> now + TIMEOUT_RETRY_MS;
                case NON_JSON, EMPTY -> now + FORMAT_RETRY_MS;
                case STALE -> now + STALE_RETRY_MS;
                default -> now + RETRY_MS;
            };
            repository.setNextWakeOwned(userId, now + repository.retryDelay(userId, wake - now), clock.millis(), owner);
            return;
        }
        PlanValidator.Result validation = validator.validate(outcome.json(), context);
        if (!validation.ok()) {
            repository.markLastAiRunStatus(userId, "FAILED", "VALIDATION_" + validation.failureCode());
            log.info("规划校验拒绝 userId={} code={} detail={} summary={}", userId,
                    validation.failureCode(), validation.detail(), outcome.responseSummary());
            repository.setNextWakeOwned(userId, now + repository.retryDelay(userId, RETRY_MS), clock.millis(), owner);
            return;
        }
        if (context.userRequest() != null && validation.plan().reflection()) {
            repository.markLastAiRunStatus(userId, "FAILED", "VALIDATION_NEED_PLAN");
            repository.setNextWakeOwned(userId, now + RETRY_MS, clock.millis(), owner);
            return;
        }
        LifeRepository.Runtime latest = repository.findRuntime(userId);
        if (latest == null || !latest.enabled()
                || latest.contextRevision() != context.contextRevision()
                || latest.activePlanId() != null) {
            repository.markLastAiRunStatus(userId, "STALE", null);
            repository.setNextWakeOwned(userId, now + STALE_RETRY_MS, clock.millis(), owner);
            return;
        }
        LifePlanStore.Accepted accepted = planStore.accept(userId, context, validation.plan(), userRequest, owner);
        if (accepted == null) {
            repository.markLastAiRunStatus(userId, "STALE", null);
            repository.setNextWakeOwned(userId, now + STALE_RETRY_MS, clock.millis(), owner);
            return;
        }
        if (accepted.planId() == null) {
            // 无计划的反思：next_wake_at 已由 LifePlanStore 在行锁内按最新档位写好，
            // 不能再用 tick 开始时的旧 runtime 快照覆盖，否则“切档立即生效”会被延迟一轮。
            return;
        }
        LifeRepository.Plan plan = repository.findPlan(accepted.planId());
        if (plan == null) {
            repository.setNextWakeOwned(userId, now + RETRY_MS, clock.millis(), owner);
            return;
        }
        LifeRepository.Step first = repository.nextPendingStep(plan.id());
        if (first != null) {
            ActionExecutor.StartResult start = executor.start(userId, plan, first);
            if (start.failed()) {
                failPlan(userId, plan, "BLOCKED", start.detail(), now);
                return;
            }
        }
        repository.setNextWakeOwned(userId, now + RESCHEDULE_MS, clock.millis(), owner);
    }

    // ------------------------------------------------------------- user controls

    @org.springframework.transaction.annotation.Transactional
    public void cancel(long userId, long planId) {
        worldService.lockForPlan(userId);
        long now = clock.millis();
        LifeRepository.Plan plan = repository.findPlan(userId, planId);
        if (plan == null || !plan.active()) return;
        repository.cancelPlan(userId, planId, "主人让她停下", now);
        if (worldService.initialized(userId)) {
            try {
                worldService.stop(userId);
            } catch (Exception e) {
                log.warn("取消计划时停止世界失败 userId={} : {}", userId, e.getMessage());
            }
        }
        repository.bumpRevisionAndWake(userId, now);
        repository.setNextWake(userId, now + REQUEST_CANCEL_COOLDOWN_MS, now);
    }

    @org.springframework.transaction.annotation.Transactional
    public void request(long userId, String text) {
        worldService.lockForPlan(userId);
        long now = clock.millis();
        runtimeService.ensure(userId);
        for (Long planId : repository.activePlanIds(userId)) {
            repository.cancelPlan(userId, planId, "主人有新的明确请求", now);
        }
        repository.cancelActiveThoughts(userId, now);
        if (worldService.initialized(userId)) {
            try {
                worldService.stop(userId);
            } catch (Exception e) {
                log.warn("新请求到达时停止世界失败 userId={} : {}", userId, e.getMessage());
            }
            try {
                // 用户明确请求优先：睡着或正在犹豫时先醒来，再让规划器决定是否能执行。
                worldService.poke(userId);
            } catch (Exception e) {
                log.debug("用户请求时唤醒失败 userId={} : {}", userId, e.getMessage());
            }
        }
        runtimeService.request(userId, text);
        repository.setNextWake(userId, now, now);
    }


    /**
     * 设置项全部可选：enabled=null 表示不改自主开关，activityLevel=null 表示不改档位。
     * 只有 enabled 与当前状态不同才执行暂停/恢复副作用，避免“只切档”重放取消计划、停世界、
     * 把唤醒推到 +1 天。
     */
    @org.springframework.transaction.annotation.Transactional
    public void updateSettings(long userId, Boolean enabled, Integer backgroundWindowHours,
                               LifeActivityLevel activityLevel) {
        worldService.lockForPlan(userId);
        long now = clock.millis();
        runtimeService.ensure(userId);
        LifeRepository.Runtime runtime = repository.findRuntime(userId);
        if (runtime == null) return;
        if (backgroundWindowHours != null) {
            repository.setBackgroundWindow(userId, backgroundWindowHours, now);
        }
        if (activityLevel != null) {
            // 切档只改思考节奏：立即重算下一次唤醒，但不取消、不打断正在执行的计划。
            repository.setActivityLevel(userId, activityLevel.name(), now);
            repository.setNextWake(userId, now, now);
        }
        if (enabled == null || enabled == runtime.enabled()) return;
        if (!enabled) {
            for (Long planId : repository.activePlanIds(userId)) {
                repository.cancelPlan(userId, planId, "自主生活已暂停", now);
            }
            repository.cancelActiveThoughts(userId, now);
            if (worldService.initialized(userId)) {
                try {
                    worldService.stop(userId);
                } catch (Exception e) {
                    log.warn("暂停自主生活时停止世界失败 userId={} : {}", userId, e.getMessage());
                }
            }
            repository.setEnabled(userId, false, now + 86_400_000L, now);
        } else {
            repository.setEnabled(userId, true, now, now);
        }
    }
}
