package com.pixroom.pet.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pet_relationship")
public class PetRelationship {

    @TableId
    private Long userId;
    private Integer affinity;
    private Integer trust;
    private Integer missing;
    private Integer boredom;
    private Integer curiosity;
    private Integer chatCount;
    private LocalDateTime lastSeenAt;
    private LocalDateTime lastChatAt;
    private LocalDateTime lastGreetedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
