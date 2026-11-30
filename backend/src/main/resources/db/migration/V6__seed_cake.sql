-- V6：demo 房间「草莓蛋糕」种子（由 scripts/generate_pixel_assets.py 生成，确定性可复现）
-- 依赖 V1-V5；pixel_component id=25 为 16x16 像素画：palette[0] 透明、9 色，pixels 共 256 个索引。
-- 放置：room 1 (user 2) 的地板空格 (x=10, y=10)，与 V3 现有 8 个 placement 不重叠。

INSERT INTO pixel_component (id, author_id, name, category, width, height, palette_json, pixels_json,
                             anchor_x, anchor_y, footprint_w, footprint_h, layer, tags_json,
                             visibility, status, remix_of, usage_count, created_at, updated_at)
VALUES
    (25, 1, '草莓蛋糕', 'FURNITURE', 16, 16,
     '["#00000000","#a8c686","#5f8a5c","#e0525c","#f4f1e8","#f6b0ab","#b97a4b","#8a5a3b","#8fd3c7"]',
     '[0,0,0,0,0,0,0,1,2,1,0,0,0,0,0,0,0,0,0,0,0,0,2,3,3,3,2,0,0,0,0,0,0,0,0,0,0,0,3,4,3,3,3,0,0,0,0,0,0,0,0,0,0,0,3,3,3,4,3,0,0,0,0,0,0,0,0,0,0,0,0,4,4,3,0,0,0,0,0,0,0,0,0,5,4,4,4,5,5,5,5,5,5,0,0,0,0,0,5,5,5,5,5,5,5,5,5,5,5,5,0,0,0,0,5,5,5,5,5,5,5,5,5,5,5,5,0,0,0,0,0,5,5,5,5,5,5,5,5,5,5,0,0,0,0,0,0,5,6,5,6,6,5,6,5,6,5,0,0,0,0,0,0,5,4,4,4,4,5,4,4,4,5,0,0,0,0,0,0,6,7,7,7,7,7,7,7,7,6,0,0,0,0,0,0,6,6,6,6,6,6,6,6,6,6,0,0,0,0,0,0,4,4,4,4,4,4,4,4,4,4,0,0,0,0,4,4,4,8,8,8,8,8,8,8,8,4,4,4,0,0,0,0,4,4,4,4,4,4,4,4,4,4,0,0,0]',
     0, 0, 1, 1, 3, '["官方","甜点","蛋糕","食物"]',     'PUBLIC', 'ACTIVE', NULL, 0, '2026-11-04 10:00:00.000', '2026-11-04 10:00:00.000');

INSERT INTO user_component (id, user_id, component_id, source, created_at)
VALUES
    (33, 2, 25, 'IMPORTED', '2026-11-04 10:01:00.000');

INSERT INTO room_placement (id, room_id, component_id, x, y, layer, rotation, z_index, created_at)
VALUES
    (18, 1, 25, 10, 10, 3, 0, 0, '2026-11-04 10:02:00.000');

