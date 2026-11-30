package com.pixroom.pet.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pet")
public class Pet {

    private Long id;
    private Long userId;
    private String name;
    private String species;
    @com.baomidou.mybatisplus.annotation.TableField(updateStrategy = com.baomidou.mybatisplus.annotation.FieldStrategy.NEVER)
    private String form;
    @com.baomidou.mybatisplus.annotation.TableField(updateStrategy = com.baomidou.mybatisplus.annotation.FieldStrategy.NEVER)
    private String appearanceJson;
    @com.baomidou.mybatisplus.annotation.TableField(updateStrategy = com.baomidou.mybatisplus.annotation.FieldStrategy.NEVER)
    private String personaJson;
    private String paletteJson;
    private Integer level;
    private Integer exp;
    private Integer mood;
    private Integer energy;
    private Integer hunger;
    private LocalDateTime lastTickAt;
    private LocalDateTime lastFeedAt;
    private LocalDateTime lastPetAt;
    private LocalDateTime lastPlayAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
