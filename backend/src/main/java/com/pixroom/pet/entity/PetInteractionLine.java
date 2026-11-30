package com.pixroom.pet.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pet_interaction_line")
public class PetInteractionLine {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long componentId;
    private String lineText;
    private String modelName;
    private LocalDateTime createdAt;
}
