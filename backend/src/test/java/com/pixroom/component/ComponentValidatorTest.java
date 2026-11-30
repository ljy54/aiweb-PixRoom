package com.pixroom.component;

import com.pixroom.common.exception.ApiException;
import com.pixroom.component.dto.ComponentSaveRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ComponentValidatorTest {

    private static final List<String> PALETTE = List.of("#00000000", "#171a21", "#f2c14e");

    private ComponentSaveRequest request(int width, int height, List<Integer> data, List<String> palette,
                                         int footprintW, int footprintH, int layer, List<String> tags) {
        return new ComponentSaveRequest("夜灯", "FURNITURE", width, height, palette, data,
                8, 15, footprintW, footprintH, layer, tags, "PUBLIC");
    }

    private List<Integer> data(int size) {
        return new ArrayList<>(Collections.nCopies(size, 0));
    }

    @Test
    void acceptsValidComponent() {
        assertDoesNotThrow(() -> ComponentValidator.validate(request(16, 16, data(256), PALETTE, 1, 1, 3, List.of("夜灯"))));
    }

    @Test
    void rejectsBadDimensions() {
        assertThrows(ApiException.class, () -> ComponentValidator.validate(request(7, 16, data(112), PALETTE, 1, 1, 3, null)));
        assertThrows(ApiException.class, () -> ComponentValidator.validate(request(33, 16, data(528), PALETTE, 1, 1, 3, null)));
    }

    @Test
    void rejectsBadPalette() {
        assertThrows(ApiException.class, () -> ComponentValidator.validate(request(16, 16, data(256), List.of("#00000000"), 1, 1, 3, null)));
        assertThrows(ApiException.class, () -> ComponentValidator.validate(
                request(16, 16, data(256), List.of("#ffffff", "#000000"), 1, 1, 3, null)));
        assertThrows(ApiException.class, () -> ComponentValidator.validate(
                request(16, 16, data(256), List.of("#00000000", "red"), 1, 1, 3, null)));
    }

    @Test
    void rejectsBadPixelData() {
        assertThrows(ApiException.class, () -> ComponentValidator.validate(request(16, 16, data(255), PALETTE, 1, 1, 3, null)));
        List<Integer> outOfRange = data(256);
        outOfRange.set(10, 9);
        assertThrows(ApiException.class, () -> ComponentValidator.validate(request(16, 16, outOfRange, PALETTE, 1, 1, 3, null)));
    }

    @Test
    void rejectsBadFootprintLayerCategoryAndTags() {
        assertThrows(ApiException.class, () -> ComponentValidator.validate(request(16, 16, data(256), PALETTE, 5, 1, 3, null)));
        assertThrows(ApiException.class, () -> ComponentValidator.validate(request(16, 16, data(256), PALETTE, 1, 1, 5, null)));
        ComponentSaveRequest badCategory = new ComponentSaveRequest("x", "CHAIR", 16, 16, PALETTE, data(256),
                0, 0, 1, 1, 3, null, "PUBLIC");
        assertThrows(ApiException.class, () -> ComponentValidator.validate(badCategory));
        assertThrows(ApiException.class, () -> ComponentValidator.validate(
                request(16, 16, data(256), PALETTE, 1, 1, 3, List.of("1", "2", "3", "4", "5", "6"))));
        assertThrows(ApiException.class, () -> ComponentValidator.validate(
                request(16, 16, data(256), PALETTE, 1, 1, 3, List.of("这个标签太长了超过十二个字符限制"))));
    }
}
