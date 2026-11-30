package com.pixroom.ai.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 读取模型列表的可选参数：字段为空时回退到已保存的配置。
 * 只用于「识别 Key 下有哪些模型」，不会保存任何内容。
 */
public record AiModelListRequest(
        @Pattern(regexp = "ZHIPU|DEEPSEEK|OPENAI|OLLAMA|CUSTOM", message = "服务商不合法")
        String provider,

        @Size(max = 255, message = "接口地址过长")
        String baseUrl,

        @Size(max = 120, message = "补全路径过长")
        String completionsPath,

        @Size(max = 512, message = "API Key 过长")
        String apiKey,

        @Size(max = 120, message = "模型列表路径过长")
        String modelsPath
) {
}
