package com.pixroom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ai_conversation")
public class AiConversation {

    private Long id;
    private Long userId;
    private Long petId;
    private String scene;
    private String title;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
