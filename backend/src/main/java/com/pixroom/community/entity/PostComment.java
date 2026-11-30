package com.pixroom.community.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("post_comment")
public class PostComment {

    private Long id;
    private Long postId;
    private Long userId;
    private String content;
    private String status;
    private LocalDateTime createdAt;
}
