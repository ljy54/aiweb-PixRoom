package com.pixroom.component;

import com.pixroom.common.exception.ApiException;
import java.util.*;

/** Versioned, bounded palette substitution. Index zero always stays transparent. */
public record ColorSlots(int version, List<Slot> slots, Map<String,String> values) {
    public record Slot(String key, String label, List<Integer> paletteIndexes, String defaultColor,
                       Map<String,List<Integer>> partPaletteIndexes) {
        public Slot(String key, String label, List<Integer> paletteIndexes, String defaultColor) {
            this(key, label, paletteIndexes, defaultColor, Map.of());
        }
    }
    public static ColorSlots validate(ColorSlots input, List<String> palette) {
        if (input == null) return null;
        if (input.version != 1 || input.slots == null || input.slots.size() > 6 || palette.size() > 16)
            throw ApiException.badRequest("色槽版本或数量不合法");
        Set<String> keys = new HashSet<>(); Set<Integer> indexes = new HashSet<>();
        for (Slot s : input.slots) {
            if (s == null || s.key == null || !s.key.matches("[a-z][a-z0-9_]{0,31}") || !keys.add(s.key)
                    || s.label == null || s.label.isBlank() || s.label.length() > 20 || s.label.matches(".*[<>].*")
                    || s.paletteIndexes == null || s.paletteIndexes.isEmpty() || s.paletteIndexes.size() > 4 || !color(s.defaultColor))
                throw ApiException.badRequest("色槽定义不合法");
            for (Integer i : s.paletteIndexes) if (i == null || i < 1 || i >= palette.size() || !indexes.add(i))
                throw ApiException.badRequest("色槽索引越界、重叠或覆盖透明色");
        }
        Map<String,String> values = input.values == null ? Map.of() : input.values;
        validateValues(input, values);
        return new ColorSlots(1, List.copyOf(input.slots), Map.copyOf(values));
    }
    public static ColorSlots validate(ColorSlots input, List<String> palette,
                                      List<com.pixroom.component.dto.ComponentPartData> parts) {
        var result = validate(input, palette);
        if (result == null) return null;
        var palettes = new HashMap<String,List<String>>();
        if (parts != null) parts.forEach(part -> palettes.put(part.partKey(), part.palette()));
        var used = new HashMap<String,Set<Integer>>();
        for (Slot slot : result.slots) {
            if (slot.partPaletteIndexes == null) continue;
            if (slot.partPaletteIndexes.size() > 8) throw ApiException.badRequest("部件色槽数量越界");
            for (var entry : slot.partPaletteIndexes.entrySet()) {
                var colors = palettes.get(entry.getKey());
                var indexes = entry.getValue();
                if (colors == null || indexes == null || indexes.isEmpty() || indexes.size() > 4)
                    throw ApiException.badRequest("部件色槽无效");
                var seen = used.computeIfAbsent(entry.getKey(), key -> new HashSet<>());
                for (Integer index : indexes) {
                    if (index == null || index <= 0 || index >= colors.size() || !seen.add(index))
                        throw ApiException.badRequest("部件色槽索引越界或重叠");
                }
            }
        }
        return result;
    }
    public static void validateValues(ColorSlots slots, Map<String,String> values) {
        if (values == null) return;
        Set<String> keys = new HashSet<>();
        if (slots != null && slots.slots != null) slots.slots.forEach(s -> keys.add(s.key));
        if (values.size() > 6 || values.entrySet().stream().anyMatch(e -> !keys.contains(e.getKey()) || !color(e.getValue())))
            throw ApiException.badRequest("配色包含未知色槽或非法颜色");
    }
    private static boolean color(String s) { return s != null && s.matches("#[0-9A-Fa-f]{6}"); }
    public List<String> apply(List<String> palette, Map<String,String> override) {
        var result = new ArrayList<>(palette);
        var selected = new HashMap<>(values == null ? Map.<String,String>of() : values);
        if (override != null) selected.putAll(override);
        if (slots != null) for (Slot slot : slots) {
            String color = selected.get(slot.key);
            if (color != null) for (int index : slot.paletteIndexes) if (index > 0 && index < result.size()) result.set(index,color);
        }
        return result;
    }
}
