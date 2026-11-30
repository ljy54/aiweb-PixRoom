package com.pixroom.auth.dto;

import jakarta.validation.constraints.Size;

public record UpdateMeRequest(
        @Size(min = 1, max = 20, message = "昵称需为 1-20 个字符") String nickname,
        @Size(max = 160, message = "简介最多 160 个字符") String bio
) {
}
