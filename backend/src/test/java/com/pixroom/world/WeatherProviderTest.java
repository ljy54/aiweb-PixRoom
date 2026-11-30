package com.pixroom.world;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeatherProviderTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long HOUR_MS = 3_600_000L;
    private static final long MINUTE_MS = 60_000L;

    private static long at(String iso) {
        return OffsetDateTime.parse(iso).toInstant().toEpochMilli();
    }

    private static LocalDate dateAt(long instant) {
        return Instant.ofEpochMilli(instant).atZone(ZONE).toLocalDate();
    }

    /** 夜晚起算日 20:00 的时刻。 */
    private static long nightStart(LocalDate night) {
        return night.atTime(20, 0).atZone(ZONE).toInstant().toEpochMilli();
    }

    /** 夜晚结束（次日 05:00）的时刻。 */
    private static long nightEnd(LocalDate night) {
        return night.plusDays(1).atTime(5, 0).atZone(ZONE).toInstant().toEpochMilli();
    }

    private static long midnightAfter(LocalDate night) {
        return night.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    /** 夜晚起算日：20:00–24:00 属当日，00:00–05:00 属前一日。 */
    private static LocalDate nightAnchorAt(long instant) {
        LocalDate day = dateAt(instant);
        return Instant.ofEpochMilli(instant).atZone(ZONE).getHour() >= 20 ? day : day.minusDays(1);
    }

    private static WeatherProvider.WeatherBlock baseBlockAt(long instant, long userId) {
        for (WeatherProvider.WeatherBlock block : WeatherProvider.blocksFor(dateAt(instant), userId)) {
            if (instant >= block.start() && instant < block.until()) {
                return block;
            }
        }
        throw new AssertionError("instant not covered by base blocks: " + instant);
    }

    private static boolean meteorFriendlyBase(long instant, long userId) {
        return List.of("CLEAR", "CLOUDY").contains(baseBlockAt(instant, userId).weather());
    }

    @Test
    void sameUserSameDayIsReproducible() {
        long now = at("2026-11-05T20:22:00+08:00");
        WorldEnvironment first = WeatherProvider.environment(7, now);
        WorldEnvironment second = WeatherProvider.environment(7, now);
        assertThat(second).isEqualTo(first);
        assertThat(first.serverTime()).isEqualTo(now);
        assertThat(first.phase()).isIn(WeatherProvider.PHASES);
        assertThat(first.weather()).isIn(WeatherProvider.WEATHERS);
        assertThat(first.seed()).isBetween(0L, (long) Integer.MAX_VALUE);

        // 同一天内（同一块/同一窗口）重复计算稳定；换日后种子变化
        assertThat(WeatherProvider.environment(7, now + 30 * 60_000L).seed()).isEqualTo(first.seed());
        assertThat(WeatherProvider.environment(7, now + 86_400_000L).seed()).isNotEqualTo(first.seed());
    }

    @Test
    void sameMomentDifferentUsersGetDifferentSeeds() {
        long now = at("2026-11-05T20:22:00+08:00");
        assertThat(WeatherProvider.environment(7, now).seed())
                .isNotEqualTo(WeatherProvider.environment(8, now).seed());
    }

    @Test
    void weatherAndUntilStayInsideTheCurrentDayOrMeteorNightWindow() {
        for (String iso : List.of(
                "2026-11-05T00:00:00+08:00",
                "2026-11-05T06:59:00+08:00",
                "2026-11-05T09:30:00+08:00",
                "2026-11-05T20:22:00+08:00",
                "2026-11-05T23:59:00+08:00")) {
            long now = at(iso);
            WorldEnvironment env = WeatherProvider.environment(42, now);
            LocalDate day = dateAt(now);
            long dayEnd = day.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
            assertThat(env.weather()).isIn(WeatherProvider.WEATHERS);
            assertThat(env.weatherUntil()).isGreaterThan(now);
            assertThat(env.weatherUntil() - now).isLessThanOrEqualTo(4 * HOUR_MS);
            if (WeatherProvider.METEOR.equals(env.weather())) {
                // METEOR 窗口可跨 24:00，但不会越过所属夜晚的 05:00
                assertThat(env.phase()).isEqualTo("NIGHT");
                assertThat(env.weatherUntil()).isLessThanOrEqualTo(nightEnd(nightAnchorAt(now)));
                assertThat(env.weatherUntil() - now).isLessThanOrEqualTo(25 * MINUTE_MS);
            } else {
                assertThat(env.weatherUntil()).isLessThanOrEqualTo(dayEnd);
            }
        }
    }

    @Test
    void dayIsCoveredByContiguousTwoToFourHourBlocks() {
        LocalDate day = LocalDate.of(2026, 11, 5);
        List<WeatherProvider.WeatherBlock> blocks = WeatherProvider.blocksFor(day, 7);
        long dayStart = day.atStartOfDay(ZONE).toInstant().toEpochMilli();
        long dayEnd = day.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();

        assertThat(blocks).isNotEmpty();
        assertThat(blocks.get(0).start()).isEqualTo(dayStart);
        assertThat(blocks.get(blocks.size() - 1).until()).isEqualTo(dayEnd);
        for (int index = 0; index < blocks.size(); index++) {
            WeatherProvider.WeatherBlock block = blocks.get(index);
            long duration = block.until() - block.start();
            assertThat(block.until()).isGreaterThan(block.start());
            assertThat(duration).isLessThanOrEqualTo(4 * HOUR_MS);
            assertThat(block.weather()).isIn(WeatherProvider.WEATHERS);
            if (index < blocks.size() - 1) {
                assertThat(block.until()).isEqualTo(blocks.get(index + 1).start());
                assertThat(duration).isGreaterThanOrEqualTo(2 * HOUR_MS);
            }
        }
        // 可复现；换用户/换日得到不同序列
        assertThat(WeatherProvider.blocksFor(day, 7)).isEqualTo(blocks);
        assertThat(WeatherProvider.blocksFor(day, 8)).isNotEqualTo(blocks);
        assertThat(WeatherProvider.blocksFor(day.plusDays(1), 7)).isNotEqualTo(blocks);
    }

    @Test
    void phaseBandsMatchLayersContract() {
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T04:59:00+08:00"))).isEqualTo("NIGHT");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T05:00:00+08:00"))).isEqualTo("DAWN");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T06:59:00+08:00"))).isEqualTo("DAWN");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T07:00:00+08:00"))).isEqualTo("DAY");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T16:59:00+08:00"))).isEqualTo("DAY");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T17:00:00+08:00"))).isEqualTo("DUSK");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T19:59:00+08:00"))).isEqualTo("DUSK");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T20:00:00+08:00"))).isEqualTo("NIGHT");
        assertThat(WeatherProvider.phaseAt(at("2026-11-05T23:59:00+08:00"))).isEqualTo("NIGHT");
        assertThat(WeatherProvider.PHASES).containsExactly("DAWN", "DAY", "DUSK", "NIGHT");
    }

    @Test
    void baseBlocksNeverContainMeteor() {
        assertThat(WeatherProvider.WEATHERS).contains(WeatherProvider.METEOR);
        for (int offset = 0; offset < 60; offset++) {
            LocalDate day = LocalDate.of(2026, 11, 1).plusDays(offset);
            for (long user = 1; user <= 3; user++) {
                for (WeatherProvider.WeatherBlock block : WeatherProvider.blocksFor(day, user)) {
                    assertThat(block.weather())
                            .isIn("CLEAR", "CLOUDY", "RAIN", "WIND", "FOG", "SNOW")
                            .isNotEqualTo(WeatherProvider.METEOR);
                }
            }
        }
    }

    @Test
    void meteorWindowsAreNightScopedDeterministicAndOnePerNight() {
        for (int offset = 0; offset < 30; offset++) {
            LocalDate night = LocalDate.of(2026, 11, 1).plusDays(offset);
            for (long user = 1; user <= 5; user++) {
                WeatherProvider.MeteorWindow window = WeatherProvider.meteorWindowFor(night, user);
                assertThat(window.durationMs()).isBetween(18 * MINUTE_MS, 25 * MINUTE_MS);
                assertThat(window.start()).isGreaterThanOrEqualTo(nightStart(night));
                assertThat(window.until()).isLessThanOrEqualTo(nightEnd(night));
                // 同参恒等
                assertThat(WeatherProvider.meteorWindowFor(night, user)).isEqualTo(window);
            }
            // 换用户/换日不同
            WeatherProvider.MeteorWindow first = WeatherProvider.meteorWindowFor(night, 1);
            assertThat(WeatherProvider.meteorWindowFor(night, 2)).isNotEqualTo(first);
            assertThat(WeatherProvider.meteorWindowFor(night.plusDays(1), 1)).isNotEqualTo(first);
        }
    }

    @Test
    void meteorOnlyAppearsDuringNightInsideItsDeterministicWindow() {
        int meteorSamples = 0;
        long start = at("2026-11-01T00:00:00+08:00");
        long end = at("2026-11-11T00:00:00+08:00");
        for (long user = 1; user <= 3; user++) {
            for (long now = start; now < end; now += MINUTE_MS) {
                WorldEnvironment env = WeatherProvider.environment(user, now);
                assertThat(env.weather()).isIn(WeatherProvider.WEATHERS);
                if (!WeatherProvider.METEOR.equals(env.weather())) {
                    continue;
                }
                meteorSamples++;
                assertThat(env.phase()).isEqualTo("NIGHT");
                WeatherProvider.MeteorWindow window = WeatherProvider.meteorWindowFor(nightAnchorAt(now), user);
                assertThat(now).isBetween(window.start(), window.until() - 1);
                assertThat(env.weatherUntil()).isGreaterThan(now);
                assertThat(env.weatherUntil()).isEqualTo(window.until());
                // METEOR 只在「窗口开始时刻」基础天气为晴/多云时可见
                assertThat(meteorFriendlyBase(window.start(), user)).isTrue();
            }
        }
        assertThat(meteorSamples).isPositive();
    }

    @Test
    void daytimeNeverShowsMeteor() {
        int checked = 0;
        long start = at("2026-11-01T00:00:00+08:00");
        long end = at("2026-11-08T00:00:00+08:00");
        for (long user = 1; user <= 3; user++) {
            for (long now = start; now < end; now += 7 * MINUTE_MS) {
                WorldEnvironment env = WeatherProvider.environment(user, now);
                if ("NIGHT".equals(env.phase())) {
                    continue;
                }
                checked++;
                assertThat(env.weather()).isNotEqualTo(WeatherProvider.METEOR);
                assertThat(env.weather()).isIn(WeatherProvider.WEATHERS);
            }
        }
        assertThat(checked).isPositive();
    }

    @Test
    void meteorWindowReplacesBaseWeatherExactlyWithWindowEnd() {
        WeatherProvider.MeteorWindow candidate = null;
        long candidateUser = -1;
        for (int offset = 0; offset < 60 && candidate == null; offset++) {
            LocalDate night = LocalDate.of(2026, 11, 1).plusDays(offset);
            for (long user = 7; user <= 16; user++) {
                WeatherProvider.MeteorWindow window = WeatherProvider.meteorWindowFor(night, user);
                // 取窗口开始时刻基础天气允许流星叠加的样本
                if (meteorFriendlyBase(window.start(), user)) {
                    candidate = window;
                    candidateUser = user;
                    break;
                }
            }
        }
        assertThat(candidate).as("应存在基础天气为晴/多云的流星窗口样本").isNotNull();
        long user = candidateUser;

        // 窗口内：weather=METEOR，weatherUntil=窗口结束（而非基础天气块结束）
        WorldEnvironment insideStart = WeatherProvider.environment(user, candidate.start());
        assertThat(insideStart.phase()).isEqualTo("NIGHT");
        assertThat(insideStart.weather()).isEqualTo(WeatherProvider.METEOR);
        assertThat(insideStart.weatherUntil()).isEqualTo(candidate.until());
        assertThat(WeatherProvider.environment(user, candidate.start())).isEqualTo(insideStart);

        WorldEnvironment insideEnd = WeatherProvider.environment(user, candidate.until() - 1);
        assertThat(insideEnd.weather()).isEqualTo(WeatherProvider.METEOR);
        assertThat(insideEnd.weatherUntil()).isEqualTo(candidate.until());

        // 窗口开始前：仍是基础天气块
        WeatherProvider.WeatherBlock beforeBlock = baseBlockAt(candidate.start() - 1, user);
        WorldEnvironment before = WeatherProvider.environment(user, candidate.start() - 1);
        assertThat(before.weather()).isNotEqualTo(WeatherProvider.METEOR);
        assertThat(before.weather()).isEqualTo(beforeBlock.weather());
        assertThat(before.weatherUntil()).isEqualTo(beforeBlock.until());

        // 窗口结束后：回到基础天气块
        WeatherProvider.WeatherBlock afterBlock = baseBlockAt(candidate.until(), user);
        WorldEnvironment after = WeatherProvider.environment(user, candidate.until());
        assertThat(after.weather()).isNotEqualTo(WeatherProvider.METEOR);
        assertThat(after.weather()).isEqualTo(afterBlock.weather());
        assertThat(after.weatherUntil()).isEqualTo(afterBlock.until());
    }

    @Test
    void meteorWindowCanCrossMidnightAndKeepsPreviousNightAnchor() {
        LocalDate candidateNight = null;
        WeatherProvider.MeteorWindow candidate = null;
        long candidateUser = -1;
        long probe = -1;
        for (int offset = 0; offset < 120 && candidate == null; offset++) {
            LocalDate night = LocalDate.of(2026, 11, 1).plusDays(offset);
            long midnight = midnightAfter(night);
            for (long user = 7; user <= 16; user++) {
                WeatherProvider.MeteorWindow window = WeatherProvider.meteorWindowFor(night, user);
                if (window.start() >= midnight || window.until() <= midnight) {
                    continue;
                }
                long afterMidnight = Math.min(window.until() - 1, midnight + 2 * MINUTE_MS);
                if (meteorFriendlyBase(window.start(), user)) {
                    candidateNight = night;
                    candidate = window;
                    candidateUser = user;
                    probe = afterMidnight;
                    break;
                }
            }
        }
        assertThat(candidate).as("应存在跨 24:00 的流星窗口样本").isNotNull();
        long user = candidateUser;
        long midnight = midnightAfter(candidateNight);

        // 跨日后半段仍属于「前一晚」的同一个窗口：同一个 weatherUntil
        assertThat(candidate.start()).isLessThan(midnight);
        assertThat(candidate.until()).isGreaterThan(midnight);
        assertThat(nightAnchorAt(midnight - 1)).isEqualTo(candidateNight);
        assertThat(nightAnchorAt(probe)).isEqualTo(candidateNight);

        WorldEnvironment beforeMidnight = WeatherProvider.environment(user, midnight - 1);
        assertThat(beforeMidnight.phase()).isEqualTo("NIGHT");
        assertThat(beforeMidnight.weather()).isEqualTo(WeatherProvider.METEOR);
        assertThat(beforeMidnight.weatherUntil()).isEqualTo(candidate.until());

        WorldEnvironment afterMidnight = WeatherProvider.environment(user, probe);
        assertThat(afterMidnight.phase()).isEqualTo("NIGHT");
        assertThat(afterMidnight.weather()).isEqualTo(WeatherProvider.METEOR);
        assertThat(afterMidnight.weatherUntil()).isEqualTo(candidate.until());
    }

    @Test
    void meteorWindowIsFullyVisibleOnlyWhenStartWeatherIsClearOrCloudy() {
        int visibleWindows = 0;
        int hiddenWindows = 0;
        for (int offset = 0; offset < 60; offset++) {
            LocalDate night = LocalDate.of(2026, 11, 1).plusDays(offset);
            for (long user = 7; user <= 12; user++) {
                WeatherProvider.MeteorWindow window = WeatherProvider.meteorWindowFor(night, user);
                boolean visible = meteorFriendlyBase(window.start(), user);
                long[] samples = {
                        window.start(),
                        window.start() + MINUTE_MS,
                        (window.start() + window.until()) / 2,
                        window.until() - 1
                };
                for (long sample : samples) {
                    WorldEnvironment env = WeatherProvider.environment(user, sample);
                    assertThat(env.phase()).isEqualTo("NIGHT");
                    if (visible) {
                        // 可见后整段窗口都返回 METEOR，weatherUntil 恒为窗口结束
                        assertThat(env.weather()).isEqualTo(WeatherProvider.METEOR);
                        assertThat(env.weatherUntil()).isEqualTo(window.until());
                    } else {
                        // 窗口开始时刻基础天气不允许：整段窗口都保持基础天气块
                        assertThat(env.weather()).isNotEqualTo(WeatherProvider.METEOR);
                        assertThat(env.weather()).isEqualTo(baseBlockAt(sample, user).weather());
                        assertThat(env.weatherUntil()).isEqualTo(baseBlockAt(sample, user).until());
                    }
                }
                if (visible) {
                    visibleWindows++;
                } else {
                    hiddenWindows++;
                }
            }
        }
        assertThat(visibleWindows).isPositive();
        assertThat(hiddenWindows).isPositive();
    }

    @Test
    void meteorRunMatchesTheWholeWindowExactly() {
        LocalDate candidateNight = null;
        WeatherProvider.MeteorWindow candidate = null;
        long candidateUser = -1;
        for (int offset = 0; offset < 60 && candidate == null; offset++) {
            LocalDate night = LocalDate.of(2026, 11, 1).plusDays(offset);
            for (long user = 7; user <= 16; user++) {
                WeatherProvider.MeteorWindow window = WeatherProvider.meteorWindowFor(night, user);
                if (meteorFriendlyBase(window.start(), user)) {
                    candidateNight = night;
                    candidate = window;
                    candidateUser = user;
                    break;
                }
            }
        }
        assertThat(candidate).as("应存在可见的流星窗口样本").isNotNull();
        long user = candidateUser;

        // 边界精确：窗口外是基础天气，[start, until) 内恒为 METEOR
        assertThat(WeatherProvider.environment(user, candidate.start() - 1).weather())
                .isNotEqualTo(WeatherProvider.METEOR);
        assertThat(WeatherProvider.environment(user, candidate.start()).weather())
                .isEqualTo(WeatherProvider.METEOR);
        assertThat(WeatherProvider.environment(user, candidate.start() + 1).weather())
                .isEqualTo(WeatherProvider.METEOR);
        assertThat(WeatherProvider.environment(user, candidate.until() - 1).weather())
                .isEqualTo(WeatherProvider.METEOR);
        assertThat(WeatherProvider.environment(user, candidate.until()).weather())
                .isNotEqualTo(WeatherProvider.METEOR);

        // 整夜逐分钟扫描：METEOR 恰好等于该窗口（无第二窗口、无碎片、时长 18–25 分钟）
        long nightStart = nightStart(candidateNight);
        long nightEnd = nightEnd(candidateNight);
        int runs = 0;
        boolean inRun = false;
        for (long now = nightStart; now < nightEnd; now += MINUTE_MS) {
            boolean meteor = WeatherProvider.METEOR.equals(WeatherProvider.environment(user, now).weather());
            assertThat(meteor)
                    .as("t=" + Instant.ofEpochMilli(now).atZone(ZONE))
                    .isEqualTo(now >= candidate.start() && now < candidate.until());
            if (meteor && !inRun) {
                runs++;
            }
            inRun = meteor;
        }
        assertThat(runs).isEqualTo(1);
        assertThat(candidate.durationMs()).isBetween(18 * MINUTE_MS, 25 * MINUTE_MS);
    }
}
