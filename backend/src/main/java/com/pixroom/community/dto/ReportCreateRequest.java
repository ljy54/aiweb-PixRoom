package com.pixroom.community.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ReportCreateRequest(
        @NotBlank @Pattern(regexp = "POST|COMPONENT|USER", message = "举报目标类型不合法") String targetType,
        @NotNull(message = "缺少举报目标") Long targetId,
        @NotBlank(message = "请选择举报原因")
        @Pattern(regexp = "SPAM|ABUSE|COPYRIGHT|OTHER", message = "举报原因不合法") String reason,
        @Size(max = 500, message = "补充说明最多 500 个字符") String detail
) {
}
