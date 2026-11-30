package com.pixroom.ai;

import com.pixroom.common.config.AiProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiClientConfig {

    @Bean
    public AiModelClient aiModelClient(AiProperties properties) {
        if (!properties.usable()) {
            return new NoopModelClient();
        }
        try {
            return new SpringAiModelClient(properties);
        } catch (RuntimeException e) {
            // 客户端初始化失败时降级为离线模式，不阻塞应用启动。
            return new NoopModelClient();
        }
    }
}
