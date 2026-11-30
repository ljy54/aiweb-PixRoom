package com.pixroom.component.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user_component")
public class UserComponent {

    private Long id;
    private Long userId;
    private Long componentId;
    private String source;
    private LocalDateTime createdAt;
}
