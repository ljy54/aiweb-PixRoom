CREATE TABLE pet_model_usage (
 id VARCHAR(36) PRIMARY KEY,
 user_id BIGINT NOT NULL,
 purpose VARCHAR(24) NOT NULL,
 input_tokens INT NULL,
 output_tokens INT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 INDEX idx_model_usage_user_time(user_id, created_at)
);
