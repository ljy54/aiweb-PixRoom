package com.pixroom.common.util;

import com.pixroom.common.exception.ApiException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单机内存限流器（作业环境不引入 Redis；重启清零可接受）。
 */
@Component
public class RateLimiter {

    private record Window(int count, Instant resetAt) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public void check(String key, int limit, Duration window) {
        Instant now = Instant.now();
        windows.compute(key, (k, old) -> {
            if (old == null || now.isAfter(old.resetAt())) {
                return new Window(1, now.plus(window));
            }
            return new Window(old.count() + 1, old.resetAt());
        });
        Window current = windows.get(key);
        if (current != null && current.count() > limit) {
            throw ApiException.tooManyRequests("操作太频繁，请稍后再试");
        }
        if (windows.size() > 20000) {
            windows.entrySet().removeIf(e -> now.isAfter(e.getValue().resetAt()));
        }
    }

    public int used(String key) {
        Window w = windows.get(key);
        return w == null ? 0 : w.count();
    }
}
