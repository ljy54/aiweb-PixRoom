package com.pixroom.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UserAiSettingRequest(
        @NotBlank(message = "请选择服务商")
        @Pattern(regexp = "ZHIPU|DEEPSEEK|OPENAI|OLLAMA|CUSTOM", message = "服务商不合法")
        String provider,

        @NotBlank(message = "请填写接口地址")
        @Size(max = 255, message = "接口地址过长")
        String baseUrl,

        @NotBlank(message = "请填写补全路径")
        @Size(max = 120, message = "补全路径过长")
        String completionsPath,

        @NotBlank(message = "请填写模型名称")
        @Size(max = 60, message = "模型名称过长")
        String model,

        @Size(max = 512, message = "API Key 过长")
        String apiKey,

        /** null = 按模型名自动判断；true/false = 用户显式指定是否支持图片。 */
        Boolean supportsVision
) {
}
