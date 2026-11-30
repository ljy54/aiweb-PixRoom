CREATE TABLE world_souvenir (
    user_id BIGINT NOT NULL,
    template VARCHAR(32) NOT NULL,
    component_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, template),
    CONSTRAINT fk_souvenir_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE,
    CONSTRAINT fk_souvenir_component FOREIGN KEY (component_id) REFERENCES pixel_component(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
