package com.pixroom.pet.vo;

import java.time.LocalDateTime;

public record PetMemoryVO(Long id, String type, String content, String source, String visibility,
                          Integer importance, String sourceRef, LocalDateTime createdAt, String tier,
                          LocalDateTime pinnedAt, LocalDateTime expiresAt, LocalDateTime archivedAt,
                          LocalDateTime recoverUntil, LocalDateTime validTo, String status, long rowVersion) {
}
