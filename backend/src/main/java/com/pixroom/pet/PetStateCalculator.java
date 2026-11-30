package com.pixroom.pet;

import com.pixroom.pet.entity.Pet;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 宠物状态纯函数：离线衰减、动作收益、等级换算。参数集中在此便于测试与演示调整。
 * 精力按“作息”结算：睡觉时段恢复、醒着缓慢消耗，休息活动额外补一段。
 */
public final class PetStateCalculator {

    public static final double HUNGER_PER_HOUR = 4.0;
    /** 醒着时每小时消耗的精力。 */
    public static final double ENERGY_PER_HOUR = 2.0;
    /** 睡觉时段每小时恢复的精力。 */
    public static final double SLEEP_ENERGY_PER_HOUR = 12.0;
    /** 完成一次「歇一会儿」恢复的精力。 */
    public static final int REST_ENERGY_GAIN = 20;
    /** 完成一次「安静睡觉」恢复的精力。 */
    public static final int SLEEP_ACTIVITY_ENERGY_GAIN = 30;
    /** 与小鲸的作息一致：23:00-06:00 在睡觉。 */
    public static final int SLEEP_START_HOUR = 23;
    public static final int SLEEP_END_HOUR = 6;
    public static final double MOOD_PER_HOUR = 1.2;
    public static final double MAX_OFFLINE_HOURS = 24.0;
    public static final int MAX_LEVEL = 20;

    private PetStateCalculator() {
    }

    public static void applyDecay(Pet pet, LocalDateTime now) {
        if (pet.getLastTickAt() == null) {
            pet.setLastTickAt(now);
            return;
        }
        long seconds = Duration.between(pet.getLastTickAt(), now).getSeconds();
        if (seconds <= 0) {
            return;
        }
        double hours = Math.min(seconds / 3600.0, MAX_OFFLINE_HOURS);
        pet.setHunger(clamp((int) Math.round(pet.getHunger() + hours * HUNGER_PER_HOUR)));
        // 精力不只看流逝时间，还要分睡觉/醒着：夜里睡觉补回来，白天慢慢消耗。
        pet.setEnergy(clamp(pet.getEnergy()
                + energyDelta(now.minusSeconds(Math.round(hours * 3600)), now)));
        pet.setMood(clamp((int) Math.round(pet.getMood() - hours * MOOD_PER_HOUR)));
        pet.setLastTickAt(now);
    }

    /** [from, to) 内的精力净变化：睡觉时段 +SLEEP_ENERGY_PER_HOUR，其余时段 -ENERGY_PER_HOUR。 */
    static int energyDelta(LocalDateTime from, LocalDateTime to) {
        double sleepHours = 0;
        double awakeHours = 0;
        LocalDateTime cursor = from;
        while (cursor.isBefore(to)) {
            LocalDateTime hourEnd = cursor.truncatedTo(ChronoUnit.HOURS).plusHours(1);
            LocalDateTime next = hourEnd.isAfter(to) ? to : hourEnd;
            double chunkHours = Duration.between(cursor, next).toMillis() / 3_600_000.0;
            if (isSleepHour(cursor.getHour())) {
                sleepHours += chunkHours;
            } else {
                awakeHours += chunkHours;
            }
            cursor = next;
        }
        return (int) Math.round(sleepHours * SLEEP_ENERGY_PER_HOUR - awakeHours * ENERGY_PER_HOUR);
    }

    public static boolean isSleepHour(int hour) {
        return hour >= SLEEP_START_HOUR || hour < SLEEP_END_HOUR;
    }

    /** 休息/睡觉活动完成时恢复精力，上限 100。 */
    public static int recoverEnergy(int energy, int gain) {
        return clamp(energy + gain);
    }

    public static int levelForExp(int exp) {
        return Math.min(MAX_LEVEL, Math.max(1, exp / 100 + 1));
    }

    public static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }

    public static boolean isCooling(LocalDateTime lastAt, LocalDateTime now, long cooldownSeconds) {
        return lastAt != null && Duration.between(lastAt, now).getSeconds() < cooldownSeconds;
    }

    public static LocalDateTime cooldownUntil(LocalDateTime lastAt, long cooldownSeconds) {
        return lastAt == null ? null : lastAt.plusSeconds(cooldownSeconds);
    }
}
