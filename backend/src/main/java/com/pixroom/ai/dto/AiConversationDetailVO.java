package com.pixroom.ai.vo;

import java.util.List;

public record AiConversationDetailVO(Long id, String title, List<AiMessageVO> messages) {
}
