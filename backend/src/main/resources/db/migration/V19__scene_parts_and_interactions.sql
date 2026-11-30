-- Schema is applied once by Flyway; seed inserts below are independently idempotent.
ALTER TABLE pixel_component ADD COLUMN kind VARCHAR(8) NOT NULL DEFAULT 'SOLID',
 ADD COLUMN is_template TINYINT NOT NULL DEFAULT 0, ADD COLUMN color_slots_json JSON NULL;
ALTER TABLE room_placement ADD COLUMN palette_override_json JSON NULL;
CREATE TABLE pixel_component_part (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 component_id BIGINT NOT NULL,
 part_key VARCHAR(40) NOT NULL,
 role VARCHAR(8) NOT NULL DEFAULT 'STATIC',
 offset_x INT NOT NULL DEFAULT 0, offset_y INT NOT NULL DEFAULT 0,
 width INT NOT NULL, height INT NOT NULL,
 palette_json JSON NOT NULL, pixels_json JSON NOT NULL,
 z INT NOT NULL DEFAULT 0,
 anim_type VARCHAR(12) NOT NULL DEFAULT 'NONE', anim_json JSON NULL, color_slot VARCHAR(40) NULL,
 CONSTRAINT fk_part_component FOREIGN KEY (component_id) REFERENCES pixel_component(id) ON DELETE CASCADE,
 CONSTRAINT uk_component_part UNIQUE (component_id, part_key),
 CONSTRAINT ck_part_size CHECK (width BETWEEN 1 AND 32 AND height BETWEEN 1 AND 32),
 CONSTRAINT ck_part_role CHECK (role IN ('STATIC','MOVABLE','SLOT')),
 CONSTRAINT ck_part_anim CHECK (anim_type IN ('NONE','OSCILLATE','ROTATE','FRAME','SWAY','PARTICLE')),
 INDEX idx_part_z (component_id,z)
);
CREATE TABLE interaction_point (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 component_id BIGINT NULL, template_code VARCHAR(64) NULL, scene_code VARCHAR(16) NULL,
 type VARCHAR(32) NOT NULL, part_key VARCHAR(40) NULL,
 approach_dx DOUBLE NOT NULL DEFAULT 0, approach_dy DOUBLE NOT NULL DEFAULT 0,
 anchor_dx DOUBLE NOT NULL DEFAULT 0, anchor_dy DOUBLE NOT NULL DEFAULT 0,
 facing VARCHAR(8) NOT NULL DEFAULT 'left', actor_clip VARCHAR(40) NULL, prop_clip VARCHAR(40) NULL,
 duration_ms BIGINT NULL, priority INT NOT NULL DEFAULT 0, enabled TINYINT NOT NULL DEFAULT 1,
 CONSTRAINT fk_interaction_component FOREIGN KEY (component_id) REFERENCES pixel_component(id) ON DELETE SET NULL,
 CONSTRAINT ck_interaction_duration CHECK (duration_ms IS NULL OR duration_ms BETWEEN 100 AND 300000),
 INDEX idx_interaction_type (type), INDEX idx_interaction_component (component_id)
);

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%秋千%' OR tags_json LIKE '%秋千%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'seat','MOVABLE',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'OSCILLATE', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%秋千%' OR tags_json LIKE '%秋千%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'SIT_SWING','seat','sit_swing','oscillate',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%秋千%' OR c.tags_json LIKE '%秋千%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='SIT_SWING' AND i.part_key='seat');

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%吊灯%' OR tags_json LIKE '%吊灯%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'light','MOVABLE',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'OSCILLATE', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%吊灯%' OR tags_json LIKE '%吊灯%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'LOOK_UP','light','look_up','oscillate',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%吊灯%' OR c.tags_json LIKE '%吊灯%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='LOOK_UP' AND i.part_key='light');

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%窗帘%' OR tags_json LIKE '%窗帘%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'cloth','MOVABLE',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'SWAY', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%窗帘%' OR tags_json LIKE '%窗帘%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'LOOK_UP','cloth','look_up','sway',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%窗帘%' OR c.tags_json LIKE '%窗帘%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='LOOK_UP' AND i.part_key='cloth');

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%壁炉%' OR tags_json LIKE '%壁炉%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'flame','MOVABLE',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'FRAME', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%壁炉%' OR tags_json LIKE '%壁炉%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'WATCH','flame','watch','frame',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%壁炉%' OR c.tags_json LIKE '%壁炉%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='WATCH' AND i.part_key='flame');

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%唱片机%' OR tags_json LIKE '%唱片机%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'record','MOVABLE',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'ROTATE', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%唱片机%' OR tags_json LIKE '%唱片机%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'WATCH','record','watch','rotate',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%唱片机%' OR c.tags_json LIKE '%唱片机%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='WATCH' AND i.part_key='record');

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%水龙头%' OR tags_json LIKE '%水龙头%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'water','MOVABLE',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'PARTICLE', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%水龙头%' OR tags_json LIKE '%水龙头%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'WATCH','water','watch','particle',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%水龙头%' OR c.tags_json LIKE '%水龙头%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='WATCH' AND i.part_key='water');

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%宠物床%' OR tags_json LIKE '%宠物床%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'seat','STATIC',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'NONE', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%宠物床%' OR tags_json LIKE '%宠物床%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'SEAT','seat','seat','none',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%宠物床%' OR c.tags_json LIKE '%宠物床%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='SEAT' AND i.part_key='seat');

INSERT INTO pixel_component_part (component_id,part_key,role,width,height,palette_json,pixels_json)
 SELECT id,'body','STATIC',width,height,palette_json,pixels_json FROM pixel_component c
 WHERE author_id=1 AND (name LIKE '%台灯%' OR tags_json LIKE '%台灯%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO pixel_component_part (component_id,part_key,role,offset_x,offset_y,width,height,palette_json,pixels_json,z,anim_type,anim_json)
 SELECT id,'light','MOVABLE',width DIV 2-2,height DIV 2,4,2,
 '["#00000000","#6B4A30","#FFE6A3"]','[1,1,1,1,1,2,2,1]',1,'FRAME', '{"amplitude":2,"periodMs":1800}'
 FROM pixel_component WHERE author_id=1 AND (name LIKE '%台灯%' OR tags_json LIKE '%台灯%')
 ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point (component_id,type,part_key,actor_clip,prop_clip,duration_ms)
 SELECT c.id,'TOGGLE_LAMP','light','toggle_lamp','frame',3000 FROM pixel_component c
 WHERE c.author_id=1 AND (c.name LIKE '%台灯%' OR c.tags_json LIKE '%台灯%')
 AND NOT EXISTS (SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='TOGGLE_LAMP' AND i.part_key='light');

INSERT INTO pixel_component_part(component_id,part_key,role,width,height,palette_json,pixels_json,z,anim_type) SELECT id,'body','STATIC',16,32,'["#00000000", "#F4F1E8", "#FFFFFF", "#D8CFBC", "#B9AE98", "#F2C14E", "#C98F2E", "#FFE6A3", "#3F2C20", "#6B4A30", "#241A15"]','[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 10, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 10, 7, 6, 10, 0, 10, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 10, 5, 10, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 5, 6, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 10, 10, 5, 6, 10, 10, 10, 0, 0, 0, 0, 0, 0, 10, 10, 9, 9, 9, 9, 9, 9, 9, 9, 10, 10, 0, 0, 0, 10, 8, 8, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 10, 0, 0, 10, 8, 8, 8, 8, 8, 8, 8, 8, 8, 8, 8, 8, 10, 0, 0, 0, 10, 10, 8, 8, 8, 8, 8, 8, 8, 8, 10, 10, 0, 0, 0, 0, 0, 0, 10, 10, 10, 10, 10, 10, 10, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]',0,'NONE' FROM pixel_component WHERE author_id=1 AND name='落地灯' ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);

INSERT INTO pixel_component_part(component_id,part_key,role,width,height,palette_json,pixels_json,z,anim_type) SELECT id,'light','MOVABLE',16,13,'["#00000000", "#F4F1E8", "#FFFFFF", "#D8CFBC", "#B9AE98", "#F2C14E", "#C98F2E", "#FFE6A3", "#3F2C20", "#6B4A30", "#241A15"]','[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 10, 10, 10, 10, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 4, 4, 4, 4, 4, 4, 10, 0, 0, 0, 0, 0, 0, 0, 10, 2, 2, 2, 2, 1, 1, 3, 10, 0, 0, 0, 0, 0, 0, 0, 10, 3, 2, 2, 2, 1, 1, 3, 1, 10, 0, 0, 0, 0, 0, 0, 10, 2, 2, 2, 2, 1, 1, 3, 3, 10, 0, 0, 0, 0, 0, 10, 2, 2, 2, 2, 2, 1, 1, 3, 3, 10, 0, 0, 0, 0, 0, 10, 2, 2, 2, 2, 2, 1, 1, 3, 3, 1, 10, 0, 0, 0, 0, 10, 2, 2, 2, 2, 2, 1, 1, 3, 3, 1, 10, 0, 0, 0, 10, 2, 2, 2, 2, 2, 2, 1, 1, 3, 3, 3, 10, 0, 0, 0, 10, 2, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 1, 10, 0, 0, 10, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 10, 0, 0, 0, 10, 10, 10, 10, 10, 5, 6, 10, 10, 10, 6, 10, 0, 0]',1,'FRAME' FROM pixel_component WHERE author_id=1 AND name='落地灯' ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point(component_id,type,part_key,actor_clip,prop_clip,duration_ms) SELECT c.id,'TOGGLE_LAMP','light','toggle_lamp','toggle',3000 FROM pixel_component c WHERE author_id=1 AND name='落地灯' AND NOT EXISTS(SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='TOGGLE_LAMP' AND i.part_key='light');

INSERT INTO pixel_component_part(component_id,part_key,role,width,height,palette_json,pixels_json,z,anim_type) SELECT id,'body','STATIC',16,20,'["#00000000", "#8A5A3B", "#B97A4B", "#6B4A30", "#3F2C20", "#8FD3C7", "#6BB3A8", "#4F8A82", "#FFFFFF", "#241A15"]','[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 9, 2, 3, 9, 9, 9, 4, 9, 9, 4, 3, 9, 0, 0, 0, 9, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 9, 0, 0, 9, 5, 5, 8, 5, 5, 5, 5, 5, 5, 5, 5, 5, 9, 0, 0, 9, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 9, 0, 0, 9, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 9, 0, 0, 9, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 9, 0, 0, 0, 9, 3, 4, 9, 9, 9, 9, 9, 9, 3, 4, 9, 0, 0, 0, 0, 9, 3, 4, 4, 4, 4, 4, 4, 4, 3, 4, 9, 0, 0, 0, 0, 9, 3, 4, 9, 9, 9, 9, 9, 9, 3, 4, 9, 0, 0, 0, 0, 0, 9, 9, 0, 0, 0, 0, 0, 0, 9, 9, 0, 0, 0]',0,'NONE' FROM pixel_component WHERE author_id=1 AND name='木椅' ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);

INSERT INTO pixel_component_part(component_id,part_key,role,width,height,palette_json,pixels_json,z,anim_type) SELECT id,'seat','STATIC',16,10,'["#00000000", "#8A5A3B", "#B97A4B", "#6B4A30", "#3F2C20", "#8FD3C7", "#6BB3A8", "#4F8A82", "#FFFFFF", "#241A15"]','[0, 0, 0, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 0, 0, 0, 0, 0, 9, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 9, 0, 0, 0, 0, 9, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 9, 0, 0, 0, 0, 9, 2, 3, 9, 9, 9, 9, 9, 9, 4, 3, 9, 0, 0, 0, 0, 9, 2, 3, 2, 2, 2, 2, 2, 2, 4, 3, 9, 0, 0, 0, 0, 9, 2, 3, 3, 3, 3, 3, 3, 3, 4, 3, 9, 0, 0, 0, 0, 9, 2, 3, 9, 9, 9, 9, 9, 9, 4, 3, 9, 0, 0, 0, 0, 9, 2, 3, 9, 9, 9, 9, 9, 9, 4, 3, 9, 0, 0, 0, 0, 9, 2, 3, 2, 2, 2, 2, 2, 2, 4, 3, 9, 0, 0, 0, 0, 9, 2, 3, 3, 3, 3, 3, 3, 3, 4, 3, 9, 0, 0]',1,'NONE' FROM pixel_component WHERE author_id=1 AND name='木椅' ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point(component_id,type,part_key,actor_clip,prop_clip,duration_ms) SELECT c.id,'SEAT','seat','seat','sit',3000 FROM pixel_component c WHERE author_id=1 AND name='木椅' AND NOT EXISTS(SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='SEAT' AND i.part_key='seat');

INSERT INTO pixel_component_part(component_id,part_key,role,width,height,palette_json,pixels_json,z,anim_type) SELECT id,'body','STATIC',32,32,'["#00000000", "#B97A4B", "#D9A76C", "#8A5A3B", "#3F2C20", "#6B4A30", "#F4F1E8", "#FFFAF0", "#D8CFBC", "#FFFFFF", "#8FD3C7", "#6BB3A8", "#4F8A82", "#241A15"]','[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 3, 5, 5, 5, 4, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 11, 12, 10, 10, 11, 12, 10, 10, 11, 12, 10, 6, 13, 13, 1, 3, 4, 4, 4, 4, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 6, 13, 13, 1, 3, 5, 5, 5, 4, 6, 6, 6, 6, 6, 6, 6, 6, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 6, 13, 13, 1, 3, 5, 5, 5, 4, 8, 8, 8, 8, 8, 8, 8, 8, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 8, 13, 13, 1, 3, 3, 3, 3, 1, 8, 8, 8, 8, 8, 8, 8, 8, 10, 10, 11, 10, 10, 10, 10, 10, 10, 10, 12, 10, 10, 10, 10, 8, 13, 13, 1, 3, 3, 3, 3, 5, 5, 5, 5, 5, 5, 5, 5, 5, 10, 10, 10, 10, 10, 10, 11, 10, 10, 10, 10, 10, 10, 10, 10, 5, 13, 0, 13, 13, 13, 13, 13, 5, 4, 4, 4, 4, 4, 4, 4, 4, 12, 12, 4, 12, 12, 12, 12, 12, 4, 12, 12, 12, 12, 12, 4, 5, 13, 0, 0, 0, 0, 0, 0, 13, 5, 4, 4, 13, 13, 13, 13, 13, 12, 12, 13, 12, 12, 12, 12, 12, 13, 12, 12, 12, 12, 12, 4, 13, 0, 0, 0, 0, 0, 0, 0, 13, 5, 4, 4, 13, 0, 0, 0, 0, 13, 13, 0, 13, 13, 13, 13, 13, 0, 13, 13, 13, 5, 4, 4, 13, 0, 0, 0, 0, 0, 0, 0, 13, 5, 4, 4, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 5, 4, 4, 13, 0, 0, 0, 0, 0, 0, 13, 4, 4, 4, 4, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 4, 4, 4, 4, 13, 0, 0, 0, 0, 0, 0, 0, 13, 13, 13, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 13, 13, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]',0,'NONE' FROM pixel_component WHERE author_id=1 AND name='木床' ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);

INSERT INTO pixel_component_part(component_id,part_key,role,width,height,palette_json,pixels_json,z,anim_type) SELECT id,'seat','STATIC',32,16,'["#00000000", "#B97A4B", "#D9A76C", "#8A5A3B", "#3F2C20", "#6B4A30", "#F4F1E8", "#FFFAF0", "#D8CFBC", "#FFFFFF", "#8FD3C7", "#6BB3A8", "#4F8A82", "#241A15"]','[0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 13, 13, 13, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 2, 2, 2, 2, 2, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 1, 1, 1, 1, 1, 1, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 1, 1, 1, 1, 1, 1, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 3, 3, 3, 3, 4, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 3, 3, 3, 3, 4, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 3, 1, 1, 1, 4, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 3, 5, 5, 5, 4, 13, 13, 13, 13, 13, 13, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 3, 5, 5, 5, 4, 13, 9, 9, 9, 9, 9, 9, 13, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 1, 3, 5, 5, 5, 4, 7, 7, 7, 7, 7, 7, 7, 8, 13, 13, 13, 13, 13, 13, 13, 13, 13, 13, 13, 13, 13, 13, 13, 0, 0, 13, 1, 3, 5, 5, 5, 4, 7, 7, 7, 8, 7, 7, 7, 8, 9, 9, 11, 11, 11, 11, 11, 11, 11, 11, 11, 11, 11, 11, 11, 13, 0, 13, 1, 3, 4, 4, 4, 4, 7, 7, 7, 8, 7, 7, 7, 8, 8, 8, 10, 10, 11, 10, 10, 10, 11, 10, 10, 10, 11, 10, 10, 13, 0, 13, 1, 3, 5, 5, 5, 4, 7, 7, 7, 7, 7, 8, 7, 8, 8, 8, 10, 10, 11, 12, 10, 10, 11, 12, 10, 10, 11, 12, 10, 9, 13, 13, 1, 3, 5, 5, 5, 4, 13, 8, 8, 8, 8, 8, 8, 8, 8, 8, 10, 10, 11, 12, 10, 10, 11, 12, 10, 10, 11, 12, 10, 6, 13, 13, 1, 3, 5, 5, 5, 4, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 11, 12, 10, 10, 11, 12, 10, 10, 11, 12, 10, 6, 13]',1,'NONE' FROM pixel_component WHERE author_id=1 AND name='木床' ON DUPLICATE KEY UPDATE part_key=VALUES(part_key);
INSERT INTO interaction_point(component_id,type,part_key,actor_clip,prop_clip,duration_ms) SELECT c.id,'SLEEP','seat','sleep','sit',3000 FROM pixel_component c WHERE author_id=1 AND name='木床' AND NOT EXISTS(SELECT 1 FROM interaction_point i WHERE i.component_id=c.id AND i.type='SLEEP' AND i.part_key='seat');
