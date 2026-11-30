package com.pixroom.community.dto;

import jakarta.validation.constraints.Pattern;

public record ResolveReportRequest(
        @Pattern(regexp = "RESOLVED|REJECTED", message = "处理结果不合法") String action
) {
}
