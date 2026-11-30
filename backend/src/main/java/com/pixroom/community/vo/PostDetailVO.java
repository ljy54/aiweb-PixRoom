package com.pixroom.community.vo;

import com.pixroom.component.vo.AuthorVO;
import com.pixroom.component.vo.ComponentVO;

import java.time.LocalDateTime;
import java.util.List;

public record PostDetailVO(
        Long id,
        String type,
        String title,
        String caption,
        String coverUrl,
        AuthorVO author,
        int likeCount,
        int commentCount,
        int collectCount,
        boolean liked,
        boolean collected,
        boolean mine,
        Long roomId,
        Long componentId,
        Long mediaId,
        Long petId,
        Long sourcePostId,
        ComponentVO component,
        RoomBriefVO room,
        List<CommentVO> comments,
        String status,
        LocalDateTime createdAt
) {
}
