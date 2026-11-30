package com.pixroom.community.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PostCreateRequest(
        @NotBlank(message = "缺少帖子类型")
        @Pattern(regexp = "ROOM|COMPONENT|MOMENT", message = "帖子类型不合法") String type,
        @NotBlank(message = "请填写标题")
        @Size(max = 60, message = "标题最多 60 个字符") String title,
        @Size(max = 500, message = "文案最多 500 个字符") String caption,
        Long roomId,
        Long componentId,
        Long mediaId,
        Long petId,
        Long sourcePostId
) {
}
