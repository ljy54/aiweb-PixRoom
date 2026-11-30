package com.pixroom.community.vo;

import com.pixroom.component.vo.AuthorVO;

import java.time.LocalDateTime;

public record PostSummaryVO(
        Long id,
        String type,
        String title,
        String coverUrl,
        AuthorVO author,
        int likeCount,
        int commentCount,
        boolean liked,
        String status,
        LocalDateTime createdAt
) {
}
