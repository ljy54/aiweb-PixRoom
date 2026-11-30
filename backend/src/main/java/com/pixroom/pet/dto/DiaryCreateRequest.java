package com.pixroom.pet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record DiaryCreateRequest(
        @Size(max = 60, message = "日记标题最多 60 个字符") String title,
        @NotBlank(message = "写点什么吧")
        @Size(max = 1000, message = "日记最多 1000 个字符") String content,
        @Pattern(regexp = "HAPPY|CALM|TIRED|EXCITED", message = "心情不合法") String mood,
        LocalDate diaryDate,
        Long mediaId,
        Long postId
) {
}
