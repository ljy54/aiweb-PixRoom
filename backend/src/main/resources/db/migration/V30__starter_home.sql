-- 24×16 重绘布局来自 scene/home/layers.json 的 seedLayout，保留演示用的草莓蛋糕。
CREATE TABLE starter_room_placement (
    id INT NOT NULL PRIMARY KEY,
    component_id BIGINT NOT NULL,
    x INT NOT NULL,
    y INT NOT NULL,
    layer TINYINT NOT NULL,
    z_index INT NOT NULL DEFAULT 0,
    CONSTRAINT fk_starter_placement_component FOREIGN KEY (component_id) REFERENCES pixel_component (id)
) ENGINE=InnoDB;

INSERT INTO starter_room_placement (id, component_id, x, y, layer, z_index) VALUES
    (1, 109, 2, 2, 2, 0),    -- 照片墙
    (2, 108, 17, 3, 2, 0),   -- 挂钟
    (3, 101, 1, 11, 3, 0),   -- 木床
    (4, 105, 3, 10, 3, 0),   -- 床侧落地灯
    (5, 103, 3, 13, 3, 0),   -- 床侧木椅
    (6, 106, 2, 14, 3, 0),   -- 角落绿植
    (7, 106, 13, 10, 3, 0),  -- 窗边绿植
    (8, 106, 9, 14, 3, 0),   -- 地板绿植
    (9, 107, 11, 13, 1, 0),  -- 圆地毯
    (10, 102, 14, 12, 3, 0), -- 木桌
    (11, 110, 15, 12, 3, 1), -- 水杯
    (12, 103, 15, 13, 3, 0), -- 书桌木椅
    (13, 105, 16, 12, 3, 0), -- 书桌落地灯
    (14, 104, 17, 10, 3, 0), -- 书架
    (15, 106, 18, 13, 3, 0), -- 门边绿植
    (16, 25, 8, 13, 3, 0);   -- 草莓蛋糕

-- 只替换 V3/V6/V17 的旧演示布局及墙饰挪位版本，保留其他已有布置。
SET @starter_demo_room = (
    SELECT r.id
    FROM room r JOIN app_user u ON u.id = r.user_id
    WHERE r.id = 1 AND u.id = 2 AND u.username = 'demo'
      AND r.width = 24 AND r.height = 16 AND r.version IN (4, 5)
      AND (
          SELECT GROUP_CONCAT(CONCAT_WS(':', component_id, x, y, layer, rotation, z_index)
                              ORDER BY component_id SEPARATOR ',')
          FROM room_placement WHERE room_id = r.id
            AND (palette_override_json IS NULL OR palette_override_json = JSON_OBJECT())
      ) IN (
          '1:1:12:3:0:20,2:5:13:3:0:22,3:7:13:3:0:21,8:17:12:3:0:23,9:3:5:2:0:10,11:9:5:2:0:11,13:13:6:2:0:12,15:4:12:1:0:0,25:10:12:3:0:0',
          '1:1:12:3:0:20,2:5:13:3:0:22,3:7:13:3:0:21,8:17:12:3:0:23,9:3:5:2:0:10,11:4:3:2:0:11,13:2:2:2:0:12,15:4:12:1:0:0,25:10:12:3:0:0'
      )
      AND (SELECT COUNT(*) FROM room_placement WHERE room_id = r.id) = 9
);

DELETE FROM room_placement WHERE room_id = @starter_demo_room;

INSERT INTO room_placement (room_id, component_id, x, y, layer, rotation, z_index)
SELECT @starter_demo_room, p.component_id, p.x, p.y, p.layer, 0, p.z_index
FROM starter_room_placement p JOIN pixel_component c ON c.id = p.component_id
WHERE @starter_demo_room IS NOT NULL AND c.status = 'ACTIVE' AND c.visibility = 'PUBLIC'
ORDER BY p.id;

INSERT INTO user_component (user_id, component_id, source)
SELECT DISTINCT r.user_id, p.component_id, 'IMPORTED'
FROM room r JOIN room_placement p ON p.room_id = r.id
WHERE r.id = @starter_demo_room
  AND NOT EXISTS (
      SELECT 1 FROM user_component i WHERE i.user_id = r.user_id AND i.component_id = p.component_id
  );

UPDATE room SET version = version + 1, updated_at = NOW(3) WHERE id = @starter_demo_room;

-- 删除 V5 原样例。ID、所属账号和初始内容均匹配才清理，保留用户写入或编辑的日记。
DELETE d FROM pet_diary d JOIN app_user u ON u.id = d.user_id
WHERE u.id = 2 AND u.username = 'demo' AND d.pet_id = 1 AND d.draft = FALSE
  AND d.updated_at = d.created_at
  AND (
      (d.id = 1 AND d.created_at = '2026-11-02 21:00:00.000' AND d.diary_date = '2026-11-02'
       AND d.title = '小鲸搬进来的第一天' AND d.mood = 'CALM' AND d.media_id IS NULL AND d.post_id IS NULL
       AND d.content = '今天给它铺了暖木地板，放了圆地毯和夜灯。小鲸绕着房间走了一圈，最后停在窗边看了很久。')
   OR (d.id = 2 AND d.created_at = '2026-11-03 22:20:00.000' AND d.diary_date = '2026-11-03'
       AND d.title = '窗边的晚安' AND d.mood = 'HAPPY' AND d.media_id = 3 AND d.post_id = 4
       AND d.content = '关灯前拍下了窗边的样子。小鲸说月光像一条慢慢游动的鱼。把这张瞬间也放进日记里。')
  );
