-- PixRoom 初始化结构（唯一建表源）
-- MySQL 8 / utf8mb4 / InnoDB / DATETIME(3)

CREATE TABLE app_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(40) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    nickname VARCHAR(40) NOT NULL,
    avatar_media_id BIGINT NULL,
    bio VARCHAR(160) NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username),
    KEY idx_user_status (status),
    CONSTRAINT ck_user_role CHECK (role IN ('USER', 'ADMIN')),
    CONSTRAINT ck_user_status CHECK (status IN ('ACTIVE', 'BANNED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    name VARCHAR(20) NOT NULL,
    species VARCHAR(20) NOT NULL DEFAULT 'WHALE',
    palette_json JSON NOT NULL,
    level INT NOT NULL DEFAULT 1,
    exp INT NOT NULL DEFAULT 0,
    mood INT NOT NULL DEFAULT 70,
    energy INT NOT NULL DEFAULT 80,
    hunger INT NOT NULL DEFAULT 20,
    last_tick_at DATETIME(3) NOT NULL,
    last_feed_at DATETIME(3) NULL,
    last_pet_at DATETIME(3) NULL,
    last_play_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_pet_user (user_id),
    CONSTRAINT fk_pet_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_memory (
    id BIGINT NOT NULL AUTO_INCREMENT,
    pet_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    type VARCHAR(16) NOT NULL,
    content VARCHAR(500) NOT NULL,
    source VARCHAR(16) NOT NULL DEFAULT 'USER',
    visibility VARCHAR(16) NOT NULL DEFAULT 'AI',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_memory_pet (pet_id, created_at),
    KEY idx_memory_user (user_id),
    CONSTRAINT fk_memory_pet FOREIGN KEY (pet_id) REFERENCES pet (id) ON DELETE CASCADE,
    CONSTRAINT fk_memory_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_memory_type CHECK (type IN ('GOAL', 'PREFERENCE', 'EVENT', 'FACT')),
    CONSTRAINT ck_memory_source CHECK (source IN ('USER', 'AI')),
    CONSTRAINT ck_memory_visibility CHECK (visibility IN ('AI', 'PRIVATE'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_action_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    pet_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    action VARCHAR(16) NOT NULL,
    delta_exp INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_action_pet (pet_id, created_at),
    KEY idx_action_user (user_id, created_at),
    CONSTRAINT fk_action_pet FOREIGN KEY (pet_id) REFERENCES pet (id) ON DELETE CASCADE,
    CONSTRAINT fk_action_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_action_type CHECK (action IN ('FEED', 'PET', 'PLAY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE room (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    name VARCHAR(40) NOT NULL,
    width INT NOT NULL DEFAULT 20,
    height INT NOT NULL DEFAULT 14,
    wall_style VARCHAR(32) NOT NULL DEFAULT 'night',
    floor_style VARCHAR(32) NOT NULL DEFAULT 'wood',
    version INT NOT NULL DEFAULT 1,
    visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE',
    source_room_id BIGINT NULL,
    source_user_id BIGINT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_room_user (user_id),
    KEY idx_room_public (visibility, updated_at),
    CONSTRAINT fk_room_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_room_visibility CHECK (visibility IN ('PRIVATE', 'PUBLIC')),
    CONSTRAINT ck_room_size CHECK (width = 20 AND height = 14)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pixel_component (
    id BIGINT NOT NULL AUTO_INCREMENT,
    author_id BIGINT NOT NULL,
    name VARCHAR(20) NOT NULL,
    category VARCHAR(16) NOT NULL,
    width INT NOT NULL,
    height INT NOT NULL,
    palette_json JSON NOT NULL,
    pixels_json JSON NOT NULL,
    anchor_x INT NOT NULL DEFAULT 0,
    anchor_y INT NOT NULL DEFAULT 0,
    footprint_w INT NOT NULL DEFAULT 1,
    footprint_h INT NOT NULL DEFAULT 1,
    layer TINYINT NOT NULL DEFAULT 3,
    tags_json JSON NULL,
    visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE',
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    remix_of BIGINT NULL,
    usage_count INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_component_public (status, visibility, category, created_at),
    KEY idx_component_author (author_id, status),
    KEY idx_component_remix (remix_of),
    CONSTRAINT fk_component_author FOREIGN KEY (author_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_component_category CHECK (category IN ('FURNITURE', 'WALL', 'FLOOR', 'TOY')),
    CONSTRAINT ck_component_status CHECK (status IN ('DRAFT', 'ACTIVE', 'HIDDEN')),
    CONSTRAINT ck_component_visibility CHECK (visibility IN ('PRIVATE', 'PUBLIC')),
    CONSTRAINT ck_component_layer CHECK (layer BETWEEN 0 AND 3),
    CONSTRAINT ck_component_size CHECK (width BETWEEN 8 AND 32 AND height BETWEEN 8 AND 32),
    CONSTRAINT ck_component_footprint CHECK (footprint_w BETWEEN 1 AND 4 AND footprint_h BETWEEN 1 AND 4)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE room_placement (
    id BIGINT NOT NULL AUTO_INCREMENT,
    room_id BIGINT NOT NULL,
    component_id BIGINT NOT NULL,
    x INT NOT NULL,
    y INT NOT NULL,
    layer TINYINT NOT NULL DEFAULT 3,
    rotation SMALLINT NOT NULL DEFAULT 0,
    z_index INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_placement_room (room_id, layer, z_index),
    KEY idx_placement_component (component_id),
    CONSTRAINT fk_placement_room FOREIGN KEY (room_id) REFERENCES room (id) ON DELETE CASCADE,
    CONSTRAINT fk_placement_component FOREIGN KEY (component_id) REFERENCES pixel_component (id) ON DELETE RESTRICT,
    CONSTRAINT ck_placement_layer CHECK (layer BETWEEN 0 AND 3),
    CONSTRAINT ck_placement_rotation CHECK (rotation IN (0, 90, 180, 270)),
    CONSTRAINT ck_placement_xy CHECK (x BETWEEN 0 AND 19 AND y BETWEEN 0 AND 13)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE user_component (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    component_id BIGINT NOT NULL,
    source VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_component (user_id, component_id),
    KEY idx_uc_component (component_id),
    CONSTRAINT fk_uc_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_uc_component FOREIGN KEY (component_id) REFERENCES pixel_component (id) ON DELETE CASCADE,
    CONSTRAINT ck_uc_source CHECK (source IN ('CREATED', 'IMPORTED', 'REMIX'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE media_asset (
    id BIGINT NOT NULL AUTO_INCREMENT,
    owner_id BIGINT NOT NULL,
    kind VARCHAR(20) NOT NULL,
    storage_path VARCHAR(255) NOT NULL,
    mime VARCHAR(40) NOT NULL,
    width INT NOT NULL,
    height INT NOT NULL,
    bytes INT NOT NULL,
    sha256 CHAR(64) NOT NULL,
    visibility VARCHAR(16) NOT NULL DEFAULT 'PUBLIC',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_media_owner (owner_id, created_at),
    KEY idx_media_sha (sha256),
    CONSTRAINT fk_media_owner FOREIGN KEY (owner_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_media_kind CHECK (kind IN ('AVATAR', 'POST', 'ROOM_SNAPSHOT')),
    CONSTRAINT ck_media_visibility CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    CONSTRAINT ck_media_status CHECK (status IN ('ACTIVE', 'DELETED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE community_post (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    type VARCHAR(16) NOT NULL,
    title VARCHAR(60) NOT NULL,
    caption VARCHAR(500) NULL,
    room_id BIGINT NULL,
    component_id BIGINT NULL,
    media_id BIGINT NULL,
    pet_id BIGINT NULL,
    source_post_id BIGINT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    like_count INT NOT NULL DEFAULT 0,
    comment_count INT NOT NULL DEFAULT 0,
    collect_count INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_post_feed (status, created_at, id),
    KEY idx_post_user (user_id, created_at),
    KEY idx_post_component (component_id),
    KEY idx_post_room (room_id),
    CONSTRAINT fk_post_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_post_room FOREIGN KEY (room_id) REFERENCES room (id) ON DELETE SET NULL,
    CONSTRAINT fk_post_component FOREIGN KEY (component_id) REFERENCES pixel_component (id) ON DELETE SET NULL,
    CONSTRAINT fk_post_media FOREIGN KEY (media_id) REFERENCES media_asset (id) ON DELETE SET NULL,
    CONSTRAINT fk_post_pet FOREIGN KEY (pet_id) REFERENCES pet (id) ON DELETE SET NULL,
    CONSTRAINT ck_post_type CHECK (type IN ('ROOM', 'COMPONENT', 'MOMENT')),
    CONSTRAINT ck_post_status CHECK (status IN ('ACTIVE', 'HIDDEN', 'REMOVED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE post_like (
    post_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (post_id, user_id),
    KEY idx_like_user (user_id, created_at),
    CONSTRAINT fk_like_post FOREIGN KEY (post_id) REFERENCES community_post (id) ON DELETE CASCADE,
    CONSTRAINT fk_like_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE post_comment (
    id BIGINT NOT NULL AUTO_INCREMENT,
    post_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    content VARCHAR(500) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_comment_post (post_id, status, created_at),
    KEY idx_comment_user (user_id, created_at),
    CONSTRAINT fk_comment_post FOREIGN KEY (post_id) REFERENCES community_post (id) ON DELETE CASCADE,
    CONSTRAINT fk_comment_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_comment_status CHECK (status IN ('ACTIVE', 'HIDDEN'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE post_collect (
    post_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (post_id, user_id),
    KEY idx_collect_user (user_id, created_at),
    CONSTRAINT fk_collect_post FOREIGN KEY (post_id) REFERENCES community_post (id) ON DELETE CASCADE,
    CONSTRAINT fk_collect_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE content_report (
    id BIGINT NOT NULL AUTO_INCREMENT,
    reporter_id BIGINT NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_id BIGINT NOT NULL,
    reason VARCHAR(32) NOT NULL,
    detail VARCHAR(500) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    handled_by BIGINT NULL,
    handled_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_report_status (status, created_at),
    KEY idx_report_target (target_type, target_id),
    KEY idx_report_reporter (reporter_id, created_at),
    CONSTRAINT fk_report_reporter FOREIGN KEY (reporter_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_report_target CHECK (target_type IN ('POST', 'COMPONENT', 'USER')),
    CONSTRAINT ck_report_status CHECK (status IN ('OPEN', 'RESOLVED', 'REJECTED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ai_conversation (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    pet_id BIGINT NULL,
    scene VARCHAR(16) NOT NULL DEFAULT 'PET_CHAT',
    title VARCHAR(80) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_ai_conv_user (user_id, updated_at),
    CONSTRAINT fk_conv_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_conv_pet FOREIGN KEY (pet_id) REFERENCES pet (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ai_message (
    id BIGINT NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT NOT NULL,
    role VARCHAR(10) NOT NULL,
    content TEXT NOT NULL,
    model VARCHAR(60) NULL,
    prompt_tokens INT NULL,
    completion_tokens INT NULL,
    latency_ms INT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'OK',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_ai_msg_conv (conversation_id, id),
    CONSTRAINT fk_msg_conv FOREIGN KEY (conversation_id) REFERENCES ai_conversation (id) ON DELETE CASCADE,
    CONSTRAINT ck_msg_role CHECK (role IN ('user', 'assistant')),
    CONSTRAINT ck_msg_status CHECK (status IN ('OK', 'FAILED', 'ABORTED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 循环/自引用外键在表创建后补充
ALTER TABLE app_user
    ADD CONSTRAINT fk_user_avatar FOREIGN KEY (avatar_media_id) REFERENCES media_asset (id) ON DELETE SET NULL;
ALTER TABLE room
    ADD CONSTRAINT fk_room_source FOREIGN KEY (source_room_id) REFERENCES room (id) ON DELETE SET NULL;
ALTER TABLE pixel_component
    ADD CONSTRAINT fk_component_remix FOREIGN KEY (remix_of) REFERENCES pixel_component (id) ON DELETE SET NULL;
ALTER TABLE community_post
    ADD CONSTRAINT fk_post_source FOREIGN KEY (source_post_id) REFERENCES community_post (id) ON DELETE SET NULL;
