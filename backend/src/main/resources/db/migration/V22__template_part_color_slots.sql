-- Link semantic component slots to the independently indexed V19 part palettes.
-- Preserve values and pixels, including previously copied private components.
UPDATE pixel_component c
JOIN (
 SELECT part.component_id, JSON_OBJECTAGG(part.part_key, JSON_ARRAY(1)) AS primary_indexes,
        JSON_OBJECTAGG(part.part_key, JSON_ARRAY(2)) AS accent_indexes
 FROM pixel_component_part part JOIN pixel_component source ON source.id=part.component_id
 WHERE part.part_key IN ('seat','light','cloth','flame','record')
   AND (part.palette_json = source.palette_json OR part.palette_json = CAST('["#00000000","#6B4A30","#FFE6A3"]' AS JSON))
 GROUP BY part.component_id
) p ON p.component_id=c.id
SET c.color_slots_json=JSON_SET(c.color_slots_json,
 '$.slots[0].partPaletteIndexes',p.primary_indexes,
 '$.slots[1].partPaletteIndexes',p.accent_indexes)
WHERE JSON_UNQUOTE(JSON_EXTRACT(c.color_slots_json,'$.slots[0].key'))='body'
 AND JSON_UNQUOTE(JSON_EXTRACT(c.color_slots_json,'$.slots[1].key'))='accent'
 AND JSON_EXTRACT(c.color_slots_json,'$.slots[0].partPaletteIndexes') IS NULL
 AND JSON_EXTRACT(c.color_slots_json,'$.slots[1].partPaletteIndexes') IS NULL;
