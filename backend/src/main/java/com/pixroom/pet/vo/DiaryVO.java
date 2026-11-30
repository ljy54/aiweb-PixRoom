package com.pixroom.pet.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record DiaryVO(
        Long id,
        String title,
        String content,
        String mood,
        LocalDate diaryDate,
        Long mediaId,
        Long postId,
        String coverUrl,
        String postTitle,
        LocalDateTime createdAt,
        boolean draft
) {
}
