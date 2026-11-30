package com.pixroom.ai.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user_ai_setting")
public class UserAiSetting {

    @TableId(value = "user_id", type = IdType.INPUT)
    private Long userId;
    private String provider;
    private String baseUrl;
    private String completionsPath;
    private String model;
    /** null 表示自动判断；更新时也必须把 null 写入，才能从显式覆盖恢复为自动。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Boolean supportsVision;
    private String apiKeyCipher;
    private String apiKeyMask;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
