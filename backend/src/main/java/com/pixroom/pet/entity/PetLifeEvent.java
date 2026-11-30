package com.pixroom.pet.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 小鲸真实发生过的一件小事；生活时间线与聊天的“今天发生过什么”都以它为准。 */
@Data
@TableName("pet_life_event")
public class PetLifeEvent {

    private Long id;
    private Long userId;
    private Long petId;
    private String scene;
    private String eventType;
    private String origin;
    private String title;
    private String detail;
    private Long componentId;
    private String dedupeKey;
    private String memoryState;
    private Long memoryId;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;
}
