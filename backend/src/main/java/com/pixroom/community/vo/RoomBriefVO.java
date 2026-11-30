package com.pixroom.community.vo;

public record RoomBriefVO(Long id, String name, Long ownerId, String ownerNickname,
                          String wallStyle, String floorStyle, int version) {
}
