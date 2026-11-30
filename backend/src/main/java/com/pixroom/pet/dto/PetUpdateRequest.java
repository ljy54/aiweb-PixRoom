package com.pixroom.pet.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record PetUpdateRequest(
        @Size(min = 1, max = 20, message = "宠物名需为 1-20 个字符") String name,
        Map<String, String> palette
) {
}
