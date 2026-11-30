package com.pixroom.user.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("app_user")
public class AppUser {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    // 凭据只由找回流程显式更新，普通资料更新不能回写旧值。
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String passwordHash;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String recoveryEmail;
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private int authVersion;
    private String nickname;
    private Long avatarMediaId;
    private String bio;
    private String role;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}
