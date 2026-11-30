-- V19 wooden furniture shares a body/seat palette. Expose both layers through
-- the template color model, preserving their original pixels and empty values.
UPDATE pixel_component c
JOIN pixel_component_part p ON p.component_id=c.id AND p.part_key='seat'
SET c.is_template=1,
 c.color_slots_json=JSON_OBJECT('version',1,'slots',JSON_ARRAY(
 JSON_OBJECT('key','body','label','主体','paletteIndexes',JSON_ARRAY(1),
 'defaultColor',JSON_UNQUOTE(JSON_EXTRACT(c.palette_json,'$[1]')),
 'partPaletteIndexes',JSON_OBJECT('seat',JSON_ARRAY(1))),
 JSON_OBJECT('key','accent','label','点缀','paletteIndexes',JSON_ARRAY(2),
 'defaultColor',JSON_UNQUOTE(JSON_EXTRACT(c.palette_json,'$[2]')),
 'partPaletteIndexes',JSON_OBJECT('seat',JSON_ARRAY(2)))
 ),'values',JSON_OBJECT())
WHERE c.author_id=1 AND c.name IN ('木床','木椅')
 AND c.color_slots_json IS NULL AND p.palette_json=c.palette_json;
