package com.pixroom.community.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("community_post")
public class CommunityPost {

    private Long id;
    private Long userId;
    private String type;
    private String title;
    private String caption;
    private Long roomId;
    private Long componentId;
    private Long mediaId;
    private Long petId;
    private Long sourcePostId;
    private String status;
    private Integer likeCount;
    private Integer commentCount;
    private Integer collectCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
