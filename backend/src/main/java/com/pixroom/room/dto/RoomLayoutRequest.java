package com.pixroom.room.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RoomLayoutRequest(
        @NotNull(message = "缺少房间版本号") Integer version,
        @NotNull(message = "缺少放置列表")
        @Size(max = 60, message = "房间最多放置 60 件物品")
        List<@Valid PlacementRequest> placements
) {
}
