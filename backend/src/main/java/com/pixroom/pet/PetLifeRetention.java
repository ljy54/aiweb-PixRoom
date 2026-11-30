package com.pixroom.pet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 宠物历史数据保留策略：「小鲸的一天」事件和运行日志到期分批删除，避免表无限增长。
 * 里程碑事件、进行中的计划/念头、用户手写记忆都不动；记忆正文由 MemoryMaintenance 单独负责。
 */
@Component
public class PetLifeRetention {

    private static final Logger log = LoggerFactory.getLogger(PetLifeRetention.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int BATCH = 2000;
    private static final int MAX_BATCHES = 20;

    private final JdbcTemplate jdbc;
    private final int retentionDays;

    public PetLifeRetention(JdbcTemplate jdbc,
                            @Value("${pixroom.pet.retention-days:30}") int retentionDays) {
        this.jdbc = jdbc;
        this.retentionDays = Math.max(1, retentionDays);
    }

    @Scheduled(initialDelayString = "${pixroom.pet.cleanup-initial-ms:60000}",
               fixedDelayString = "${pixroom.pet.cleanup-ms:21600000}")
    public void cleanup() {
        Timestamp cutoff = Timestamp.valueOf(LocalDateTime.now(ZONE).minusDays(retentionDays));
        long removed = 0;
        // 先删终态计划（步骤由外键级联删除），再删不被进行中计划引用的旧念头。
        removed += drain("DELETE FROM pet_plan WHERE status IN ('SUCCEEDED','FAILED','CANCELLED','EXPIRED') "
                + "AND COALESCE(completed_at, created_at) < ? LIMIT " + BATCH, cutoff);
        removed += drain("DELETE FROM pet_thought WHERE status <> 'ACTIVE' AND created_at < ? "
                + "AND NOT EXISTS (SELECT 1 FROM pet_plan p WHERE p.thought_id = pet_thought.id "
                + "AND p.status IN ('PENDING','RUNNING')) LIMIT " + BATCH, cutoff);
        removed += drain("DELETE FROM pet_ai_run WHERE created_at < ? LIMIT " + BATCH, cutoff);
        removed += drain("DELETE FROM pet_model_usage WHERE created_at < ? LIMIT " + BATCH, cutoff);
        removed += drain("DELETE FROM pet_action_log WHERE created_at < ? LIMIT " + BATCH, cutoff);
        removed += drain("DELETE FROM pet_life_event WHERE event_type <> 'MILESTONE' AND occurred_at < ? LIMIT " + BATCH, cutoff);
        // 事件删除后清理失去引用的证据行和来源标记，回收空间。
        // 注意：MySQL 的多表 DELETE 不支持 LIMIT，这里用单表 + NOT EXISTS 才能分批。
        removed += drain("DELETE FROM pet_life_evidence WHERE source_type = 'EVENT' "
                + "AND NOT EXISTS (SELECT 1 FROM pet_life_event ev WHERE ev.id = pet_life_evidence.source_id) "
                + "LIMIT " + BATCH);
        removed += drain("DELETE FROM pet_memory_origin WHERE origin_kind = 'EVENT' "
                + "AND NOT EXISTS (SELECT 1 FROM pet_life_event ev WHERE ev.id = pet_memory_origin.origin_id) "
                + "AND NOT EXISTS (SELECT 1 FROM pet_memory m WHERE m.id = pet_memory_origin.memory_id) "
                + "LIMIT " + BATCH);
        if (removed > 0) {
            log.info("Pet history retention removed={} retentionDays={}", removed, retentionDays);
        }
    }

    private long drain(String sql, Object... args) {
        long total = 0;
        try {
            for (int i = 0; i < MAX_BATCHES; i++) {
                int changed = jdbc.update(sql, args);
                total += changed;
                if (changed < BATCH) break;
            }
        } catch (RuntimeException error) {
            log.warn("Pet history retention batch failed error={}", error.getClass().getSimpleName());
        }
        return total;
    }
}
