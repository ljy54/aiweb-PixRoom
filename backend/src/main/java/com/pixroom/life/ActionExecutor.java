package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.exception.ApiException;
import com.pixroom.world.WorldService;
import com.pixroom.world.WorldSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * 把已接受计划的第一步变成真实世界动作。
 * 先占用步骤（RUNNING）再改变世界，重复调度不会重复启动；
 * 世界动作与真实事件由 WorldService 在同一个事务里完成。
 */
@Component
public class ActionExecutor {

    private static final Logger log = LoggerFactory.getLogger(ActionExecutor.class);

    public enum Status {STARTED, COMPLETED, FAILED}

    public record StartResult(Status status, String detail, Long eventId) {
        public boolean failed() {
            return status == Status.FAILED;
        }
    }

    private final LifeRepository repository;
    private final WorldService worldService;
    private final ObjectMapper json;
    private final Clock clock;
    private final com.pixroom.pet.MemorySources sources;

    public ActionExecutor(LifeRepository repository, WorldService worldService,
                          ObjectMapper json, Clock clock, com.pixroom.pet.MemorySources sources) {
        this.repository = repository;
        this.worldService = worldService;
        this.json = json;
        this.clock = clock;
        this.sources = sources;
    }

    @org.springframework.transaction.annotation.Transactional
    public StartResult start(long userId, LifeRepository.Plan plan, LifeRepository.Step step) {
        long now = clock.millis();
        worldService.lockForPlan(userId);
        LifeRepository.Runtime runtime = repository.findRuntimeForUpdate(userId);
        LifeRepository.Plan current = repository.findPlan(userId, plan.id());
        if (runtime == null || !runtime.enabled() || current == null || !current.active()
                || !java.util.Objects.equals(runtime.activePlanId(), plan.id()))
            return new StartResult(Status.FAILED, "计划已经取消或暂停", null);
        if (!sources.allowed(userId, sources.ownerSources(userId, "PLAN", plan.id()))) {
            repository.cancelPlan(userId, plan.id(), "引用来源已失效", now);
            return new StartResult(Status.FAILED, "引用来源已失效", null);
        }
        if (!repository.markStepRunning(step.id(), now)) {
            return new StartResult(Status.FAILED, "步骤已不在待开始状态", null);
        }
        try {
            return switch (step.type()) {
                case "WAIT" -> new StartResult(Status.STARTED, null, null);
                case "TRAVEL" -> startTravel(userId, step, now);
                case "ACTIVITY" -> startActivity(userId, plan, step);
                case "DECORATE", "PROPOSE_BUILDING" -> {
                    Long eventId = worldService.planCreation(userId, step.type(), StepPayloads.decode(step, json).path("template").asText(), plan.goal(), step.id());
                    repository.markStepSucceeded(step.id(), eventId, now);
                    yield new StartResult(Status.COMPLETED, null, eventId);
                }
                default -> new StartResult(Status.FAILED, "未知步骤类型", null);
            };
        } catch (ApiException e) {
            log.info("计划步骤被真实条件拒绝 userId={} step={} : {}", userId, step.id(), e.getMessage());
            return new StartResult(Status.FAILED, e.getMessage(), null);
        } catch (Exception e) {
            log.warn("计划步骤执行异常 userId={} step={}", userId, step.id(), e);
            return new StartResult(Status.FAILED, "执行时遇到临时问题", null);
        }
    }

    private StartResult startTravel(long userId, LifeRepository.Step step, long now) {
        String scene = StepPayloads.scene(step, json);
        if (scene == null) return new StartResult(Status.FAILED, "旅行目标缺失", null);
        WorldSnapshot snapshot = worldService.planTravel(userId, scene);
        if (scene.equals(snapshot.actor().scene) && !"TRAVELING".equals(snapshot.actor().state)) {
            // 用户已经把她带到目的地：位置本身就是结果，不补造旅行事件。
            repository.markStepSucceeded(step.id(), null, now);
            return new StartResult(Status.COMPLETED, null, null);
        }
        return new StartResult(Status.STARTED, null, null);
    }

    private StartResult startActivity(long userId, LifeRepository.Plan plan, LifeRepository.Step step) {
        String activity = StepPayloads.activity(step, json);
        if (activity == null) return new StartResult(Status.FAILED, "活动目标缺失", null);
        String target = StepPayloads.target(step, json);
        String expectedScene = StepPayloads.scene(step, json);
        int roomVersion = plan.roomVersion() == null ? 0 : plan.roomVersion();
        worldService.planActivity(userId, activity, target, expectedScene, roomVersion);
        return new StartResult(Status.STARTED, null, null);
    }
}
