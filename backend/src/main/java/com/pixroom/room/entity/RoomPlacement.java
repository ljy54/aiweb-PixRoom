package com.pixroom.room.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("room_placement")
public class RoomPlacement {

    private Long id;
    private Long roomId;
    private Long componentId;
    private Integer x;
    private Integer y;
    private Integer layer;
    private Integer rotation;
    private Integer zIndex;
    private String paletteOverrideJson;
    private LocalDateTime createdAt;
}
