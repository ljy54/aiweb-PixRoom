package com.pixroom.component.entity;
import lombok.Data;
import com.baomidou.mybatisplus.annotation.*;
@Data
@TableName("pixel_component_part")
public class ComponentPart {
    private Long id;
    private Long componentId;
    private String partKey;
    private String role;
    private String paletteJson;
    private String pixelsJson;
    private String animType;
    private String animJson;
    private String colorSlot;
    private Integer offsetX;
    private Integer offsetY;
    private Integer width;
    private Integer height;
    private Integer z;
}
