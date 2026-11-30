-- V8：记忆分层与关系状态（借鉴 Mem0 的写入判断、Letta 的记忆块、Zep 的时间有效性）
-- pet_memory 补充重要度/使用统计/去重键/有效期；pet_relationship 记录亲密度、信任、想念等。

ALTER TABLE pet_memory
    ADD COLUMN importance TINYINT NOT NULL DEFAULT 3 COMMENT '1-5，手动记忆默认 3',
    ADD COLUMN last_used_at DATETIME(3) NULL COMMENT '最近一次被检索进提示词',
    ADD COLUMN use_count INT NOT NULL DEFAULT 0 COMMENT '被检索次数',
    ADD COLUMN dedupe_key CHAR(64) NULL COMMENT 'type + 归一化内容的 SHA-256',
    ADD COLUMN source_ref VARCHAR(64) NULL COMMENT '来源，如 CHAT/DIARY:12/ACTION:FEED',
    ADD COLUMN valid_to DATETIME(3) NULL COMMENT '非空表示已失效（Zep 风格）',
    ADD COLUMN updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    ADD UNIQUE KEY uk_memory_dedupe (user_id, dedupe_key),
    ADD KEY idx_memory_rank (user_id, valid_to, importance, last_used_at);

CREATE TABLE pet_relationship (
    user_id BIGINT NOT NULL,
    affinity INT NOT NULL DEFAULT 10,
    trust INT NOT NULL DEFAULT 5,
    missing INT NOT NULL DEFAULT 0,
    boredom INT NOT NULL DEFAULT 0,
    curiosity INT NOT NULL DEFAULT 60,
    chat_count INT NOT NULL DEFAULT 0,
    last_seen_at DATETIME(3) NULL,
    last_chat_at DATETIME(3) NULL,
    last_greeted_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_relationship_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
