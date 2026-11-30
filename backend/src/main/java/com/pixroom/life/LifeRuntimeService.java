package com.pixroom.life;

import com.pixroom.world.LifeBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * 用户触发与时机控制。页面读取只更新 last_seen，不会唤醒模型；
 * 用户真实操作、聊天、记忆变化才递增 context_revision 并唤醒规划。
 */
@Service
public class LifeRuntimeService implements LifeBridge {

    private static final Logger log = LoggerFactory.getLogger(LifeRuntimeService.class);
    private final LifeRepository repository;
    private final LifeProperties properties;
    private final Clock clock;

    public LifeRuntimeService(LifeRepository repository, LifeProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    public void ensure(long userId) {
        long now = clock.millis();
        // 首次创建运行状态时不立刻调用模型：页面读取不应制造新的思考，规划器按最小间隔进入。
        repository.ensureRuntime(userId, now + LifeActivityLevel.NORMAL.planningMinIntervalMs(), now);
    }

    /** 页面/聊天读取：只记录最近出现，不产生新的规划请求。 */
    public LifeRepository.Runtime markSeen(long userId) {
        long now = clock.millis();
        // 一次 upsert 完成“首次创建/刷新最近出现”，避免每次 GET 都产生两次写。
        repository.touchSeenOrCreate(userId,
                now + LifeActivityLevel.NORMAL.planningMinIntervalMs(), now);
        return repository.findRuntime(userId);
    }

    @Override
    public boolean sharedActivityRunning(long userId) {
        return repository.sharedActivityRunning(userId);
    }

    @Override
    public boolean aiManaged(long userId) {
        // 暂停只停止规划和自主动作，不把宠物交回旧规则选择器；全局关闭才回退到规则生活。
        return properties.enabled() && repository.findRuntime(userId) != null;
    }

    @Override
    public void userChanged(long userId, String reason) {
        ensure(userId);
        LifeRepository.Runtime runtime = repository.findRuntime(userId);
        if (runtime == null) return;
        long now = clock.millis();
        if (!runtime.enabled()) {
            // 暂停期间仍要让用户刚触发的真实动作有一个 tick 收尾；不产生新规划。
            repository.setNextWake(userId, now + 3_000L, now);
            return;
        }
        if ("world".equals(reason)) {
            // 用户直接移动/旅行/活动优先：取消自主计划，避免旧计划在错误场景继续执行。
            for (Long planId : repository.activePlanIds(userId)) {
                repository.cancelPlan(userId, planId, "主人直接行动，计划已改变", now);
            }
            repository.cancelActiveThoughts(userId, now);
        }
        repository.touchSeen(userId, now);
        repository.bumpRevisionAndWake(userId, now);
        log.debug("生活上下文变化 userId={} reason={} revision={}", userId, reason, runtime.contextRevision() + 1);
    }

    public void memoryAdded(long userId) {
        userChanged(userId, "memory");
    }

    /** 用户更新/清除模型配置：旧配置的连续规划失败不再计数，并立刻按新模型重新想一次。 */
    public void aiConfigChanged(long userId) {
        ensure(userId);
        long now = clock.millis();
        repository.resetPlanFailureStreak(userId, now);
        repository.bumpRevisionAndWake(userId, now);
    }

    /** 删除来源后撤销依赖它的念头和未完成计划；已经发生的客观动作不改写。 */
    public void memoryDeleted(long userId, long memoryId) {
        sourceRevoked(userId, "MEMORY", memoryId);
    }

    public void sourceRevoked(long userId, String type, long sourceId) {
        long now = clock.millis();
        ensure(userId);
        for (LifeRepository.EvidenceOwner owner : repository.findEvidenceOwners(userId, type, sourceId)) {
            if ("THOUGHT".equals(owner.ownerType())) {
                repository.cancelThought(owner.ownerId(), now);
            } else if ("PLAN".equals(owner.ownerType())) {
                repository.cancelPlan(userId, owner.ownerId(), "引用来源已删除", now);
            }
        }
        repository.deleteEvidenceBySource(userId, type, sourceId);
        repository.bumpRevisionAndWake(userId, now);
    }

    public void request(long userId, String request) {
        ensure(userId);
        long now = clock.millis();
        repository.setRequest(userId, request, now);
    }

    public void clearRequest(long userId) {
        repository.clearRequest(userId, clock.millis());
    }
}
