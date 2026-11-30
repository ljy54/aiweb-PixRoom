package com.pixroom.life;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;

/**
 * 生活引擎持久化。所有权威 ID、时间、版本由服务端写入；模型输出永远不能直接落这些字段。
 * 时间在 Java 侧统一使用 epoch millis，数据库列使用 DATETIME(3)。
 */
@Repository
public class LifeRepository {

    private final JdbcTemplate jdbc;
    public void recordUsage(long userId, String purpose, com.pixroom.ai.AiModelClient.TokenUsage usage) {
        jdbc.update("INSERT INTO pet_model_usage(id,user_id,purpose,input_tokens,output_tokens) VALUES(?,?,?,?,?)",
                java.util.UUID.randomUUID().toString(),userId,purpose,usage==null?null:usage.input(),usage==null?null:usage.output());
    }

    public int recentFailureCount(long userId) {
        List<String> rows = jdbc.queryForList("SELECT CONCAT(purpose, ':', status) FROM pet_ai_run "
                + "WHERE user_id=? AND purpose IN ('PLAN','PLAN_RESET') ORDER BY id DESC LIMIT 9",
                String.class, userId);
        int count = 0;
        for (String row : rows) {
            // 用户更新模型配置时写入 PLAN_RESET 标记：旧 Key 的连续失败不能拖住新配置的自主思考。
            if (!"PLAN:FAILED".equals(row)) break;
            count++;
        }
        return count;
    }

    public long retryDelay(long userId, long base) {
        return Math.min(3_600_000L, base * (1L << Math.min(6,Math.max(0,recentFailureCount(userId)-1))));
    }

    public LifeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Runtime(long userId, boolean enabled, long contextRevision, long nextWakeAt,
                          String leaseOwner, Long leaseUntil, Long activePlanId, Long lastPlanAt,
                          long lastSeenAt, int backgroundWindowHours, String activityLevel,
                          String pendingRequest, Long pendingRequestAt, long createdAt, long updatedAt) {
        public boolean hasPendingRequest() {
            return pendingRequest != null && !pendingRequest.isBlank();
        }
    }

    public record Thought(long id, long userId, String text, String kind, Long planId, String status,
                          String generationSource, String personaVersion, long createdAt, long expiresAt) {
    }

    public record Plan(long id, long userId, long thoughtId, String goal, String status, String origin,
                       long contextRevision, Integer roomVersion, long expiresAt, String cancelReason,
                       long createdAt, long completedAt) {
        public boolean active() {
            return "PENDING".equals(status) || "RUNNING".equals(status);
        }
    }

    public record Step(long id, long planId, long userId, int stepIndex, String type, String payloadJson,
                       String status, Long startedAt, Long completedAt, Long resultEventId,
                       String failureCode, String failureDetail) {
        public boolean terminal() {
            return "SUCCEEDED".equals(status) || "FAILED".equals(status) || "CANCELLED".equals(status);
        }
    }

    public record AiRun(long id, long userId, String purpose, String triggerKey, String model, String status,
                        String promptVersion, int latencyMs, String failureCode, String responseSummary,
                        long createdAt) {
    }

    // ---------------------------------------------------------------- runtime

    public void ensureRuntime(long userId, long now) {
        ensureRuntime(userId, now, now);
    }

    public void ensureRuntime(long userId, long nextWakeAt, long now) {
        jdbc.update("INSERT INTO pet_life_runtime(user_id,next_wake_at,last_seen_at,activity_level,"
                        + "created_at,updated_at) VALUES(?,?,?, 'NORMAL', ?,?) "
                        + "ON DUPLICATE KEY UPDATE last_seen_at=VALUES(last_seen_at)",
                userId, timestamp(nextWakeAt), timestamp(now), timestamp(now), timestamp(now));
    }

    public Runtime findRuntime(long userId) {
        List<Runtime> rows = jdbc.query("SELECT * FROM pet_life_runtime WHERE user_id=?",
                (rs, index) -> runtime(rs), userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Runtime findRuntimeForUpdate(long userId) {
        List<Runtime> rows = jdbc.query("SELECT * FROM pet_life_runtime WHERE user_id=? FOR UPDATE",
                (rs, index) -> runtime(rs), userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public boolean sharedActivityRunning(long userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM shared_activity WHERE running_user_id=?
                    AND last_heartbeat_at > NOW(3) - INTERVAL '2' HOUR)
                """, Boolean.class, userId));
    }

    public List<Long> dueUserIds(long now, int limit) {
        // enabled=0（用户暂停）也要参与 tick：只推进已经发生的物理动作，不产生新规划。
        return jdbc.queryForList("SELECT user_id FROM pet_life_runtime "
                + "WHERE (next_wake_at<=? OR (lease_until IS NOT NULL AND lease_until<?)) "
                + "AND (lease_until IS NULL OR lease_until<?) "
                + "AND NOT EXISTS (SELECT 1 FROM shared_activity WHERE running_user_id=pet_life_runtime.user_id "
                + "AND last_heartbeat_at > NOW(3) - INTERVAL '2' HOUR) "
                + "ORDER BY next_wake_at LIMIT ?", Long.class,
                timestamp(now), timestamp(now), timestamp(now), Math.max(1, limit));
    }

    public boolean claimLease(long userId, String owner, long now, long until) {
        return jdbc.update("UPDATE pet_life_runtime SET lease_owner=?,lease_until=?,updated_at=? "
                        + "WHERE user_id=? AND (lease_until IS NULL OR lease_until<=?) "
                        + "AND (next_wake_at<=? OR (lease_until IS NOT NULL AND lease_until<=?))",
                owner, timestamp(until), timestamp(now), userId, timestamp(now),
                timestamp(now), timestamp(now)) > 0;
    }

    public void releaseLease(long userId, String owner) {
        jdbc.update("UPDATE pet_life_runtime SET lease_owner=NULL,lease_until=NULL,updated_at=? "
                + "WHERE user_id=? AND lease_owner=?", timestamp(System.currentTimeMillis()), userId, owner);
    }

    public boolean ownsLease(long userId, String owner, long now) {
        Runtime runtime = findRuntime(userId);
        return runtime != null && owner.equals(runtime.leaseOwner())
                && runtime.leaseUntil() != null && runtime.leaseUntil() > now;
    }

    public void touchSeen(long userId, long now) {
        jdbc.update("UPDATE pet_life_runtime SET last_seen_at=?,updated_at=? WHERE user_id=?",
                timestamp(now), timestamp(now), userId);
    }

    public void bumpRevisionAndWake(long userId, long now) {
        jdbc.update("UPDATE pet_life_runtime SET context_revision=context_revision+1,"
                        + "next_wake_at=CASE WHEN next_wake_at<? THEN next_wake_at ELSE ? END,updated_at=? "
                        + "WHERE user_id=?",
                timestamp(now), timestamp(now), timestamp(now), userId);
    }

    public void setNextWake(long userId, long nextWakeAt, long now) {
        jdbc.update("UPDATE pet_life_runtime SET next_wake_at=?,updated_at=? WHERE user_id=?",
                timestamp(nextWakeAt), timestamp(now), userId);
    }

    public void setNextWakeOwned(long userId, long nextWakeAt, long now, String owner) {
        jdbc.update("UPDATE pet_life_runtime SET next_wake_at=?,updated_at=? WHERE user_id=? AND lease_owner=? AND lease_until>?",
                timestamp(nextWakeAt), timestamp(now), userId, owner, timestamp(now));
    }

    public void updateAfterRun(long userId, Long activePlanId, long nextWakeAt, Long lastPlanAt, long now) {
        jdbc.update("UPDATE pet_life_runtime SET active_plan_id=?,next_wake_at=?,"
                        + "last_plan_at=COALESCE(?,last_plan_at),updated_at=? WHERE user_id=?",
                activePlanId, timestamp(nextWakeAt), lastPlanAt == null ? null : timestamp(lastPlanAt),
                timestamp(now), userId);
    }

    public void setEnabled(long userId, boolean enabled, long nextWakeAt, long now) {
        jdbc.update("UPDATE pet_life_runtime SET enabled=?,context_revision=context_revision+1,next_wake_at=?,updated_at=? WHERE user_id=?",
                enabled ? 1 : 0, timestamp(nextWakeAt), timestamp(now), userId);
    }

    public void setBackgroundWindow(long userId, int hours, long now) {
        jdbc.update("UPDATE pet_life_runtime SET background_window_hours=?,updated_at=? WHERE user_id=?",
                Math.max(0, Math.min(168, hours)), timestamp(now), userId);
    }

    public void setActivityLevel(long userId, String level, long now) {
        jdbc.update("UPDATE pet_life_runtime SET activity_level=?,updated_at=? WHERE user_id=?",
                level, timestamp(now), userId);
    }

    public void setRequest(long userId, String request, long now) {
        jdbc.update("UPDATE pet_life_runtime SET pending_request=?,pending_request_at=?,"
                        + "context_revision=context_revision+1,next_wake_at=?,updated_at=? WHERE user_id=?",
                request, timestamp(now), timestamp(now), timestamp(now), userId);
    }

    public void clearRequest(long userId, long now) {
        jdbc.update("UPDATE pet_life_runtime SET pending_request=NULL,pending_request_at=NULL,updated_at=? "
                + "WHERE user_id=?", timestamp(now), userId);
    }

    // ---------------------------------------------------------------- thoughts

    public Thought findActiveThought(long userId, long now) {
        List<Thought> rows = jdbc.query("SELECT * FROM pet_thought WHERE user_id=? AND status='ACTIVE' "
                + "AND expires_at>? ORDER BY id DESC LIMIT 1", (rs, index) -> thought(rs),
                userId, timestamp(now));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Thought findThought(long thoughtId) {
        List<Thought> rows = jdbc.query("SELECT * FROM pet_thought WHERE id=?",
                (rs, index) -> thought(rs), thoughtId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public long insertThought(long userId, String text, String kind, String source, String personaVersion,
                              long now, long expiresAt) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO pet_thought"
                    + "(user_id,text,kind,status,generation_source,persona_version,created_at,expires_at,updated_at) "
                    + "VALUES(?,?,?,'ACTIVE',?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, userId);
            statement.setString(2, text);
            statement.setString(3, kind);
            statement.setString(4, source);
            statement.setString(5, personaVersion);
            statement.setTimestamp(6, timestamp(now));
            statement.setTimestamp(7, timestamp(expiresAt));
            statement.setTimestamp(8, timestamp(now));
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    public void linkThoughtPlan(long thoughtId, long planId) {
        jdbc.update("UPDATE pet_thought SET plan_id=?,updated_at=? WHERE id=?",
                planId, timestamp(System.currentTimeMillis()), thoughtId);
    }

    public void expireThoughts(long userId, long now) {
        jdbc.update("UPDATE pet_thought SET status='EXPIRED',updated_at=? "
                + "WHERE user_id=? AND status='ACTIVE' AND expires_at<=?", timestamp(now), userId, timestamp(now));
    }

    public void cancelActiveThoughts(long userId, long now) {
        jdbc.update("UPDATE pet_thought SET status='CANCELLED',updated_at=? WHERE user_id=? AND status='ACTIVE'",
                timestamp(now), userId);
    }

    public void cancelThought(long thoughtId, long now) {
        jdbc.update("UPDATE pet_thought SET status='CANCELLED',updated_at=? WHERE id=? AND status='ACTIVE'",
                timestamp(now), thoughtId);
    }

    public void cancelThoughtByPlan(long planId, long now) {
        jdbc.update("UPDATE pet_thought SET status='CANCELLED',updated_at=? "
                + "WHERE plan_id=? AND status='ACTIVE'", timestamp(now), planId);
    }

    public void expireThoughtByPlan(long planId, long now) {
        jdbc.update("UPDATE pet_thought SET status='EXPIRED',updated_at=? "
                + "WHERE plan_id=? AND status='ACTIVE'", timestamp(now), planId);
    }

    // ---------------------------------------------------------------- plans

    public Plan findPlan(long planId) {
        List<Plan> rows = jdbc.query("SELECT * FROM pet_plan WHERE id=?", (rs, index) -> plan(rs), planId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Plan findPlan(long userId, long planId) {
        List<Plan> rows = jdbc.query("SELECT * FROM pet_plan WHERE user_id=? AND id=?",
                (rs, index) -> plan(rs), userId, planId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Plan findActivePlan(long userId) {
        List<Plan> rows = jdbc.query("SELECT * FROM pet_plan WHERE user_id=? "
                        + "AND status IN ('PENDING','RUNNING') ORDER BY id DESC LIMIT 1",
                (rs, index) -> plan(rs), userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Plan findLatestPlan(long userId) {
        List<Plan> rows = jdbc.query("SELECT * FROM pet_plan WHERE user_id=? ORDER BY id DESC LIMIT 1",
                (rs, index) -> plan(rs), userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public long insertPlan(long userId, long thoughtId, String goal, String origin, long contextRevision,
                           Integer roomVersion, long now, long expiresAt) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO pet_plan"
                    + "(user_id,thought_id,goal,status,origin,context_revision,room_version,expires_at,"
                    + "created_at,updated_at) VALUES(?,?,?,'PENDING',?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, userId);
            statement.setLong(2, thoughtId);
            statement.setString(3, goal);
            statement.setString(4, origin);
            statement.setLong(5, contextRevision);
            if (roomVersion == null) statement.setNull(6, java.sql.Types.INTEGER);
            else statement.setInt(6, roomVersion);
            statement.setTimestamp(7, timestamp(expiresAt));
            statement.setTimestamp(8, timestamp(now));
            statement.setTimestamp(9, timestamp(now));
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    public void updatePlanStatus(long planId, String status, String reason, Long completedAt, long now) {
        // 终态只能从活动态写入，避免取消/旧 worker 的结果互相覆盖。
        jdbc.update("UPDATE pet_plan SET status=?,cancel_reason=?,completed_at=?,updated_at=? "
                        + "WHERE id=? AND status IN ('PENDING','RUNNING')",
                status, reason, completedAt == null ? null : timestamp(completedAt), timestamp(now), planId);
    }

    public void touchSeenOrCreate(long userId, long initialNextWakeAt, long now) {
        int updated = jdbc.update("UPDATE pet_life_runtime SET last_seen_at=?,updated_at=? WHERE user_id=?",
                timestamp(now), timestamp(now), userId);
        if (updated == 0) {
            ensureRuntime(userId, initialNextWakeAt, now);
        }
    }

    public void expirePlans(long userId, long now) {
        List<Long> ids = jdbc.queryForList("SELECT id FROM pet_plan WHERE user_id=? "
                + "AND status IN ('PENDING','RUNNING') AND expires_at<=?", Long.class, userId, timestamp(now));
        for (Long id : ids) {
            jdbc.update("UPDATE pet_plan SET status='EXPIRED',cancel_reason='时间到了',completed_at=?,"
                    + "updated_at=? WHERE id=?", timestamp(now), timestamp(now), id);
            jdbc.update("UPDATE pet_plan_step SET status='CANCELLED',completed_at=?,failure_code='EXPIRED' "
                    + "WHERE plan_id=? AND status IN ('PENDING','RUNNING')", timestamp(now), id);
            jdbc.update("UPDATE pet_thought SET status='EXPIRED',updated_at=? WHERE plan_id=? AND status='ACTIVE'",
                    timestamp(now), id);
        }
    }

    /** 用户取消：只处理本人、仍活动的计划；幂等。 */
    public boolean cancelPlan(long userId, long planId, String reason, long now) {
        int updated = jdbc.update("UPDATE pet_plan SET status='CANCELLED',cancel_reason=?,completed_at=?,"
                + "updated_at=? WHERE id=? AND user_id=? AND status IN ('PENDING','RUNNING')",
                reason, timestamp(now), timestamp(now), planId, userId);
        if (updated == 0) return false;
        jdbc.update("UPDATE pet_plan_step SET status='CANCELLED',completed_at=?,failure_code='CANCELLED' "
                + "WHERE plan_id=? AND status IN ('PENDING','RUNNING')", timestamp(now), planId);
        jdbc.update("UPDATE pet_thought SET status='CANCELLED',updated_at=? WHERE plan_id=? AND status='ACTIVE'",
                timestamp(now), planId);
        jdbc.update("UPDATE pet_life_runtime SET active_plan_id=NULL WHERE user_id=? AND active_plan_id=?",
                userId, planId);
        return true;
    }

    // ---------------------------------------------------------------- steps

    public long insertStep(long planId, long userId, int stepIndex, String type, String payloadJson) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO pet_plan_step"
                    + "(plan_id,user_id,step_index,type,payload_json,status) VALUES(?,?,?,?,?,'PENDING')",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, planId);
            statement.setLong(2, userId);
            statement.setInt(3, stepIndex);
            statement.setString(4, type);
            statement.setString(5, payloadJson);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    public List<Step> findSteps(long planId) {
        return jdbc.query("SELECT * FROM pet_plan_step WHERE plan_id=? ORDER BY step_index",
                (rs, index) -> step(rs), planId);
    }

    public Step nextPendingStep(long planId) {
        List<Step> rows = jdbc.query("SELECT * FROM pet_plan_step WHERE plan_id=? AND status='PENDING' "
                + "ORDER BY step_index LIMIT 1", (rs, index) -> step(rs), planId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Step findRunningStep(long planId) {
        List<Step> rows = jdbc.query("SELECT * FROM pet_plan_step WHERE plan_id=? AND status='RUNNING' "
                + "ORDER BY step_index LIMIT 1", (rs, index) -> step(rs), planId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Step findStep(long stepId) {
        List<Step> rows = jdbc.query("SELECT * FROM pet_plan_step WHERE id=?",
                (rs, index) -> step(rs), stepId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public boolean markStepRunning(long stepId, long now) {
        return jdbc.update("UPDATE pet_plan_step SET status='RUNNING',started_at=?,failure_code=NULL,"
                + "failure_detail=NULL WHERE id=? AND status='PENDING'", timestamp(now), stepId) > 0;
    }

    public void markStepSucceeded(long stepId, Long eventId, long now) {
        jdbc.update("UPDATE pet_plan_step SET status='SUCCEEDED',completed_at=?,result_event_id=? "
                + "WHERE id=? AND status='RUNNING'", timestamp(now), eventId, stepId);
    }

    public void markStepFailed(long stepId, String code, String detail, long now) {
        jdbc.update("UPDATE pet_plan_step SET status='FAILED',completed_at=?,failure_code=?,failure_detail=? "
                + "WHERE id=? AND status='RUNNING'", timestamp(now), code, truncate(detail, 160), stepId);
    }

    public void markStepCancelled(long stepId, long now) {
        jdbc.update("UPDATE pet_plan_step SET status='CANCELLED',completed_at=?,failure_code='CANCELLED' "
                + "WHERE id=? AND status IN ('PENDING','RUNNING')", timestamp(now), stepId);
    }

    public void resetStaleRunningStep(long stepId, long now) {
        jdbc.update("UPDATE pet_plan_step SET status='PENDING',started_at=NULL WHERE id=? AND status='RUNNING'",
                timestamp(now), stepId);
    }

    /** 已完成但调度器没来得及回写的步骤：用真实事件兜底，不允许重复执行。 */
    public Long findEventAfter(long userId, String eventType, String scene, long since) {
        List<Long> ids;
        if (scene == null) {
            ids = jdbc.queryForList("SELECT id FROM pet_life_event WHERE user_id=? AND event_type=? "
                            + "AND occurred_at>=? ORDER BY id DESC LIMIT 1",
                    Long.class, userId, eventType, timestamp(since));
        } else {
            ids = jdbc.queryForList("SELECT id FROM pet_life_event WHERE user_id=? AND event_type=? "
                            + "AND scene=? AND occurred_at>=? ORDER BY id DESC LIMIT 1",
                    Long.class, userId, eventType, scene, timestamp(since));
        }
        return ids.isEmpty() ? null : ids.get(0);
    }

    public List<Long> activePlanIds(long userId) {
        return jdbc.queryForList("SELECT id FROM pet_plan WHERE user_id=? "
                + "AND status IN ('PENDING','RUNNING') ORDER BY id", Long.class, userId);
    }

    // ---------------------------------------------------------------- ai runs / evidence

    public void insertAiRun(long userId, String purpose, String triggerKey, String model, String status,
                            String promptVersion, int latencyMs, String failureCode, String summary, long now) {
        jdbc.update("INSERT INTO pet_ai_run(user_id,purpose,trigger_key,model,status,prompt_version,"
                        + "latency_ms,failure_code,response_summary,created_at) VALUES(?,?,?,?,?,?,?,?,?,?)",
                userId, purpose, truncate(triggerKey, 64), truncate(model, 64), status, promptVersion,
                latencyMs, failureCode, truncate(summary, 200), timestamp(now));
    }

    public long countRunsToday(long userId, long start, long end) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM pet_ai_run WHERE user_id=? "
                + "AND purpose='PLAN' AND created_at>=? AND created_at<?", Long.class,
                userId, timestamp(start), timestamp(end));
        return count == null ? 0 : count;
    }

    public AiRun findLastAiRun(long userId) {
        List<AiRun> rows = jdbc.query("SELECT * FROM pet_ai_run WHERE user_id=? ORDER BY id DESC LIMIT 1",
                (rs, index) -> aiRun(rs), userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 只看规划调用：聊天/看图/共读等调用的时间不能用来推移自主思考的退避。 */
    public AiRun findLastPlanRun(long userId) {
        List<AiRun> rows = jdbc.query("SELECT * FROM pet_ai_run WHERE user_id=? AND purpose='PLAN' "
                + "ORDER BY id DESC LIMIT 1", (rs, index) -> aiRun(rs), userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 模型配置变更：写一条审计标记，让连续失败计数从这里重新开始。 */
    public void resetPlanFailureStreak(long userId, long now) {
        insertAiRun(userId, "PLAN_RESET", "CONFIG", "config", "SUCCESS",
                "config-change", 0, null, "模型配置已更新", now);
    }

    public void markLastAiRun(long userId, String status, String failureCode, String summary) {
        Long id = jdbc.queryForObject("SELECT COALESCE(MAX(id),0) FROM pet_ai_run WHERE user_id=?",
                Long.class, userId);
        if (id == null || id == 0) return;
        jdbc.update("UPDATE pet_ai_run SET status=?,failure_code=?,response_summary=? WHERE id=?",
                status, failureCode, truncate(summary, 200), id);
    }

    /** 只改状态与失败分类，保留模型原始输出摘要用于排查。 */
    public void markLastAiRunStatus(long userId, String status, String failureCode) {
        Long id = jdbc.queryForObject("SELECT COALESCE(MAX(id),0) FROM pet_ai_run WHERE user_id=?",
                Long.class, userId);
        if (id == null || id == 0) return;
        jdbc.update("UPDATE pet_ai_run SET status=?,failure_code=? WHERE id=?",
                status, failureCode, id);
    }

    public void insertEvidence(long userId, String ownerType, long ownerId, String sourceType,
                               long sourceId, long now) {
        jdbc.update("INSERT INTO pet_life_evidence(user_id,owner_type,owner_id,source_type,source_id,created_at) "
                + "VALUES(?,?,?,?,?,?)", userId, ownerType, ownerId, sourceType, sourceId, timestamp(now));
    }

    public record EvidenceOwner(String ownerType, long ownerId) {
    }

    public List<EvidenceOwner> findEvidenceOwners(long userId, String sourceType, long sourceId) {
        return jdbc.query("SELECT DISTINCT owner_type,owner_id FROM pet_life_evidence "
                        + "WHERE user_id=? AND source_type=? AND source_id=?",
                (rs, index) -> new EvidenceOwner(rs.getString(1), rs.getLong(2)), userId, sourceType, sourceId);
    }

    public void deleteEvidenceBySource(long userId, String sourceType, long sourceId) {
        jdbc.update("DELETE FROM pet_life_evidence WHERE user_id=? AND source_type=? AND source_id=?",
                userId, sourceType, sourceId);
    }

    // ---------------------------------------------------------------- mapping

    private static Runtime runtime(ResultSet rs) throws SQLException {
        return new Runtime(rs.getLong("user_id"), rs.getBoolean("enabled"),
                rs.getLong("context_revision"), millis(rs, "next_wake_at"),
                rs.getString("lease_owner"), nullableMillis(rs, "lease_until"),
                (Long) rs.getObject("active_plan_id", Long.class), nullableMillis(rs, "last_plan_at"),
                millis(rs, "last_seen_at"), rs.getInt("background_window_hours"),
                rs.getString("activity_level"), rs.getString("pending_request"),
                nullableMillis(rs, "pending_request_at"),
                millis(rs, "created_at"), millis(rs, "updated_at"));
    }

    private static Thought thought(ResultSet rs) throws SQLException {
        return new Thought(rs.getLong("id"), rs.getLong("user_id"), rs.getString("text"),
                rs.getString("kind"), (Long) rs.getObject("plan_id", Long.class), rs.getString("status"),
                rs.getString("generation_source"), rs.getString("persona_version"),
                millis(rs, "created_at"), millis(rs, "expires_at"));
    }

    private static Plan plan(ResultSet rs) throws SQLException {
        Integer roomVersion = (Integer) rs.getObject("room_version", Integer.class);
        return new Plan(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("thought_id"),
                rs.getString("goal"), rs.getString("status"), rs.getString("origin"),
                rs.getLong("context_revision"), roomVersion, millis(rs, "expires_at"),
                rs.getString("cancel_reason"), millis(rs, "created_at"),
                rs.getTimestamp("completed_at") == null ? 0L : millis(rs, "completed_at"));
    }

    private static Step step(ResultSet rs) throws SQLException {
        return new Step(rs.getLong("id"), rs.getLong("plan_id"), rs.getLong("user_id"),
                rs.getInt("step_index"), rs.getString("type"), rs.getString("payload_json"),
                rs.getString("status"), nullableMillis(rs, "started_at"), nullableMillis(rs, "completed_at"),
                (Long) rs.getObject("result_event_id", Long.class), rs.getString("failure_code"),
                rs.getString("failure_detail"));
    }

    private static AiRun aiRun(ResultSet rs) throws SQLException {
        return new AiRun(rs.getLong("id"), rs.getLong("user_id"), rs.getString("purpose"),
                rs.getString("trigger_key"), rs.getString("model"), rs.getString("status"),
                rs.getString("prompt_version"), rs.getInt("latency_ms"), rs.getString("failure_code"),
                rs.getString("response_summary"), millis(rs, "created_at"));
    }

    private static Timestamp timestamp(long millis) {
        return new Timestamp(millis);
    }

    private static long millis(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? 0L : value.getTime();
    }

    private static Long nullableMillis(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.getTime();
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
