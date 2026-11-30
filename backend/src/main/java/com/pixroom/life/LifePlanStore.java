package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.pet.MemorySources;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 规划结果的短事务落库：重新读取 runtime 行锁、比较 contextRevision，再写念头/计划/步骤。
 * 模型调用发生在这个事务之外；过时响应不会覆盖用户刚发出的指令。
 */
@Service
public class LifePlanStore {

    public record Accepted(long thoughtId, Long planId, String thoughtText, String kind) {
    }

    private final LifeRepository repository;
    private final LifeProperties properties;
    private final ObjectMapper json;
    private final Clock clock;
    private final MemorySources sources;

    public LifePlanStore(LifeRepository repository, LifeProperties properties,
                         ObjectMapper json, Clock clock, MemorySources sources) {
        this.repository = repository;
        this.properties = properties;
        this.json = json;
        this.clock = clock;
        this.sources = sources;
    }

    @Transactional
    public Accepted accept(long userId, LifeContextBuilder.BuiltContext context,
                           PlanValidator.ValidatedPlan plan, boolean userRequest) {
        return accept(userId, context, plan, userRequest, null);
    }

    @Transactional
    public Accepted accept(long userId, LifeContextBuilder.BuiltContext context,
                           PlanValidator.ValidatedPlan plan, boolean userRequest, String leaseOwner) {
        return accept(userId, context, plan, userRequest, leaseOwner, List.of());
    }

    @Transactional
    public Accepted accept(long userId, LifeContextBuilder.BuiltContext context,
                           PlanValidator.ValidatedPlan plan, boolean userRequest, String leaseOwner,
                           Collection<MemorySources.Ref> additional) {
        LifeRepository.Runtime runtime = repository.findRuntimeForUpdate(userId);
        if (runtime == null || !runtime.enabled() || repository.sharedActivityRunning(userId)) return null;
        if (leaseOwner != null && (!leaseOwner.equals(runtime.leaseOwner())
                || runtime.leaseUntil() == null || runtime.leaseUntil() <= clock.millis())) return null;
        if (runtime.contextRevision() != context.contextRevision()) return null;
        if (runtime.activePlanId() != null) return null;
        var refs = new LinkedHashSet<>(context.sources());
        refs.addAll(additional);
        if (!sources.allowed(userId, refs)) return null;
        var evidence = refs.stream().map(ref -> new MemorySources.Ref(ref.type(), ref.id())).distinct().toList();
        long now = clock.millis();
        long thoughtExpiresAt = now + properties.thoughtExpiryMinutes() * 60_000L;
        long planExpiresAt = now + properties.planExpiryMinutes() * 60_000L;
        long thoughtId = repository.insertThought(userId, plan.thoughtText(), plan.thoughtKind(),
                userRequest ? "USER" : "MODEL", context.personaVersion(), now, thoughtExpiresAt);
        Long planId = null;
        if (!plan.reflection()) {
            planId = repository.insertPlan(userId, thoughtId, plan.goal(),
                    userRequest ? "USER" : "MODEL", context.contextRevision(),
                    context.roomVersion(), now, Math.min(thoughtExpiresAt, planExpiresAt));
            repository.linkThoughtPlan(thoughtId, planId);
            int index = 1;
            for (PlanValidator.PlannedStep step : plan.steps()) {
                repository.insertStep(planId, userId, index++, step.type(),
                        StepPayloads.encode(step, json));
            }
            // 依赖是服务端实际注入的上下文，不依赖模型是否完整自报引用。
            // 保守记录所有来源，防止遗漏引用让删除后的记忆继续影响计划。
            for (var ref : evidence) {
                repository.insertEvidence(userId, "PLAN", planId, ref.type(), ref.id(), now);
            }
        }
        for (var ref : evidence) {
            repository.insertEvidence(userId, "THOUGHT", thoughtId, ref.type(), ref.id(), now);
        }
        long nextWake = planId == null
                ? now + Math.max(300_000L,
                LifeActivityLevel.from(runtime.activityLevel()).planningMinIntervalMs() * 2L)
                : now;
        repository.updateAfterRun(userId, planId, nextWake, now, now);
        repository.clearRequest(userId, now);
        return new Accepted(thoughtId, planId, plan.thoughtText(), plan.thoughtKind());
    }
}
