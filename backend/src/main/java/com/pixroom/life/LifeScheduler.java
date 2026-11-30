package com.pixroom.life;

import com.pixroom.world.WorldService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import jakarta.annotation.PreDestroy;

/**
 * 服务端生活调度：页面关闭后仍按 next_wake_at 推进已接受计划。
 * 批量扫描到期用户；刷新页面不会制造新的思考。
 * app.life.enabled=false 时仍保留调度，但只按旧规则推进世界，不调用模型。
 */
@Component
public class LifeScheduler {

    private static final Logger log = LoggerFactory.getLogger(LifeScheduler.class);

    private final LifeProperties properties;
    private final LifeRepository repository;
    private final LifeCoordinator coordinator;
    private final WorldService worldService;
    private final Set<Long> pending = ConcurrentHashMap.newKeySet();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DailyReflectionService reflections;
    private final ThreadPoolExecutor planners = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(20), runnable -> {
                Thread thread = new Thread(runnable, "life-planning");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());

    @PreDestroy
    public void close() { planners.shutdownNow(); }

    public LifeScheduler(LifeProperties properties, LifeRepository repository,
                         LifeCoordinator coordinator, WorldService worldService) {
        this.properties = properties;
        this.repository = repository;
        this.coordinator = coordinator;
        this.worldService = worldService;
    }

    @Scheduled(fixedDelayString = "${app.life.scheduler-delay-ms:15000}")
    public void tick() {
        long now = System.currentTimeMillis();
        List<Long> users;
        try {
            users = repository.dueUserIds(now, properties.batchSize());
        } catch (Exception e) {
            log.warn("读取到期生活用户失败: {}", e.getMessage());
            return;
        }
        if (!properties.enabled()) {
            legacyTick(users, now);
            return;
        }
        for (Long userId : users) {
            try {
                coordinator.advance(userId);
                if (pending.add(userId)) {
                    try {
                        planners.execute(() -> {
                            try {
                                coordinator.process(userId);
                                if (reflections != null && !repository.sharedActivityRunning(userId)) reflections.consider(userId);
                            }
                            catch (Exception e) { log.warn("规划任务失败 userId={}", userId, e); }
                            finally { pending.remove(userId); }
                        });
                    } catch (RejectedExecutionException full) {
                        pending.remove(userId); // 不在调度线程执行模型；留待下轮重试。
                    }
                }
            } catch (Exception e) {
                log.warn("生活调度用户失败 userId={} : {}", userId, e.getMessage());
            }
        }
    }

    /** 全局关闭 AI 生活时的回滚路径：停掉旧计划，但旅行/活动继续由旧规则推进。 */
    private void legacyTick(List<Long> users, long now) {
        for (Long userId : users) {
            try {
                for (Long planId : repository.activePlanIds(userId)) {
                    repository.cancelPlan(userId, planId, "自主生活已关闭", now);
                }
                repository.cancelActiveThoughts(userId, now);
                var tick = worldService.tick(userId);
                String state = tick.snapshot().actor().state;
                boolean busy = "TRAVELING".equals(state) || "ACTING".equals(state);
                repository.setNextWake(userId, now + (busy ? 3_000L : 30_000L), now);
            } catch (Exception e) {
                log.warn("规则世界推进失败 userId={} : {}", userId, e.getMessage());
                try {
                    repository.setNextWake(userId, now + 30_000L, now);
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
    }
}
