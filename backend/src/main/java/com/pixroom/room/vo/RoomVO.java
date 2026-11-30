package com.pixroom.room.vo;

import com.pixroom.component.vo.ComponentVO;

import java.time.LocalDateTime;
import java.util.List;

public record RoomVO(
        Long id,
        String name,
        int width,
        int height,
        String wallStyle,
        String floorStyle,
        int version,
        String visibility,
        Long sourceRoomId,
        Long sourceUserId,
        String sourceAuthorNickname,
        Long ownerId,
        String ownerNickname,
        List<PlacementVO> placements,
        List<ComponentVO> components,
        LocalDateTime updatedAt
) {
}
