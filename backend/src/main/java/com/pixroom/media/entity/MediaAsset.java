package com.pixroom.media.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("media_asset")
public class MediaAsset {

    private Long id;
    private Long ownerId;
    private String kind;
    private String storagePath;
    private String mime;
    private Integer width;
    private Integer height;
    private Integer bytes;
    private String sha256;
    private String visibility;
    private String status;
    private LocalDateTime createdAt;
}
