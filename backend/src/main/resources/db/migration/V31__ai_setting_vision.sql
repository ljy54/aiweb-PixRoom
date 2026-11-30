-- V31：用户可手动指定自定义模型是否支持图片。
-- NULL 表示按模型名自动判断（兼容旧数据）；由 AI 接入设置页在识别到多模态模型时写入。
ALTER TABLE user_ai_setting
    ADD COLUMN supports_vision TINYINT(1) NULL AFTER model;
