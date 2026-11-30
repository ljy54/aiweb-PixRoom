-- V7：AI 首次房间互动台词缓存（每个用户 + 组件只生成一次）
-- 生成失败/离线时不写缓存，前端回退到标签模板。

CREATE TABLE pet_interaction_line (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    component_id BIGINT NOT NULL,
    line_text VARCHAR(120) NOT NULL,
    model_name VARCHAR(60) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_pet_line_user_component (user_id, component_id),
    KEY idx_pet_line_component (component_id),
    CONSTRAINT fk_pet_line_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_pet_line_component FOREIGN KEY (component_id) REFERENCES pixel_component (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
