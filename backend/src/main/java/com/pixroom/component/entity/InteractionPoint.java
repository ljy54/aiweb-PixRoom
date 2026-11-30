package com.pixroom.component.entity;
import lombok.Data;
import com.baomidou.mybatisplus.annotation.*;
@Data
@TableName("interaction_point")
public class InteractionPoint {
    private Long id;
    private Long componentId;
    private Long durationMs;
    private String templateCode;
    private String sceneCode;
    private String type;
    private String partKey;
    private String facing;
    private String actorClip;
    private String propClip;
    private Double approachDx;
    private Double approachDy;
    private Double anchorDx;
    private Double anchorDy;
    private Integer priority;
    private Integer enabled;
}
