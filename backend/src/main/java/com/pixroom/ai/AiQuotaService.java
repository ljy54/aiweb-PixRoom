package com.pixroom.ai;

import com.pixroom.common.config.AiProperties;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单机 AI 配额：每用户每日 N 次，重启清零（作业环境不引入 Redis）。
 */
@Component
public class AiQuotaService {

    private record Counter(LocalDate day, AtomicInteger used) {
    }

    private final Map<Long, Counter> counters = new ConcurrentHashMap<>();
    private final AiProperties properties;

    public AiQuotaService(AiProperties properties) {
        this.properties = properties;
    }

    public int usedToday(long userId) {
        Counter counter = counters.get(userId);
        if (counter == null || !counter.day().equals(LocalDate.now())) {
            return 0;
        }
        return counter.used().get();
    }

    public boolean tryConsume(long userId) {
        LocalDate today = LocalDate.now();
        Counter counter = counters.compute(userId, (id, old) -> {
            if (old == null || !old.day().equals(today)) {
                return new Counter(today, new AtomicInteger(0));
            }
            return old;
        });
        return counter.used().incrementAndGet() <= properties.dailyLimit();
    }

    public int dailyLimit() {
        return properties.dailyLimit();
    }
}
