package com.pixroom.component.vo;

import java.util.List;

public record PixelDataVO(int width, int height, List<String> palette, List<Integer> data) {
}
