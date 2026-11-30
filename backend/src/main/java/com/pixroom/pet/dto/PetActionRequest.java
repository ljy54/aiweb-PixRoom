package com.pixroom.pet.dto;

import jakarta.validation.constraints.NotBlank;

public record PetActionRequest(@NotBlank(message = "缺少动作类型") String action) {
}
