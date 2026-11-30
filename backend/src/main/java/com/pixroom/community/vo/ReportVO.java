package com.pixroom.community.vo;

import java.time.LocalDateTime;

public record ReportVO(
        Long id,
        String targetType,
        Long targetId,
        String reason,
        String detail,
        String status,
        Long reporterId,
        String reporterNickname,
        LocalDateTime createdAt
) {
}
