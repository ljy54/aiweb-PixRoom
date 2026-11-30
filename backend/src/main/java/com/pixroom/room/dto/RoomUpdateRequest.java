package com.pixroom.room.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RoomUpdateRequest(
        @Size(min = 1, max = 40, message = "房间名需为 1-40 个字符") String name,
        @Pattern(regexp = "night|dawn|garden|star", message = "墙纸样式不合法") String wallStyle,
        @Pattern(regexp = "wood|tile|carpet|grass", message = "地板样式不合法") String floorStyle
) {
}
