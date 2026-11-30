package com.pixroom.pet.dto;

import jakarta.validation.constraints.NotNull;

public record LifeExploreRequest(@NotNull Long componentId) {
}
