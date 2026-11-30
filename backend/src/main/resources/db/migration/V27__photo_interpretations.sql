CREATE TABLE photo_interpretation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    photo_id BIGINT NOT NULL,
    ai_run_id BIGINT NOT NULL,
    comment VARCHAR(80) NOT NULL,
    saved_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_photo_interpretation_run (ai_run_id),
    KEY idx_photo_interpretation_history (photo_id, id),
    FOREIGN KEY (photo_id) REFERENCES user_media(id) ON DELETE CASCADE,
    FOREIGN KEY (ai_run_id) REFERENCES pet_ai_run(id) ON DELETE CASCADE
);
