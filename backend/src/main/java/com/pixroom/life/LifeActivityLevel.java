package com.pixroom.life;

import java.util.Locale;

/**
 * 用户可选的活跃度档位：只决定“她多久想一次、一天想几次”，
 * 不改变行为风格、动作、WAIT 范围或步骤数。
 * 这里是规划节奏参数的唯一来源；LifeProperties 不再提供同样的三个值。
 */
public enum LifeActivityLevel {

    QUIET(600, 120, 12),
    NORMAL(120, 45, 40),
    LIVELY(60, 20, 80);

    private final int planningMinIntervalSeconds;
    private final int offlinePlanningIntervalMinutes;
    private final int dailyPlanningLimit;

    LifeActivityLevel(int planningMinIntervalSeconds, int offlinePlanningIntervalMinutes,
                      int dailyPlanningLimit) {
        this.planningMinIntervalSeconds = planningMinIntervalSeconds;
        this.offlinePlanningIntervalMinutes = offlinePlanningIntervalMinutes;
        this.dailyPlanningLimit = dailyPlanningLimit;
    }

    public int planningMinIntervalSeconds() {
        return planningMinIntervalSeconds;
    }

    public int offlinePlanningIntervalMinutes() {
        return offlinePlanningIntervalMinutes;
    }

    public int dailyPlanningLimit() {
        return dailyPlanningLimit;
    }

    public long planningMinIntervalMs() {
        return planningMinIntervalSeconds * 1000L;
    }

    public long offlinePlanningIntervalMs() {
        return offlinePlanningIntervalMinutes * 60_000L;
    }

    /** 数据库/旧数据里的未知值一律回退正常档；HTTP 入口用枚举绑定拒绝非法值。 */
    public static LifeActivityLevel from(String code) {
        if (code == null || code.isBlank()) return NORMAL;
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return NORMAL;
        }
    }
}
