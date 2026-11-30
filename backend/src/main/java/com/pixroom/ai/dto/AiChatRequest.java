package com.pixroom.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiChatRequest(
        @NotBlank(message = "消息不能为空")
        @Size(max = 800, message = "消息最多 800 个字符") String message,
        Long conversationId
) {
}
