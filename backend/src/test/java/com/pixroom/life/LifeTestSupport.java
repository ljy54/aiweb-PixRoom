package com.pixroom.life;

import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

/** H2 测试夹具：与 V12 字段一致的最小 schema，以及可复用的规划上下文。 */
final class LifeTestSupport {

    private LifeTestSupport() {
    }

    /** 可推进的测试时钟；计划/唤醒断言都依赖它。 */
    public static final class MutableClock extends Clock {
        private long millis;

        public MutableClock(Instant instant) {
            this.millis = instant.toEpochMilli();
        }

        public void plus(long delta) {
            millis += delta;
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(millis); }
        @Override public long millis() { return millis; }
    }

    static JdbcTemplate h2(String name) {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:" + name + "-" + System.nanoTime()
                        + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE pet_life_runtime("
                + "user_id BIGINT PRIMARY KEY, enabled TINYINT DEFAULT 1, context_revision BIGINT DEFAULT 1,"
                + "next_wake_at DATETIME(3), lease_owner VARCHAR(64), lease_until DATETIME(3),"
                + "active_plan_id BIGINT, last_plan_at DATETIME(3), last_seen_at DATETIME(3),"
                + "background_window_hours INT DEFAULT 24, activity_level VARCHAR(16) DEFAULT 'NORMAL',"
                + "pending_request VARCHAR(160),"
                + "pending_request_at DATETIME(3), created_at DATETIME(3), updated_at DATETIME(3))");
        jdbc.execute("CREATE TABLE pet_thought("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, text VARCHAR(200), kind VARCHAR(16),"
                + "plan_id BIGINT, status VARCHAR(16), generation_source VARCHAR(16),"
                + "persona_version VARCHAR(24), created_at DATETIME(3), expires_at DATETIME(3),"
                + "updated_at DATETIME(3))");
        jdbc.execute("CREATE TABLE pet_plan("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, thought_id BIGINT, goal VARCHAR(120),"
                + "status VARCHAR(16), origin VARCHAR(16), context_revision BIGINT, room_version INT,"
                + "expires_at DATETIME(3), cancel_reason VARCHAR(160), created_at DATETIME(3),"
                + "updated_at DATETIME(3), completed_at DATETIME(3))");
        jdbc.execute("CREATE TABLE pet_plan_step("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, plan_id BIGINT, user_id BIGINT, step_index INT,"
                + "type VARCHAR(16), payload_json LONGTEXT, status VARCHAR(16), started_at DATETIME(3),"
                + "completed_at DATETIME(3), result_event_id BIGINT, failure_code VARCHAR(32),"
                + "failure_detail VARCHAR(160))");
        jdbc.execute("CREATE TABLE pet_ai_run("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, purpose VARCHAR(24),"
                + "trigger_key VARCHAR(64), model VARCHAR(64), status VARCHAR(16),"
                + "prompt_version VARCHAR(24), latency_ms INT, failure_code VARCHAR(32),"
                + "response_summary VARCHAR(200), created_at DATETIME(3))");
        jdbc.execute("CREATE TABLE pet_model_usage(id VARCHAR(36) PRIMARY KEY,user_id BIGINT,purpose VARCHAR(24),input_tokens INT,output_tokens INT,created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        jdbc.execute("CREATE TABLE pet_daily_reflection(user_id BIGINT NOT NULL,reflection_day VARCHAR(10) NOT NULL,"
                + "status VARCHAR(20) NOT NULL,summary VARCHAR(600),interest VARCHAR(160),"
                + "share_text VARCHAR(200),evidence_json LONGTEXT,created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
                + "PRIMARY KEY(user_id,reflection_day))");
        jdbc.execute("CREATE TABLE pet_life_evidence("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, owner_type VARCHAR(16),"
                + "owner_id BIGINT, source_type VARCHAR(16), source_id BIGINT, created_at DATETIME(3))");
        jdbc.execute("CREATE TABLE private_world(user_id BIGINT PRIMARY KEY, version BIGINT NOT NULL,"
                + "state_json LONGTEXT NOT NULL)");
        jdbc.execute("CREATE TABLE pet_life_event("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, pet_id BIGINT, scene VARCHAR(16),"
                + "event_type VARCHAR(24), origin VARCHAR(16), title VARCHAR(80), detail VARCHAR(300),"
                + "component_id BIGINT, dedupe_key VARCHAR(64), memory_state VARCHAR(16),"
                + "memory_id BIGINT, occurred_at DATETIME(3), created_at DATETIME(3))");
        // 共同活动（V24）：生命调度需要识别“用户正在一起听歌/读书/观星”，据此暂停自主规划。
        jdbc.execute("CREATE TABLE shared_activity("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, pet_id BIGINT,"
                + "kind VARCHAR(16), ref_id BIGINT, chapter_index INT, state VARCHAR(12),"
                + "started_at DATETIME(3), ended_at DATETIME(3), last_heartbeat_at DATETIME(3) NOT NULL,"
                + "progress_json LONGTEXT, reflection_requested TINYINT DEFAULT 0,"
                + "running_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN state = 'RUNNING' THEN user_id END))");
        return jdbc;
    }

    static LifeProperties props() {
        return new LifeProperties(true, true, 15_000, 20, 90, 30,
                180, 30, 30, 900, 24, 24);
    }

    static PetLifeEventVO event(long id, String scene, String type, String title) {
        return new PetLifeEventVO(id, scene, type, "WORLD", title, title + "的细节", null,
                LocalDateTime.of(2026, 11, 5, 10, 30));
    }

    static LifeContextBuilder.BuiltContext context(long revision) {
        return context(revision, List.of(
                new LifeContextBuilder.TargetOption("room:67", "HOME", "家具", "暖色落地灯",
                        List.of("EXPLORE", "READ"))));
    }

    /** 带花园创作候选的上下文：用于验证模型只能选择真实存在的装饰/建造候选。 */
    static LifeContextBuilder.BuiltContext contextWithCreation(long revision) {
        return context(revision, List.of(
                new LifeContextBuilder.TargetOption("room:67", "HOME", "家具", "暖色落地灯",
                        List.of("EXPLORE", "READ")),
                new LifeContextBuilder.TargetOption("shell", "GARDEN", "创作候选", "小贝壳",
                        List.of("DECORATE")),
                new LifeContextBuilder.TargetOption("reading_pavilion", "GARDEN", "创作候选", "读书亭",
                        List.of("PROPOSE_BUILDING"))));
    }

    private static LifeContextBuilder.BuiltContext context(long revision,
                                                          List<LifeContextBuilder.TargetOption> targets) {
        PetRelationshipVO relationship = new PetRelationshipVO(30, 18, 12, 0, 60, 2, 3);
        List<PetLifeEventVO> events = List.of(
                event(321L, "HOME", "ROOM_EDIT", "房间换了新样子"),
                event(320L, "BEACH", "WATCH_WAVES", "小鲸听海看浪"));
        List<PetMemoryService.MemoryHit> memories = List.of(new PetMemoryService.MemoryHit(
                18L, "PREFERENCE", "主人喜欢暖色的小灯", 4, LocalDateTime.now().minusDays(2), 0.9));
        List<LifeContextBuilder.ActivityOption> activities = List.of(
                new LifeContextBuilder.ActivityOption("HOME", "EXPLORE", "在房间里看看", 2),
                new LifeContextBuilder.ActivityOption("HOME", "REST", "歇一会儿", 1),
                new LifeContextBuilder.ActivityOption("BEACH", "REST", "歇一会儿", 1),
                new LifeContextBuilder.ActivityOption("GARDEN", "READ", "安静读书", 1));
        return new LifeContextBuilder.BuiltContext(1L, 1L, "小鲸", "WHALE", 2, 81, 60, 20,
                relationship, revision, 375L, 12, "BEACH", "IDLE", "REST", "歇一会儿", null,
                events, memories, targets, activities, null, null, null, null, null,
                "你是小鲸，温柔、好奇，有自己的兴趣。", "xiaojing-v1",
                1_793_848_838_703L, java.util.Set.of());
    }
}
