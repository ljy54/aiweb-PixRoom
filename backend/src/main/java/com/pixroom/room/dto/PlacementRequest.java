package com.pixroom.room.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record PlacementRequest(
        @NotNull(message = "缺少组件 ID") Long componentId,
        @NotNull @Min(value = 0, message = "x 坐标不合法") Integer x,
        @NotNull @Min(value = 0, message = "y 坐标不合法") Integer y,
        Integer layer,
        Integer rotation,
        Integer zIndex,
        java.util.Map<String,String> paletteOverride
) {
    public PlacementRequest(Long componentId,Integer x,Integer y,Integer layer,Integer rotation,Integer zIndex) {
        this(componentId,x,y,layer,rotation,zIndex,null);
    }
}
