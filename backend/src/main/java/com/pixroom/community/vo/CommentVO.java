package com.pixroom.community.vo;

import com.pixroom.component.vo.AuthorVO;

import java.time.LocalDateTime;

public record CommentVO(Long id, String content, AuthorVO author, boolean mine, LocalDateTime createdAt) {
}
