-- V4：用户自定义 AI 接入 + 养宠日记
-- 用户 API Key 只保存 AES-GCM 密文与末四位掩码，绝不回传明文。

CREATE TABLE user_ai_setting (
    user_id BIGINT NOT NULL,
    provider VARCHAR(20) NOT NULL DEFAULT 'ZHIPU',
    base_url VARCHAR(255) NOT NULL,
    completions_path VARCHAR(120) NOT NULL DEFAULT '/v4/chat/completions',
    model VARCHAR(60) NOT NULL,
    api_key_cipher VARCHAR(512) NOT NULL,
    api_key_mask VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_user_ai_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_ai_provider CHECK (provider IN ('ZHIPU', 'DEEPSEEK', 'OPENAI', 'OLLAMA', 'CUSTOM'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_diary (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    pet_id BIGINT NOT NULL,
    title VARCHAR(60) NULL,
    content VARCHAR(1000) NOT NULL,
    mood VARCHAR(16) NULL,
    diary_date DATE NOT NULL,
    media_id BIGINT NULL,
    post_id BIGINT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_diary_user_date (user_id, diary_date, id),
    KEY idx_diary_pet (pet_id, diary_date),
    CONSTRAINT fk_diary_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_diary_pet FOREIGN KEY (pet_id) REFERENCES pet (id) ON DELETE CASCADE,
    CONSTRAINT fk_diary_media FOREIGN KEY (media_id) REFERENCES media_asset (id) ON DELETE SET NULL,
    CONSTRAINT fk_diary_post FOREIGN KEY (post_id) REFERENCES community_post (id) ON DELETE SET NULL,
    CONSTRAINT ck_diary_mood CHECK (mood IS NULL OR mood IN ('HAPPY', 'CALM', 'TIRED', 'EXCITED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
