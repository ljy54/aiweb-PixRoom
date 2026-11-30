package com.pixroom.component;

import com.pixroom.common.exception.ApiException;
import com.pixroom.component.dto.ComponentSaveRequest;

import java.util.List;
import java.util.Set;

/**
 * 组件像素数据校验：尺寸、调色板、索引数组、类别、图层与占地。
 */
public final class ComponentValidator {

    public static final Set<String> CATEGORIES = Set.of("FURNITURE", "WALL", "FLOOR", "TOY");
    private static final Set<String> LAYERS = Set.of("0", "1", "2", "3");

    private ComponentValidator() {
    }

    public static void validate(ComponentSaveRequest request) {
        PartValidator.validate(request.parts());
        String category = request.category() == null ? "" : request.category().toUpperCase();
        if (!CATEGORIES.contains(category)) {
            throw ApiException.badRequest("组件类别不合法");
        }
        int width = request.width() == null ? 0 : request.width();
        int height = request.height() == null ? 0 : request.height();
        if (width < 8 || width > 32 || height < 8 || height > 32) {
            throw ApiException.badRequest("画布尺寸需在 8-32 之间");
        }
        List<String> palette = request.palette();
        if (palette == null || palette.size() < 2 || palette.size() > 16) {
            throw ApiException.badRequest("调色板需为 2-16 个颜色");
        }
        for (int i = 0; i < palette.size(); i++) {
            String color = palette.get(i);
            if (i == 0) {
                if (color == null || !(color.equalsIgnoreCase("transparent") || color.matches("^#[0-9a-fA-F]{6}00$"))) {
                    throw ApiException.badRequest("调色板第 1 位必须是透明色");
                }
            } else if (color == null || !color.matches("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")) {
                throw ApiException.badRequest("颜色需为 #RRGGBB 或 #RRGGBBAA");
            }
        }
        List<Integer> data = request.data();
        ColorSlots.validate(request.colorSlots(), palette);
        if (data == null || data.size() != width * height) {
            throw ApiException.badRequest("像素数据长度必须等于宽 × 高");
        }
        for (Integer value : data) {
            if (value == null || value < 0 || value >= palette.size()) {
                throw ApiException.badRequest("像素索引超出调色板范围");
            }
        }
        int footprintW = request.footprintW() == null ? 1 : request.footprintW();
        int footprintH = request.footprintH() == null ? 1 : request.footprintH();
        if (footprintW < 1 || footprintW > 4 || footprintH < 1 || footprintH > 4) {
            throw ApiException.badRequest("占地需在 1-4 格之间");
        }
        int layer = request.layer() == null ? 3 : request.layer();
        if (!LAYERS.contains(String.valueOf(layer))) {
            throw ApiException.badRequest("图层不合法");
        }
        List<String> tags = request.tags();
        if (tags != null && (tags.size() > 5 || tags.stream().anyMatch(t -> t == null || t.length() > 12))) {
            throw ApiException.badRequest("标签最多 5 个，每个不超过 12 个字符");
        }
    }
}
