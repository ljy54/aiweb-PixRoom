package com.pixroom.pet.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record InteractionLineRequest(
        @NotNull(message = "组件不能为空")
        Long componentId,
        @Size(max = 12, message = "时段参数过长")
        String phase
) {
}
