ALTER TABLE app_user
    ADD COLUMN recovery_email VARCHAR(254) COLLATE utf8mb4_bin NULL,
    ADD COLUMN auth_version INT NOT NULL DEFAULT 0,
    ADD UNIQUE KEY uk_user_recovery_email (recovery_email);

CREATE TABLE account_recovery_token (
    user_id BIGINT NOT NULL,
    purpose VARCHAR(8) NOT NULL,
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    email VARCHAR(254) COLLATE utf8mb4_bin NOT NULL,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    PRIMARY KEY (user_id, purpose),
    UNIQUE KEY uk_account_recovery_hash (token_hash),
    CONSTRAINT fk_account_recovery_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
