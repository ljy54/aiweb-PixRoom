package com.pixroom.life;

import com.pixroom.ai.AiModelClient;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class LifeBudgetControllerTest {

    @Test
    void budgetCountsOnlyPlanAttemptsAndReportsKnownUsage() {
        var jdbc = LifeTestSupport.h2("life-budget");
        var repository = new LifeRepository(jdbc);
        var clock = new LifeTestSupport.MutableClock(Instant.now());
        long now = clock.millis();
        repository.ensureRuntime(3L, now);
        repository.insertAiRun(3L, "PLAN", "t1", "m", "FAILED", "v1", 10, "TOOMANYREQUESTS", null, now);
        repository.insertAiRun(3L, "PLAN", "t2", "m", "SUCCEEDED", "v1", 10, null, "ok", now);
        repository.insertAiRun(3L, "REFLECT", "day", "m", "SUCCEEDED", "daily-v1", 10, null, "ok", now);
        repository.recordUsage(3L, "PLAN", new AiModelClient.TokenUsage(10, 20));
        repository.recordUsage(3L, "PLAN", new AiModelClient.TokenUsage(20, 40));
        repository.recordUsage(3L, "PLAN", null);
        String day = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();
        jdbc.update("INSERT INTO pet_daily_reflection(user_id,reflection_day,status,summary) VALUES(?,?,?,?)",
                3L, day, "SUCCEEDED", "今天读了书");

        var budget = new LifeBudgetController(jdbc, repository).budget(3L).data();

        assertThat(budget.planningAttempts()).isEqualTo(2);
        assertThat(budget.planningLimit()).isEqualTo(40);
        assertThat(budget.reflectionAttempts()).isEqualTo(1);
        assertThat(budget.inputTokens()).isEqualTo(30);
        assertThat(budget.outputTokens()).isEqualTo(60);
        assertThat(budget.unreportedCalls()).isEqualTo(1);
    }

    @Test
    void budgetForAnotherUserDoesNotLeakRows() {
        var jdbc = LifeTestSupport.h2("life-budget-isolation");
        var repository = new LifeRepository(jdbc);
        var clock = new LifeTestSupport.MutableClock(Instant.parse("2026-11-05T04:00:00Z"));
        repository.ensureRuntime(3L, clock.millis());
        repository.recordUsage(3L, "PLAN", new AiModelClient.TokenUsage(10, 20));

        var budget = new LifeBudgetController(jdbc, repository).budget(4L).data();

        assertThat(budget.inputTokens()).isNull();
        assertThat(budget.outputTokens()).isNull();
        assertThat(budget.planningAttempts()).isZero();
    }
}
