CREATE TABLE pet_daily_reflection (
 user_id BIGINT NOT NULL,
 reflection_day DATE NOT NULL,
 status VARCHAR(20) NOT NULL,
 summary VARCHAR(600),
 interest VARCHAR(160),
 share_text VARCHAR(200),
 evidence_json TEXT,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (user_id, reflection_day)
);
