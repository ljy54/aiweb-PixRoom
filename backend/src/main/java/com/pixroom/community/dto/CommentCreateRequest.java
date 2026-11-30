package com.pixroom.community.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CommentCreateRequest(
        @NotBlank(message = "评论不能为空")
        @Size(max = 500, message = "评论最多 500 个字符") String content
) {
}
