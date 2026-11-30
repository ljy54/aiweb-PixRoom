package com.pixroom.component.dto;
import java.util.List;
import java.util.Map;
public record ComponentPartData(String partKey, String role, int offsetX, int offsetY,
 int width, int height, List<String> palette, List<Integer> data, int z,
 String animType, Map<String,Object> anim, String colorSlot) {}
