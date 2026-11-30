package com.pixroom.ai.vo;

public record AiStatusVO(
        boolean enabled,
        boolean configured,
        String model,
        int dailyLimit,
        int usedToday,
        String mode,
        String source,
        boolean supportsVision
) {
}
