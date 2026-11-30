package com.pixroom.pet.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("pet_memory")
public class PetMemory {

    private Long id;
    private Long petId;
    private Long userId;
    private String type;
    private String content;
    private String source;
    private String visibility;
    private Integer importance;
    private LocalDateTime lastUsedAt;
    private Integer useCount;
    private String dedupeKey;
    private String sourceRef;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime validTo;
    private String tier;
    private String baseTier;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime pinnedAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime expiresAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime archivedAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String factKey;
    private Long rowVersion;
    private Boolean sharedActivity;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
