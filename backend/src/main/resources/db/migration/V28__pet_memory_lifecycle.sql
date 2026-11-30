ALTER TABLE pet_memory
    ADD COLUMN tier VARCHAR(12) NOT NULL DEFAULT 'RECENT',
    ADD COLUMN base_tier VARCHAR(12) NOT NULL DEFAULT 'RECENT',
    ADD COLUMN pinned_at DATETIME(3) NULL,
    ADD COLUMN expires_at DATETIME(3) NULL,
    ADD COLUMN archived_at DATETIME(3) NULL,
    ADD COLUMN fact_key VARCHAR(64) NULL,
    ADD COLUMN row_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN shared_activity BOOLEAN NOT NULL DEFAULT FALSE,
    ADD KEY idx_memory_page (user_id, created_at, id),
    ADD KEY idx_memory_tier (user_id, tier, visibility, created_at, id),
    ADD KEY idx_memory_expiry (archived_at, expires_at, id),
    ADD KEY idx_memory_fact (user_id, fact_key);

CREATE TABLE pet_memory_rollout (
    id INT NOT NULL PRIMARY KEY,
    started_at DATETIME(3) NOT NULL
);
INSERT INTO pet_memory_rollout VALUES (1, UTC_TIMESTAMP(3) + INTERVAL 8 HOUR);

-- The original memory ID remains as a tombstone after the derived row is removed.
CREATE TABLE pet_memory_origin (
    user_id BIGINT NOT NULL,
    origin_kind VARCHAR(12) NOT NULL,
    origin_id BIGINT NOT NULL,
    claim_key VARCHAR(64) NOT NULL,
    memory_id BIGINT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (user_id, origin_kind, origin_id, claim_key),
    KEY idx_memory_origin_memory (user_id, memory_id),
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
);

CREATE TABLE ai_message_source (
    message_id BIGINT NOT NULL,
    source_type VARCHAR(12) NOT NULL,
    source_id BIGINT NOT NULL,
    source_version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (message_id, source_type, source_id),
    FOREIGN KEY (message_id) REFERENCES ai_message(id) ON DELETE CASCADE
);

ALTER TABLE activity_reflection MODIFY COLUMN memory_id BIGINT NULL;
ALTER TABLE pet_life_evidence DROP CHECK ck_evidence_source,
    ADD CONSTRAINT ck_evidence_source CHECK (source_type IN ('EVENT', 'MEMORY', 'CHAT'));

INSERT INTO pet_memory_origin (user_id, origin_kind, origin_id, claim_key, memory_id, revoked)
SELECT user_id, 'EVENT', id, 'WORLD', memory_id, memory_state = 'DELETED'
FROM pet_life_event WHERE memory_state IN ('WRITTEN', 'DELETED');

INSERT INTO pet_memory_origin (user_id, origin_kind, origin_id, claim_key, memory_id, revoked)
SELECT e.user_id, 'EVENT', e.id, 'SHARED', m.id, m.id IS NULL
FROM activity_reflection a JOIN pet_life_event e ON e.id = a.life_event_id
LEFT JOIN pet_memory m ON m.id = a.memory_id AND m.user_id = e.user_id;

INSERT INTO pet_memory_origin (user_id, origin_kind, origin_id, claim_key, memory_id)
SELECT e.user_id, 'EVENT', e.id, 'ACTION', m.id
FROM pet_life_event e JOIN pet_memory m ON m.user_id = e.user_id AND m.dedupe_key = e.dedupe_key
WHERE e.origin = 'ACTION' AND e.event_type IN ('FEED', 'PET', 'PLAY');

INSERT INTO pet_memory_origin (user_id, origin_kind, origin_id, claim_key, memory_id)
SELECT milestone.user_id, 'EVENT', milestone.id, 'ACTION_FIRST', o.memory_id
FROM pet_memory_origin o JOIN pet_life_event daily ON daily.id = o.origin_id AND daily.user_id = o.user_id
JOIN pet_life_event milestone ON milestone.user_id = daily.user_id
    AND milestone.dedupe_key = CONCAT('FIRST:', daily.event_type)
    AND DATE(milestone.occurred_at) = DATE(daily.occurred_at)
WHERE o.origin_kind = 'EVENT' AND o.claim_key = 'ACTION';

UPDATE pet_memory m JOIN pet_memory_rollout r ON r.id = 1
SET m.tier = IF(m.source = 'USER' OR m.type IN ('GOAL', 'PREFERENCE'), 'LONG_TERM', 'RECENT'),
    m.base_tier = IF(m.source = 'USER' OR m.type IN ('GOAL', 'PREFERENCE'), 'LONG_TERM', 'RECENT'),
    m.expires_at = CASE
        WHEN m.source = 'USER' THEN NULL
        WHEN m.type IN ('GOAL', 'PREFERENCE') THEN m.created_at + INTERVAL 30 DAY
        WHEN m.type = 'EVENT' AND (m.valid_to IS NULL OR m.valid_to > r.started_at) THEN GREATEST(
            TIMESTAMPADD(DAY, IF(m.source_ref REGEXP '^(READ|LISTEN|STARGAZE):', 14, 5), m.created_at),
            r.started_at + INTERVAL 30 DAY)
        ELSE m.created_at + INTERVAL 5 DAY
    END,
    m.updated_at = m.updated_at;

UPDATE pet_memory m
JOIN pet_memory_origin o ON o.user_id = m.user_id AND o.memory_id = m.id
JOIN pet_memory_rollout r ON r.id = 1
SET m.shared_activity = TRUE,
    m.expires_at = CASE
        WHEN m.source = 'USER' THEN m.expires_at
        WHEN m.valid_to IS NULL OR m.valid_to > r.started_at THEN
            GREATEST(m.created_at + INTERVAL 14 DAY, r.started_at + INTERVAL 30 DAY)
        ELSE m.expires_at
    END,
    m.updated_at = m.updated_at
WHERE o.origin_kind = 'EVENT' AND o.claim_key = 'SHARED';
