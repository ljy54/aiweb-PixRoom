package com.pixroom.life;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 只读生活事件流：断线重连总是先拿到数据库权威快照，不依赖补齐错过的增量。
 * 事件只描述“服务端已经确认的状态变化”（计划被接收、步骤开始/完成、计划结束），
 * 不把模型文本或未校验的承诺推给前端。
 */
@RestController
public class LifeStreamController {

    private record Client(long userId, SseEmitter emitter) {
    }

    private static final long EMITTER_TIMEOUT_MS = 60_000L;

    private final Map<SseEmitter, Client> clients = new ConcurrentHashMap<>();
    private final Map<SseEmitter, LifeStateService.LifeStateVO> previous = new ConcurrentHashMap<>();
    private final AtomicBoolean publishing = new AtomicBoolean();
    private final LifeStateService states;

    public LifeStreamController(LifeStateService states) {
        this.states = states;
    }

    @GetMapping(value = "/api/pet/life-stream", produces = "text/event-stream")
    public SseEmitter connect(@RequestAttribute("userId") Long userId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        Runnable cleanup = () -> {
            clients.remove(emitter);
            previous.remove(emitter);
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(error -> cleanup.run());
        try {
            // 重连不要求 Last-Event-ID：快照是唯一的恢复依据。
            LifeStateService.LifeStateVO snapshot = states.state(userId);
            emitter.send(SseEmitter.event().name("snapshot").data(snapshot));
            previous.put(emitter, snapshot);
            clients.put(emitter, new Client(userId, emitter));
        } catch (IOException closed) {
            cleanup.run();
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // 客户端在首个快照送达前已经断开
            }
        }
        return emitter;
    }

    @Scheduled(fixedDelay = 3000)
    public void publish() {
        if (clients.isEmpty() || !publishing.compareAndSet(false, true)) return;
        CompletableFuture.runAsync(() -> {
            try {
                publishSnapshots();
            } finally {
                publishing.set(false);
            }
        });
    }

    private void publishSnapshots() {
        for (Client client : clients.values()) {
            try {
                LifeStateService.LifeStateVO state = states.snapshot(client.userId());
                LifeStateService.LifeStateVO prior = previous.put(client.emitter(), state);
                emit(client.emitter(), "snapshot", state);
                emitChanges(client.emitter(), prior, state);
            } catch (Exception closed) {
                clients.remove(client.emitter());
                previous.remove(client.emitter());
                // 客户端已断开时不要再次 complete：响应已进入错误态，重复 complete 会触发
                // Spring 的异步派发错误；emitter 由 onError/onTimeout 清理。
            }
        }
    }

    /** 只在前端可能依赖的状态变化上发事件；完整状态始终以 snapshot 为准。 */
    private void emitChanges(SseEmitter emitter, LifeStateService.LifeStateVO prior,
                             LifeStateService.LifeStateVO current) throws IOException {
        LifeStateService.PlanVO plan = current.plan();
        if (plan == null) return;
        LifeStateService.PlanVO old = prior == null ? null : prior.plan();
        boolean samePlan = old != null && old.id() == plan.id();
        if (!samePlan) {
            emit(emitter, "plan.accepted", Map.of("planId", plan.id()));
            for (LifeStateService.PlanStepVO step : plan.steps()) {
                if ("RUNNING".equals(step.status())) {
                    emit(emitter, "action.started", Map.of("planId", plan.id(), "step", step.index()));
                }
            }
            return;
        }
        Map<Integer, String> oldStatuses = new HashMap<>();
        for (LifeStateService.PlanStepVO step : old.steps()) {
            oldStatuses.put(step.index(), step.status());
        }
        for (LifeStateService.PlanStepVO step : plan.steps()) {
            String before = oldStatuses.get(step.index());
            boolean terminal = "SUCCEEDED".equals(step.status()) || "FAILED".equals(step.status())
                    || "CANCELLED".equals(step.status());
            if (terminal && !Objects.equals(before, step.status())) {
                emit(emitter, "action.completed", Map.of("planId", plan.id(),
                        "step", step.index(), "status", step.status()));
            } else if ("RUNNING".equals(step.status()) && !Objects.equals(before, step.status())) {
                emit(emitter, "action.started", Map.of("planId", plan.id(), "step", step.index()));
            }
        }
        boolean wasActive = "PENDING".equals(old.status()) || "RUNNING".equals(old.status());
        boolean nowTerminal = !"PENDING".equals(plan.status()) && !"RUNNING".equals(plan.status());
        if (wasActive && nowTerminal) {
            emit(emitter, "plan.completed", Map.of("planId", plan.id(), "status", plan.status()));
        }
    }

    private void emit(SseEmitter emitter, String name, Object data) throws IOException {
        emitter.send(SseEmitter.event().name(name).data(data));
    }
}
