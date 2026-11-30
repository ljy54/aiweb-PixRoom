-- V5：演示用养宠日记与一条 demo 用户瞬间（仅开发/演示环境种子）
-- 若已有同 id 数据，重置数据库后重放即可（V1→V5）。

INSERT INTO community_post (id, user_id, type, title, caption, room_id, component_id, media_id,
                            pet_id, source_post_id, status, like_count, comment_count,
                            collect_count, created_at, updated_at)
VALUES
    (4, 2, 'MOMENT', '小鲸的晚安瞬间', '关灯前给小鲸拍的一张照片。房间里只留着一盏夜灯，窗外的月亮很亮。',
     NULL, NULL, 3, NULL, NULL, 'ACTIVE', 0, 0, 0, '2026-11-03 22:10:00.000', '2026-11-03 22:10:00.000');

INSERT INTO pet_diary (id, user_id, pet_id, title, content, mood, diary_date, media_id, post_id,
                       created_at, updated_at)
VALUES
    (1, 2, 1, '小鲸搬进来的第一天',
     '今天给它铺了暖木地板，放了圆地毯和夜灯。小鲸绕着房间走了一圈，最后停在窗边看了很久。',
     'CALM', '2026-11-02', NULL, NULL, '2026-11-02 21:00:00.000', '2026-11-02 21:00:00.000'),
    (2, 2, 1, '窗边的晚安',
     '关灯前拍下了窗边的样子。小鲸说月光像一条慢慢游动的鱼。把这张瞬间也放进日记里。',
     'HAPPY', '2026-11-03', 3, 4, '2026-11-03 22:20:00.000', '2026-11-03 22:20:00.000');
