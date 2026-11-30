package com.pixroom.life;
import com.pixroom.common.api.Result;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.sql.Timestamp;
import java.util.Map;
@RestController
public class LifeBudgetController {
    private final JdbcTemplate jdbc;
    private final LifeRepository repository;
    public LifeBudgetController(JdbcTemplate jdbc, LifeRepository repository) { this.jdbc=jdbc; this.repository=repository; }
    public record Budget(long planningAttempts, int planningLimit, long reflectionAttempts, Long inputTokens, Long outputTokens, long unreportedCalls, int consecutiveFailures) {}
    @GetMapping("/api/pet/life-budget")
    public Result<Budget> budget(@RequestAttribute("userId") Long userId) {
        var zone=ZoneId.of("Asia/Shanghai");
        long start=LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli();
        long end=LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        var runtime=repository.findRuntime(userId);
        int limit=LifeActivityLevel.from(runtime==null?null:runtime.activityLevel()).dailyPlanningLimit();
        Map<String,Object> usage=jdbc.queryForMap("SELECT SUM(input_tokens) AS inputs,SUM(output_tokens) AS outputs,COUNT(CASE WHEN input_tokens IS NULL THEN 1 END) AS unknowns FROM pet_model_usage WHERE user_id=? AND created_at>=? AND created_at<?",userId,new Timestamp(start),new Timestamp(end));
        Long reflections=jdbc.queryForObject("SELECT COUNT(*) FROM pet_daily_reflection WHERE user_id=? AND reflection_day=?",Long.class,userId,LocalDate.now(zone).toString());
        return Result.ok(new Budget(repository.countRunsToday(userId,start,end),limit,reflections==null?0:reflections,
                number(usage.get("inputs")),number(usage.get("outputs")),number(usage.get("unknowns")),repository.recentFailureCount(userId)));
    }
    private static Long number(Object value) { return value==null?null:((Number)value).longValue(); }
}
