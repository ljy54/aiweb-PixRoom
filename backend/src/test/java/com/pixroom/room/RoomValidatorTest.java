package com.pixroom.room;

import com.pixroom.common.exception.ApiException;
import com.pixroom.component.vo.AuthorVO;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.component.vo.PixelDataVO;
import com.pixroom.room.dto.PlacementRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RoomValidatorTest {

    private final Map<Long, ComponentVO> components = new HashMap<>();

    RoomValidatorTest() {
        components.put(1L, component(1L, 2, 2));
        components.put(2L, component(2L, 2, 1));
    }

    private ComponentVO component(long id, int footprintW, int footprintH) {
        return new ComponentVO(id, "组件" + id, "FURNITURE", 16, 16,
                new PixelDataVO(16, 16, List.of("#00000000"), new ArrayList<>(List.of(0))),
                new AuthorVO(1L, "官方", null), 0, 0, footprintW, footprintH, 3,
                List.of(), "PUBLIC", "ACTIVE", 0, null, null);
    }

    private PlacementRequest placement(long componentId, int x, int y, int layer, int rotation) {
        return new PlacementRequest(componentId, x, y, layer, rotation, 0);
    }

    @Test
    void acceptsValidPlacement() {
        assertDoesNotThrow(() -> RoomValidator.validate(
                List.of(placement(1L, 0, 12, 3, 0)), 20, 14, components));
    }

    @Test
    void rejectsOutOfBounds() {
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(1L, 19, 12, 3, 0)), 20, 14, components));
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(1L, 18, 13, 3, 0)), 20, 14, components));
    }

    @Test
    void rotationSwapsFootprint() {
        // 2x1 组件旋转 90 度后按 1x2 校验：y=13 会让高度超出 14 行
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(2L, 18, 13, 3, 90)), 20, 14, components));
        assertDoesNotThrow(() -> RoomValidator.validate(
                List.of(placement(2L, 18, 12, 3, 90)), 20, 14, components));
    }

    @Test
    void rejectsBadLayerRotationAndCount() {
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(1L, 0, 0, 4, 0)), 20, 14, components));
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(1L, 0, 0, 3, 45)), 20, 14, components));
        List<PlacementRequest> tooMany = new ArrayList<>();
        for (int i = 0; i < 61; i++) tooMany.add(placement(1L, 0, 12, 3, 0));
        assertThrows(ApiException.class, () -> RoomValidator.validate(tooMany, 20, 14, components));
    }

    @Test
    void rejectsMissingComponent() {
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(99L, 0, 0, 3, 0)), 20, 14, components));
    }

    @Test
    void accepts24x16Boundaries() {
        // 24×16 房间：右下角 (22,14) 起步的 2×2 恰好贴合；越界一格即拒绝
        assertDoesNotThrow(() -> RoomValidator.validate(
                List.of(placement(1L, 22, 14, 3, 0)), 24, 16, components));
        assertDoesNotThrow(() -> RoomValidator.validate(
                List.of(placement(2L, 22, 15, 3, 0)), 24, 16, components));
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(1L, 23, 14, 3, 0)), 24, 16, components));
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(1L, 22, 15, 3, 0)), 24, 16, components));
    }

    @Test
    void rotationSwapsFootprintAt24x16BottomEdge() {
        // 2x1 组件旋转 90 度后按 1x2 校验：y=15 会让高度超出 16 行
        assertThrows(ApiException.class, () -> RoomValidator.validate(
                List.of(placement(2L, 22, 15, 3, 90)), 24, 16, components));
        assertDoesNotThrow(() -> RoomValidator.validate(
                List.of(placement(2L, 22, 14, 3, 90)), 24, 16, components));
    }
}