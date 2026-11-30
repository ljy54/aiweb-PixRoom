package com.pixroom.pet.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pet_action_log")
public class PetActionLog {

    private Long id;
    private Long petId;
    private Long userId;
    private String action;
    private Integer deltaExp;
    private LocalDateTime createdAt;
}
