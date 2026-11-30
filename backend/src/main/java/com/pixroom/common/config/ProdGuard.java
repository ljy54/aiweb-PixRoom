package com.pixroom.common.config;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 生产环境必须显式配置 JWT 密钥，避免使用随机兜底导致所有会话不可预测。
 */
@Configuration
@Profile("prod")
public class ProdGuard {

    @Bean
    ApplicationRunner prodGuardRunner(AppProperties properties) {
        return args -> {
            if (properties.jwtSecret() == null || properties.jwtSecret().isBlank()) {
                throw new IllegalStateException("生产环境必须设置 JWT_SECRET（至少 32 字节）");
            }
        };
    }
}
