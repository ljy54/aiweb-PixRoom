package com.pixroom.room;

import com.pixroom.common.exception.ApiException;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.room.dto.PlacementRequest;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 房间放置校验：数量上限、坐标/占地边界、图层、旋转。
 */
public final class RoomValidator {

    public static final int MAX_PLACEMENTS = 60;
    private static final Set<Integer> ROTATIONS = Set.of(0, 90, 180, 270);

    private RoomValidator() {
    }

    public static void validate(List<PlacementRequest> placements, int width, int height,
                                Map<Long, ComponentVO> components) {
        if (placements == null) {
            throw ApiException.badRequest("缺少放置列表");
        }
        if (placements.size() > MAX_PLACEMENTS) {
            throw ApiException.badRequest("房间最多放置 60 件物品");
        }
        for (PlacementRequest placement : placements) {
            ComponentVO component = components.get(placement.componentId());
            if (component == null) {
                throw ApiException.badRequest("房间中包含不可用的组件");
            }
            int x = placement.x() == null ? 0 : placement.x();
            int y = placement.y() == null ? 0 : placement.y();
            int layer = placement.layer() == null ? 3 : placement.layer();
            int rotation = placement.rotation() == null ? 0 : placement.rotation();
            if (x < 0 || y < 0) {
                throw ApiException.badRequest("放置坐标不能为负数");
            }
            // 旋转 90/270 时宽高互换
            int footprintW = component.footprintW();
            int footprintH = component.footprintH();
            if (rotation == 90 || rotation == 270) {
                int tmp = footprintW;
                footprintW = footprintH;
                footprintH = tmp;
            }
            if (x + footprintW > width || y + footprintH > height) {
                throw ApiException.badRequest("家具超出房间边界");
            }
            if (layer < 0 || layer > 3) {
                throw ApiException.badRequest("图层不合法");
            }
            if (!ROTATIONS.contains(rotation)) {
                throw ApiException.badRequest("旋转角度必须是 0/90/180/270");
            }
        }
    }
}
