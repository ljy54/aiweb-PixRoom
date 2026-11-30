-- PixRoom 种子数据 V3：演示账号、宠物、房间与官方示例帖
-- 由 scripts/generate_pixel_assets.py 生成，请勿手工修改。
-- 依赖 V1__init.sql、V2__seed_catalog.sql；媒体文件位于 static/seed/。
-- 组件库存：demo 8 件（IMPORTED）+ 官方 24 件（CREATED）。
-- 不伪造点赞/评论：post_like、post_comment、post_collect 保持为空。

-- 演示账号 + 管理员账号（仅开发/演示环境）
INSERT INTO app_user (id, username, password_hash, nickname, role, status, created_at, updated_at)
VALUES (2, 'demo', '$2b$10$gZByPOoxo3ksgGfnkoI4sOtKLzYU9yKoOTY95LIOX7/Je0OeFpDfq', '像素小鲸',
        'USER', 'ACTIVE', '2026-11-01 10:00:00.000', '2026-11-01 10:00:00.000'),
       (3, 'admin', '$2b$10$9unK104.yFdRxPZfJYun4eyC4ABJUoJ4X1LNZH7k/dibgf1Fnac1q', '像素管理员',
        'ADMIN', 'ACTIVE', '2026-10-15 08:00:00.000', '2026-10-15 08:00:00.000');

-- 演示宠物（原创像素鲸）
INSERT INTO pet (id, user_id, name, species, palette_json, level, exp, mood, energy, hunger,
                 last_tick_at, last_feed_at, last_pet_at, last_play_at, created_at, updated_at)
VALUES (1, 2, '小鲸', 'WHALE', '{"body":"#8fd3c7","belly":"#f4f1e8","accent":"#7aa7ff","eye":"#171a21"}',
        3, 120, 82, 74, 18, '2026-11-03 21:00:00.000', NULL, NULL, NULL,
        '2026-11-01 10:05:00.000', '2026-11-03 21:00:00.000');

-- 房间：demo 一间（PUBLIC）+ 官方一间（PUBLIC）
INSERT INTO room (id, user_id, name, width, height, wall_style, floor_style, version,
                  visibility, source_room_id, source_user_id, created_at, updated_at)
VALUES (1, 2, '小鲸的窝', 20, 14, 'night', 'wood', 3, 'PUBLIC', NULL, NULL,
        '2026-11-01 10:10:00.000', '2026-11-03 20:00:00.000'),
       (2, 1, '窗边的小屋', 20, 14, 'night', 'wood', 5, 'PUBLIC', NULL, NULL,
        '2026-10-20 20:30:00.000', '2026-10-25 21:00:00.000');

-- 房间放置物（坐标/图层/旋转均通过应用层与数据库校验）
INSERT INTO room_placement (id, room_id, component_id, x, y, layer, rotation, z_index, created_at)
VALUES
    (1, 1, 15, 4, 10, 1, 0, 0, '2026-11-01 10:15:00.000'),
    (2, 1, 9, 3, 3, 2, 0, 10, '2026-11-01 10:16:00.000'),
    (3, 1, 11, 9, 3, 2, 0, 11, '2026-11-01 10:17:00.000'),
    (4, 1, 13, 13, 4, 2, 0, 12, '2026-11-01 10:18:00.000'),
    (5, 1, 1, 1, 10, 3, 0, 20, '2026-11-01 10:19:00.000'),
    (6, 1, 3, 7, 11, 3, 0, 21, '2026-11-01 10:20:00.000'),
    (7, 1, 2, 5, 11, 3, 0, 22, '2026-11-01 10:21:00.000'),
    (8, 1, 8, 17, 10, 3, 0, 23, '2026-11-01 10:22:00.000'),
    (9, 2, 17, 12, 9, 1, 0, 0, '2026-10-21 19:00:00.000'),
    (10, 2, 9, 14, 2, 2, 0, 10, '2026-10-21 19:01:00.000'),
    (11, 2, 10, 2, 3, 2, 0, 11, '2026-10-21 19:02:00.000'),
    (12, 2, 11, 6, 3, 2, 0, 12, '2026-10-21 19:03:00.000'),
    (13, 2, 13, 9, 4, 2, 0, 13, '2026-10-21 19:04:00.000'),
    (14, 2, 5, 1, 9, 3, 0, 20, '2026-10-21 19:05:00.000'),
    (15, 2, 8, 17, 9, 3, 0, 21, '2026-10-21 19:06:00.000'),
    (16, 2, 4, 10, 9, 3, 0, 22, '2026-10-21 19:07:00.000'),
    (17, 2, 6, 6, 10, 3, 0, 23, '2026-10-21 19:08:00.000');

-- 用户组件库存：demo 房间实际用到的官方组件（IMPORTED）+ 官方账号全部组件（CREATED）
INSERT INTO user_component (id, user_id, component_id, source, created_at)
VALUES
    (1, 2, 15, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (2, 2, 9, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (3, 2, 11, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (4, 2, 13, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (5, 2, 1, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (6, 2, 3, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (7, 2, 2, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (8, 2, 8, 'IMPORTED', '2026-11-01 10:12:00.000'),
    (9, 1, 1, 'CREATED', '2026-10-20 20:00:00.000'),
    (10, 1, 2, 'CREATED', '2026-10-20 20:01:00.000'),
    (11, 1, 3, 'CREATED', '2026-10-20 20:02:00.000'),
    (12, 1, 4, 'CREATED', '2026-10-20 20:03:00.000'),
    (13, 1, 5, 'CREATED', '2026-10-20 20:04:00.000'),
    (14, 1, 6, 'CREATED', '2026-10-20 20:05:00.000'),
    (15, 1, 7, 'CREATED', '2026-10-20 20:06:00.000'),
    (16, 1, 8, 'CREATED', '2026-10-20 20:07:00.000'),
    (17, 1, 9, 'CREATED', '2026-10-20 20:08:00.000'),
    (18, 1, 10, 'CREATED', '2026-10-20 20:09:00.000'),
    (19, 1, 11, 'CREATED', '2026-10-20 20:10:00.000'),
    (20, 1, 12, 'CREATED', '2026-10-20 20:11:00.000'),
    (21, 1, 13, 'CREATED', '2026-10-20 20:12:00.000'),
    (22, 1, 14, 'CREATED', '2026-10-20 20:13:00.000'),
    (23, 1, 15, 'CREATED', '2026-10-20 20:14:00.000'),
    (24, 1, 16, 'CREATED', '2026-10-20 20:15:00.000'),
    (25, 1, 17, 'CREATED', '2026-10-20 20:16:00.000'),
    (26, 1, 18, 'CREATED', '2026-10-20 20:17:00.000'),
    (27, 1, 19, 'CREATED', '2026-10-20 20:18:00.000'),
    (28, 1, 20, 'CREATED', '2026-10-20 20:19:00.000'),
    (29, 1, 21, 'CREATED', '2026-10-20 20:20:00.000'),
    (30, 1, 22, 'CREATED', '2026-10-20 20:21:00.000'),
    (31, 1, 23, 'CREATED', '2026-10-20 20:22:00.000'),
    (32, 1, 24, 'CREATED', '2026-10-20 20:23:00.000');

-- 官方示例帖封面媒体（文件与 static/seed/ 下 PNG 一一对应）
INSERT INTO media_asset (id, owner_id, kind, storage_path, mime, width, height, bytes,
                         sha256, visibility, status, created_at)
VALUES
    (1, 1, 'ROOM_SNAPSHOT', 'seed/room-cover.png', 'image/png', 800, 600, 62326, 'a1a88a95ab277a3115716aa95af9da583ad0721584d2354f3f8f0952cef3d3e5', 'PUBLIC', 'ACTIVE', '2026-10-22 20:00:00.000'),
    (2, 1, 'POST', 'seed/component-cover.png', 'image/png', 800, 600, 52856, '1d36caebb763951115eb86d9f17cd2944d77cdc9042765d3c1e8a456e514e39d', 'PUBLIC', 'ACTIVE', '2026-10-22 20:05:00.000'),
    (3, 1, 'POST', 'seed/moment-cover.png', 'image/png', 800, 600, 55325, '07bf16b13d64b3ae34dc6b5cdeebe327d004402e6f5641f50d78aa6a3dd21b50', 'PUBLIC', 'ACTIVE', '2026-10-23 21:20:00.000');

-- 3 条官方示例帖：房间 / 组件 / 瞬间；计数保持 0，不伪造互动
INSERT INTO community_post (id, user_id, type, title, caption, room_id, component_id,
                            media_id, pet_id, source_post_id, status, like_count,
                            comment_count, collect_count, created_at, updated_at)
VALUES
    (1, 1, 'ROOM', '窗边的小屋', '把官方房间「窗边的小屋」分享给大家：一盏夜灯、一排书架，窗外还有一轮月亮。全部组件都是原创像素画，欢迎来复刻。',
     2, NULL, 1, NULL, NULL, 'ACTIVE', 0, 0, 0, '2026-10-22 20:10:00.000', '2026-10-22 20:10:00.000'),
    (2, 1, 'COMPONENT', '暖光夜灯｜官方组件', '第一件官方像素组件：一盏会在夜里发光的夜灯。把它放进房间，整面墙都会暖起来。',
     NULL, 4, 2, NULL, NULL, 'ACTIVE', 0, 0, 0, '2026-10-22 20:20:00.000', '2026-10-22 20:20:00.000'),
    (3, 1, 'MOMENT', '今晚的月光', '夜里给小鲸关灯之前拍下的一张照片。窗外的月亮很亮，房间里只留一盏夜灯。',
     NULL, NULL, 3, NULL, NULL, 'ACTIVE', 0, 0, 0, '2026-10-23 21:30:00.000', '2026-10-23 21:30:00.000');

