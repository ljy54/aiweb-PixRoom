package com.pixroom.component.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pixel_component")
public class PixelComponent {

    private String kind;
    private Integer isTemplate;
    private String colorSlotsJson;
    private Long id;
    private Long authorId;
    private String name;
    private String category;
    private Integer width;
    private Integer height;
    private String paletteJson;
    private String pixelsJson;
    private Integer anchorX;
    private Integer anchorY;
    private Integer footprintW;
    private Integer footprintH;
    private Integer layer;
    private String tagsJson;
    private String visibility;
    private String status;
    private Long remixOf;
    private Integer usageCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
