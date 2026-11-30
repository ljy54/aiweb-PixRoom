package com.pixroom.activity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 共同活动的 H2 测试夹具：字段以 V24/V25 迁移为准（含 generated column running_user_id），
 * 通过唯一索引保证「同一用户同一时间只有一个 RUNNING 活动」。
 */
final class ActivityTestSupport {

    private static final AtomicInteger NAMES = new AtomicInteger();

    record Db(JdbcTemplate jdbc, TransactionTemplate tx, DataSource dataSource) {
    }

    private ActivityTestSupport() {
    }

    static Db db(String name) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:" + name + "-" + NAMES.incrementAndGet()
                        + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        schema(jdbc);
        return new Db(jdbc, new TransactionTemplate(new DataSourceTransactionManager(dataSource)), dataSource);
    }

    private static void schema(JdbcTemplate jdbc) {
        jdbc.execute("CREATE TABLE app_user(id BIGINT PRIMARY KEY)");
        jdbc.execute("CREATE TABLE pet("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, name VARCHAR(40),"
                + "mood INT DEFAULT 70, energy INT DEFAULT 80, hunger INT DEFAULT 20)");
        jdbc.execute("CREATE TABLE user_media("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, kind VARCHAR(12) NOT NULL,"
                + "title VARCHAR(80) NOT NULL, mime VARCHAR(32) NOT NULL, storage_path VARCHAR(80) NOT NULL,"
                + "bytes BIGINT NOT NULL, duration_ms INT NOT NULL,"
                + "visibility VARCHAR(12) NOT NULL DEFAULT 'PRIVATE', deleted_at DATETIME(3))");
        jdbc.execute("CREATE TABLE shared_activity("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, pet_id BIGINT,"
                + "kind VARCHAR(16) NOT NULL, ref_id BIGINT, chapter_index INT, state VARCHAR(12) NOT NULL,"
                + "started_at DATETIME(3) NOT NULL, ended_at DATETIME(3),"
                + "last_heartbeat_at DATETIME(3) NOT NULL, progress_json LONGTEXT,"
                + "reflection_requested TINYINT DEFAULT 0,"
                + "running_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN state = 'RUNNING' THEN user_id END))");
        jdbc.execute("CREATE UNIQUE INDEX uk_shared_activity_running ON shared_activity(running_user_id)");
        jdbc.execute("CREATE TABLE activity_event("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, activity_id BIGINT NOT NULL, type VARCHAR(16) NOT NULL,"
                + "cue VARCHAR(36) NOT NULL, payload_json LONGTEXT NOT NULL, ai_run_id BIGINT NOT NULL,"
                + "created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3))");
        jdbc.execute("CREATE UNIQUE INDEX uk_activity_event_cue ON activity_event(activity_id, type, cue)");
        jdbc.execute("CREATE TABLE activity_reflection("
                + "activity_id BIGINT PRIMARY KEY, kind VARCHAR(16) NOT NULL, summary VARCHAR(100) NOT NULL,"
                + "memory_id BIGINT NOT NULL, life_event_id BIGINT NOT NULL,"
                + "created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3))");
        jdbc.execute("CREATE TABLE pet_ai_run("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, purpose VARCHAR(24),"
                + "trigger_key VARCHAR(64), model VARCHAR(64), status VARCHAR(16),"
                + "prompt_version VARCHAR(24), latency_ms INT, failure_code VARCHAR(32),"
                + "vision BOOLEAN DEFAULT FALSE, input_tokens INT, output_tokens INT, created_at DATETIME(3))");
        jdbc.execute("CREATE TABLE book("
                + "id BIGINT PRIMARY KEY, user_id BIGINT NOT NULL, format VARCHAR(3) NOT NULL,"
                + "deleted_at DATETIME(3))");
        jdbc.execute("CREATE TABLE book_chapter("
                + "book_id BIGINT NOT NULL, chapter_index INT NOT NULL, title VARCHAR(80) NOT NULL,"
                + "content LONGTEXT NOT NULL, char_count INT NOT NULL, deleted_at DATETIME(3),"
                + "PRIMARY KEY(book_id, chapter_index))");
        jdbc.execute("CREATE TABLE pet_diary("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, pet_id BIGINT,"
                + "title VARCHAR(120), content VARCHAR(2000), mood VARCHAR(16), diary_date DATE,"
                + "media_id BIGINT, post_id BIGINT, draft BOOLEAN NOT NULL DEFAULT FALSE,"
                + "created_at DATETIME(3), updated_at DATETIME(3))");
    }

    /** 建好活动所需的所有者与宠物。 */
    static void seedOwner(JdbcTemplate jdbc, long userId, long petId) {
        jdbc.update("INSERT INTO app_user(id) VALUES (?)", userId);
        jdbc.update("INSERT INTO pet(id,user_id,name,mood) VALUES (?,?,?,70)", petId, userId, "小鲸" + petId);
    }

    static long activityCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM shared_activity", Long.class);
    }
}
