-- 小鲸自主生活 L1：运行状态、念头、计划、步骤、模型运行与证据
-- 依赖 V10 private_world / V9 pet_life_event / pet_memory；不建立第二套位置或事实表。

CREATE TABLE pet_life_runtime (
    user_id BIGINT NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    context_revision BIGINT NOT NULL DEFAULT 1,
    next_wake_at DATETIME(3) NOT NULL,
    lease_owner VARCHAR(64) NULL,
    lease_until DATETIME(3) NULL,
    active_plan_id BIGINT NULL,
    last_plan_at DATETIME(3) NULL,
    last_seen_at DATETIME(3) NULL,
    background_window_hours INT NOT NULL DEFAULT 24,
    pending_request VARCHAR(160) NULL,
    pending_request_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    KEY idx_life_runtime_due (next_wake_at, enabled),
    CONSTRAINT fk_life_runtime_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_life_runtime_window CHECK (background_window_hours BETWEEN 0 AND 168)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_thought (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    text VARCHAR(200) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    plan_id BIGINT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    generation_source VARCHAR(16) NOT NULL DEFAULT 'MODEL',
    persona_version VARCHAR(24) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_thought_user_active (user_id, status, expires_at),
    CONSTRAINT fk_thought_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_thought_kind CHECK (kind IN ('INTENTION', 'REFLECTION')),
    CONSTRAINT ck_thought_status CHECK (status IN ('ACTIVE', 'EXPIRED', 'CANCELLED')),
    CONSTRAINT ck_thought_source CHECK (generation_source IN ('MODEL', 'USER'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_plan (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    thought_id BIGINT NOT NULL,
    goal VARCHAR(120) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    origin VARCHAR(16) NOT NULL DEFAULT 'MODEL',
    context_revision BIGINT NOT NULL,
    room_version INT NULL,
    expires_at DATETIME(3) NOT NULL,
    cancel_reason VARCHAR(160) NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    completed_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    KEY idx_plan_user_status (user_id, status, expires_at),
    CONSTRAINT fk_plan_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_plan_thought FOREIGN KEY (thought_id) REFERENCES pet_thought (id) ON DELETE CASCADE,
    CONSTRAINT ck_plan_status CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT ck_plan_origin CHECK (origin IN ('MODEL', 'USER'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_plan_step (
    id BIGINT NOT NULL AUTO_INCREMENT,
    plan_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    step_index INT NOT NULL,
    type VARCHAR(16) NOT NULL,
    payload_json LONGTEXT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    started_at DATETIME(3) NULL,
    completed_at DATETIME(3) NULL,
    result_event_id BIGINT NULL,
    failure_code VARCHAR(32) NULL,
    failure_detail VARCHAR(160) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_step_index (user_id, plan_id, step_index),
    KEY idx_step_plan_status (plan_id, status),
    CONSTRAINT fk_step_plan FOREIGN KEY (plan_id) REFERENCES pet_plan (id) ON DELETE CASCADE,
    CONSTRAINT fk_step_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_step_type CHECK (type IN ('TRAVEL', 'ACTIVITY', 'WAIT')),
    CONSTRAINT ck_step_status CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_ai_run (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    purpose VARCHAR(24) NOT NULL,
    trigger_key VARCHAR(64) NOT NULL,
    model VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    prompt_version VARCHAR(24) NOT NULL,
    latency_ms INT NOT NULL DEFAULT 0,
    failure_code VARCHAR(32) NULL,
    response_summary VARCHAR(200) NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_ai_run_user_time (user_id, created_at),
    KEY idx_ai_run_status (status, created_at),
    CONSTRAINT fk_ai_run_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_life_evidence (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    owner_type VARCHAR(16) NOT NULL,
    owner_id BIGINT NOT NULL,
    source_type VARCHAR(16) NOT NULL,
    source_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_evidence_owner (user_id, owner_type, owner_id),
    KEY idx_evidence_source (user_id, source_type, source_id),
    CONSTRAINT fk_evidence_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_evidence_owner CHECK (owner_type IN ('THOUGHT', 'PLAN')),
    CONSTRAINT ck_evidence_source CHECK (source_type IN ('EVENT', 'MEMORY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
