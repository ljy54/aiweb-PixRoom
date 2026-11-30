package com.pixroom.ai.vo;

import java.time.LocalDateTime;

public record AiConversationVO(Long id, String title, LocalDateTime updatedAt) {
}
