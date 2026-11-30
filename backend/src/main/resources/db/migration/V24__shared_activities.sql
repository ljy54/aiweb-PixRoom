CREATE TABLE user_media (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    kind VARCHAR(12) NOT NULL,
    title VARCHAR(80) NOT NULL,
    mime VARCHAR(32) NOT NULL,
    storage_path VARCHAR(80) NOT NULL,
    bytes BIGINT NOT NULL,
    duration_ms INT NOT NULL,
    visibility VARCHAR(12) NOT NULL DEFAULT 'PRIVATE',
    deleted_at DATETIME(3),
    KEY idx_user_media_owner (user_id, kind, deleted_at),
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
);

CREATE TABLE shared_activity (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    pet_id BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,
    ref_id BIGINT NOT NULL,
    state VARCHAR(12) NOT NULL,
    started_at DATETIME(3) NOT NULL,
    ended_at DATETIME(3),
    last_heartbeat_at DATETIME(3) NOT NULL,
    progress_json JSON NOT NULL,
    reflection_requested BOOLEAN NOT NULL DEFAULT FALSE,
    running_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN state = 'RUNNING' THEN user_id END) VIRTUAL,
    UNIQUE KEY uk_shared_activity_running (running_user_id),
    KEY idx_shared_activity_resume (user_id, state, id),
    KEY idx_shared_activity_expiry (state, last_heartbeat_at),
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE,
    FOREIGN KEY (pet_id) REFERENCES pet(id) ON DELETE CASCADE,
    FOREIGN KEY (ref_id) REFERENCES user_media(id) ON DELETE CASCADE
);

CREATE TABLE activity_event (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    activity_id BIGINT NOT NULL,
    type VARCHAR(16) NOT NULL,
    cue VARCHAR(12) NOT NULL,
    payload_json JSON NOT NULL,
    ai_run_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_activity_event_cue (activity_id, type, cue),
    FOREIGN KEY (activity_id) REFERENCES shared_activity(id) ON DELETE CASCADE,
    FOREIGN KEY (ai_run_id) REFERENCES pet_ai_run(id) ON DELETE CASCADE
);

CREATE TABLE activity_reflection (
    activity_id BIGINT NOT NULL PRIMARY KEY,
    kind VARCHAR(16) NOT NULL,
    summary VARCHAR(100) NOT NULL,
    memory_id BIGINT NOT NULL,
    life_event_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (activity_id) REFERENCES shared_activity(id) ON DELETE CASCADE
);

ALTER TABLE pet_ai_run ADD COLUMN vision BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN input_tokens INT, ADD COLUMN output_tokens INT,
    ADD KEY idx_ai_run_trigger (user_id, trigger_key);
ALTER TABLE pet_diary ADD COLUMN draft BOOLEAN NOT NULL DEFAULT FALSE;
