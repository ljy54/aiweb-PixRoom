package com.pixroom.room.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("room")
public class Room {

    private Long id;
    private Long userId;
    private String name;
    private Integer width;
    private Integer height;
    private String wallStyle;
    private String floorStyle;
    private Integer version;
    private String visibility;
    private Long sourceRoomId;
    private Long sourceUserId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
