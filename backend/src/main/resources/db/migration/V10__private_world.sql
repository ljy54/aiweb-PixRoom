CREATE TABLE private_world (
    user_id BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    state_json LONGTEXT NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_world_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE pet_life_event
    ADD COLUMN memory_state VARCHAR(16) NOT NULL DEFAULT 'SKIPPED',
    ADD COLUMN memory_id BIGINT NULL;

ALTER TABLE pet_memory DROP CHECK ck_memory_source;
ALTER TABLE pet_memory ADD CONSTRAINT ck_memory_source CHECK (source IN ('USER','AI','WORLD','SYSTEM'));
