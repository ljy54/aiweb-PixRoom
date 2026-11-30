package com.pixroom.community.vo;

import java.util.List;

public record FeedVO(List<PostSummaryVO> items, Long nextCursor, boolean hasMore) {
}
