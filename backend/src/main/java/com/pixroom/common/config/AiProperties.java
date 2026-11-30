package com.pixroom.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(
        boolean enabled,
        String baseUrl,
        String completionsPath,
        String apiKey,
        String model,
        double temperature,
        int maxTokens,
        int dailyLimit,
        int timeoutSeconds,
        int maxInputChars
) {
    public AiProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://open.bigmodel.cn/api/paas";
        }
        if (completionsPath == null || completionsPath.isBlank()) {
            completionsPath = "/v4/chat/completions";
        }
        if (model == null || model.isBlank()) {
            model = "glm-4.7-flash";
        }
        if (dailyLimit <= 0) {
            dailyLimit = 40;
        }
        if (timeoutSeconds <= 0) {
            timeoutSeconds = 60;
        }
        if (maxInputChars <= 0) {
            maxInputChars = 800;
        }
    }

    public boolean usable() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }
}
