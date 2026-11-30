package com.pixroom.world;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 确定性环境天气：天气只由「上海日的 dayKey + userId」哈希决定，不依赖任何外部 API。
 *
 * <p>规则（设计稿 §6.3）：
 * <ul>
 *   <li>基础天气：一天从 00:00 起切成连续的天气块，每块 2–4 小时（当日最后一块按 24:00 截断）；</li>
 *   <li>METEOR（M2 夜间流星）：以「夜晚」为单位（当日 20:00 至次日 05:00）由同一个哈希
 *       选出一个 18–25 分钟的流星窗口；窗口是否可见由「窗口开始时刻」的基础天气
 *       （CLEAR / CLOUDY）决定，一旦可见则整段窗口独立于基础天气块、返回 METEOR，
 *       {@code weatherUntil} 为窗口结束时间（可跨过 24:00）；窗口外返回基础天气块；</li>
 *   <li>同一用户同一天、同一时刻的结果稳定可复现；换日/换用户得到不同序列；</li>
 *   <li>基础天气实际生成 CLEAR / CLOUDY / RAIN / WIND / FOG / SNOW；METEOR 只在 NIGHT 出现。</li>
 * </ul>
 * 昼夜档位边界与 {@code frontend/public/scene/home/layers.json} 的 {@code phases.bands} 一致。
 */
public final class WeatherProvider {

    /** 昼夜档位（DAWN 05:00–07:00 / DAY 07:00–17:00 / DUSK 17:00–20:00 / NIGHT 20:00–05:00）。 */
    public static final List<String> PHASES = List.of("DAWN", "DAY", "DUSK", "NIGHT");

    /** 天气取值：前 6 种由基础天气按权重生成；METEOR 仅作为夜间流星窗口叠加出现。 */
    public static final List<String> WEATHERS = List.of("CLEAR", "CLOUDY", "RAIN", "WIND", "FOG", "SNOW", "METEOR");

    /** 基础天气加权：晴 45%、多云 25%、雨 12%、风 10%、雾 5%、雪 3%（合计 100）；METEOR 权重 0，不参与基础分块。 */
    private static final int[] WEATHER_WEIGHTS = {45, 25, 12, 10, 5, 3, 0};

    /** 夜间流星（M2）：只在 NIGHT，且窗口开始时刻的基础天气为 CLEAR / CLOUDY 时出现。 */
    public static final String METEOR = "METEOR";

    /** 允许叠加 METEOR 的基础天气（以窗口开始时刻的天气为准）。 */
    private static final List<String> METEOR_BASE_WEATHERS = List.of("CLEAR", "CLOUDY");

    /** 每个夜晚恰好一个流星窗口：时长 18–25 分钟（8 档），起点按秒级哈希（降低不同用户撞窗概率）。 */
    private static final int METEOR_DURATION_STEPS = 8;
    private static final long METEOR_MIN_DURATION_MS = 18 * 60_000L;
    private static final long METEOR_START_STEP_MS = 1_000L;

    /** 夜晚：当日 20:00 至次日 05:00（与 NIGHT 档位一致）。 */
    private static final int NIGHT_START_HOUR = 20;
    private static final int NIGHT_END_HOUR = 5;

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long HOUR_MS = 3_600_000L;
    private static final long MIN_BLOCK_MS = 2 * HOUR_MS;
    private static final long MAX_BLOCK_MS = 4 * HOUR_MS;

    private WeatherProvider() {
    }

    /** 一个连续基础天气块；{@code until} 按当日 24:00 截断，因此最后一块可能不足 2 小时。 */
    record WeatherBlock(long start, long until, String weather) {
    }

    /** 夜间流星窗口 [start, until)；每个「夜晚」（20:00–次日 05:00）恰好一个。 */
    record MeteorWindow(long start, long until) {
        long durationMs() {
            return until - start;
        }
    }

    /** 计算某用户在当前时刻的环境快照（纯函数：相同入参恒等）。 */
    public static WorldEnvironment environment(long userId, long nowMs) {
        LocalDate day = Instant.ofEpochMilli(nowMs).atZone(ZONE).toLocalDate();
        long seed = seedFor(day, userId);
        WeatherBlock block = blockAt(day, userId, nowMs);
        String phase = phaseAt(nowMs);
        // 流星窗口独立于基础天气块：可见性只看窗口开始时刻的基础天气（晴朗/多云），
        // 可见后整段窗口（18–25 分钟）都返回 METEOR，weatherUntil 为窗口结束时间
        // （可能晚于当前基础天气块，也可能跨过 24:00）。
        if ("NIGHT".equals(phase)) {
            MeteorWindow window = meteorWindowFor(nightAnchorFor(nowMs), userId);
            if (nowMs >= window.start() && nowMs < window.until() && meteorWindowVisible(window, userId)) {
                return new WorldEnvironment(nowMs, phase, METEOR, window.until(), seed);
            }
        }
        return new WorldEnvironment(nowMs, phase, block.weather(), block.until(), seed);
    }

    /** 昼夜档位；边界与 layers.json 的 phases.bands 一致。 */
    public static String phaseAt(long nowMs) {
        ZonedDateTime time = Instant.ofEpochMilli(nowMs).atZone(ZONE);
        int hour = time.getHour();
        if (hour >= 5 && hour < 7) return "DAWN";
        if (hour >= 7 && hour < 17) return "DAY";
        if (hour >= 17 && hour < 20) return "DUSK";
        return "NIGHT";
    }

    /** 某用户某天的基础天气块序列（连续覆盖 [当日 00:00, 次日 00:00)）；同参恒等。 */
    static List<WeatherBlock> blocksFor(LocalDate day, long userId) {
        long cursor = dayStart(day);
        long end = dayEnd(day);
        String key = seedKey(day, userId);
        List<WeatherBlock> blocks = new ArrayList<>();
        int index = 0;
        while (cursor < end) {
            long hash = hash(key + "|d|" + index);
            long duration = MIN_BLOCK_MS + Math.floorMod(hash, 3L) * HOUR_MS; // 2h / 3h / 4h
            long until = Math.min(cursor + Math.min(duration, MAX_BLOCK_MS), end);
            blocks.add(new WeatherBlock(cursor, until, weatherAt(hash(key + "|w|" + index))));
            cursor = until;
            index++;
        }
        return List.copyOf(blocks);
    }

    /**
     * 某「夜晚」的流星窗口；{@code night} 是夜晚起算日（20:00 所在自然日），
     * 返回的窗口落在 [当日 20:00, 次日 05:00) 内。同参恒等。
     */
    static MeteorWindow meteorWindowFor(LocalDate night, long userId) {
        long nightStart = night.atTime(NIGHT_START_HOUR, 0).atZone(ZONE).toInstant().toEpochMilli();
        long nightEnd = night.plusDays(1).atTime(NIGHT_END_HOUR, 0).atZone(ZONE).toInstant().toEpochMilli();
        String key = "meteor|" + night + "|" + userId;
        long durationMs = METEOR_MIN_DURATION_MS
                + Math.floorMod(hash(key + "|len"), (long) METEOR_DURATION_STEPS) * 60_000L; // 18..25 分钟
        long latestStartOffsetMs = nightEnd - nightStart - durationMs;
        long startOffsetMs = Math.floorMod(hash(key + "|at"), latestStartOffsetMs / METEOR_START_STEP_MS + 1L)
                * METEOR_START_STEP_MS;
        long start = nightStart + startOffsetMs;
        return new MeteorWindow(start, start + durationMs);
    }

    /** 当晚的流星窗口是否可见：只看窗口开始时刻所属自然日的基础天气（CLEAR / CLOUDY）。 */
    private static boolean meteorWindowVisible(MeteorWindow window, long userId) {
        LocalDate startDay = Instant.ofEpochMilli(window.start()).atZone(ZONE).toLocalDate();
        return METEOR_BASE_WEATHERS.contains(blockAt(startDay, userId, window.start()).weather());
    }

    /** 当日天气种子（0..2^31-1，JSON number 安全）。 */
    static long seedFor(LocalDate day, long userId) {
        return hash(seedKey(day, userId)) & 0x7fff_ffffL;
    }

    /** NIGHT 时刻所属「夜晚」的起算日：20:00–24:00 为当日，00:00–05:00 为前一日。 */
    private static LocalDate nightAnchorFor(long nowMs) {
        ZonedDateTime time = Instant.ofEpochMilli(nowMs).atZone(ZONE);
        int hour = time.getHour();
        if (hour >= NIGHT_START_HOUR) return time.toLocalDate();
        if (hour < NIGHT_END_HOUR) return time.toLocalDate().minusDays(1);
        throw new IllegalStateException("NIGHT 档位之外没有流星窗口: " + time);
    }

    private static WeatherBlock blockAt(LocalDate day, long userId, long nowMs) {
        for (WeatherBlock block : blocksFor(day, userId)) {
            if (nowMs >= block.start() && nowMs < block.until()) {
                return block;
            }
        }
        // 理论上不可达：天气块覆盖整个自然日；保底返回，避免接口抛错
        return new WeatherBlock(dayStart(day), dayEnd(day), WEATHERS.get(0));
    }

    private static String seedKey(LocalDate day, long userId) {
        return day + "|" + userId;
    }

    private static long dayStart(LocalDate day) {
        return day.atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    private static long dayEnd(LocalDate day) {
        return day.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    private static String weatherAt(long hash) {
        int bucket = (int) Math.floorMod(hash, 100L);
        int accumulated = 0;
        for (int index = 0; index < WEATHERS.size(); index++) {
            accumulated += WEATHER_WEIGHTS[index];
            if (bucket < accumulated) return WEATHERS.get(index);
        }
        return WEATHERS.get(0);
    }

    /** FNV-1a 64 位哈希；只用于确定性选择，不用于安全用途。 */
    private static long hash(String text) {
        long value = 0xcbf29ce484222325L;
        for (int index = 0; index < text.length(); index++) {
            value ^= text.charAt(index);
            value *= 0x100000001b3L;
        }
        return value;
    }
}
