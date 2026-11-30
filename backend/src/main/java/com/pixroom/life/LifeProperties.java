package com.pixroom.life;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 自主生活调度参数。这些是初始值，不是对模型费用的承诺。
 * 规划节奏（最小间隔、离线间隔、每日上限）由用户活跃度档位 {@link LifeActivityLevel} 决定，
 * 不在本配置里再留一份。
 * 注意：schedulerEnabled 仅为配置兼容保留，调度器始终注册——世界推进不能被关闭；
 * 关闭 AI 规划请用 enabled（会回退规则生活），单用户暂停用 /autonomy-settings。
 */
@ConfigurationProperties(prefix = "app.life")
public record LifeProperties(
        boolean enabled,
        boolean schedulerEnabled,
        long schedulerDelayMs,
        int batchSize,
        int leaseSeconds,
        int plannerTimeoutSeconds,
        int thoughtExpiryMinutes,
        int planExpiryMinutes,
        int waitMinSeconds,
        int waitMaxSeconds,
        int offlineWindowHours,
        int activeWindowHours
) {
    public LifeProperties {
        if (schedulerDelayMs <= 0) schedulerDelayMs = 1_000;
        if (batchSize <= 0) batchSize = 20;
        if (leaseSeconds <= 0) leaseSeconds = 90;
        if (plannerTimeoutSeconds <= 0) plannerTimeoutSeconds = 30;
        if (thoughtExpiryMinutes <= 0) thoughtExpiryMinutes = 180;
        if (planExpiryMinutes <= 0) planExpiryMinutes = 30;
        if (waitMinSeconds <= 0) waitMinSeconds = 30;
        if (waitMaxSeconds <= waitMinSeconds) waitMaxSeconds = 900;
        if (offlineWindowHours <= 0) offlineWindowHours = 24;
        if (activeWindowHours <= 0) activeWindowHours = 24;
    }
}
