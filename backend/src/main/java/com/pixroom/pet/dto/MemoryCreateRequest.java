package com.pixroom.pet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record MemoryCreateRequest(
        @Pattern(regexp = "GOAL|PREFERENCE|EVENT|FACT", message = "记忆类型不合法") String type,
        @NotBlank(message = "记忆内容不能为空")
        @Size(max = 500, message = "记忆最多 500 个字符") String content,
        LocalDateTime expiresAt
) {
    public MemoryCreateRequest(String type, String content) { this(type, content, null); }
}
