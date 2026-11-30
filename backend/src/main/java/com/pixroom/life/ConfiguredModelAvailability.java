package com.pixroom.life;

import com.pixroom.ai.UserAiSettingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class ConfiguredModelAvailability implements ModelAvailability {

    private static final Logger log = LoggerFactory.getLogger(ConfiguredModelAvailability.class);
    private final UserAiSettingService userAiSettingService;

    public ConfiguredModelAvailability(UserAiSettingService userAiSettingService) {
        this.userAiSettingService = userAiSettingService;
    }

    @Override
    public boolean available(long userId) {
        try {
            return userAiSettingService.resolve(userId).client().available();
        } catch (Exception e) {
            log.warn("解析用户模型可用性失败 userId={} : {}", userId, e.getMessage());
            return false;
        }
    }
}
