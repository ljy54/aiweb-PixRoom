package com.pixroom.community.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("post_collect")
public class PostCollect {

    @com.baomidou.mybatisplus.annotation.TableId(value = "post_id", type = com.baomidou.mybatisplus.annotation.IdType.INPUT)
    private Long postId;
    private Long userId;
    private LocalDateTime createdAt;
}
