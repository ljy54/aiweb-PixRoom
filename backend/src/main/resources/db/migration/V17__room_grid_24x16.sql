-- V17__room_grid_24x16.sql
-- HOME 逻辑网格 20×14 → 24×16（GARDEN / BEACH 保持 20×14）。
-- 设计见 docs/superpowers/specs/2026-11-06-room-grid-migration.md §3。

ALTER TABLE room DROP CHECK ck_room_size;
ALTER TABLE room ADD CONSTRAINT ck_room_size
  CHECK ((width, height) IN ((20,14),(24,16)));

ALTER TABLE room_placement DROP CHECK ck_placement_xy;
ALTER TABLE room_placement ADD CONSTRAINT ck_placement_xy
  CHECK (x BETWEEN 0 AND 23 AND y BETWEEN 0 AND 15);

-- 全部现有房间升级；24 宽、16 高
UPDATE room SET width = 24, height = 16, version = version + 1;

-- 家具下移 2 行，保持相对地面位置；按旋转后的 footprint 高度夹紧
UPDATE room_placement p
JOIN pixel_component c ON c.id = p.component_id
SET p.y = LEAST(p.y + 2, 16 - (CASE WHEN p.rotation IN (90,270) THEN c.footprint_w ELSE c.footprint_h END));
