package com.pixroom.pet.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("pet_diary")
public class PetDiary {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long petId;
    private String title;
    private String content;
    private String mood;
    private LocalDate diaryDate;
    private Long mediaId;
    private Long postId;
    private Boolean draft;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
