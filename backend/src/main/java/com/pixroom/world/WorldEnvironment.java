package com.pixroom.world;

/**
 * 世界环境快照：服务端时间、昼夜档位与确定性天气。
 *
 * @param serverTime   服务端当前时间（epoch millis，Asia/Shanghai 解释用于昼夜/天气日界）
 * @param phase        昼夜档位：DAWN / DAY / DUSK / NIGHT
 * @param weather      确定性天气：CLEAR / CLOUDY / RAIN / WIND / FOG / SNOW；M2 起夜间可能为 METEOR（18–25 分钟流星窗口）
 * @param weatherUntil 当前天气结束时间（epoch millis）：基础天气块最多到当日 24:00；METEOR 窗口可跨过 24:00
 * @param seed         当日天气种子（0..2^31-1），供前端粒子/闪烁等表现确定性复用
 */
public record WorldEnvironment(
        long serverTime,
        String phase,
        String weather,
        long weatherUntil,
        long seed,
        boolean manual,
        String weatherOverride,
        String phaseOverride
) {
    public static final java.util.Set<String> WEATHERS = java.util.Set.of("AUTO","CLEAR","CLOUDY","RAIN","WIND","FOG","SNOW","METEOR");
    public static final java.util.Set<String> PHASES = java.util.Set.of("AUTO","DAWN","DAY","DUSK","NIGHT");
    public WorldEnvironment(long serverTime,String phase,String weather,long weatherUntil,long seed) {
        this(serverTime,phase,weather,weatherUntil,seed,false,"AUTO","AUTO");
    }
    public WorldEnvironment withOverrides(String selectedWeather,String selectedPhase) {
        String w=selectedWeather!=null&&WEATHERS.contains(selectedWeather)?selectedWeather:"AUTO";
        String p=selectedPhase!=null&&PHASES.contains(selectedPhase)?selectedPhase:"AUTO";
        if("METEOR".equals(w))p="NIGHT";
        return new WorldEnvironment(serverTime,"AUTO".equals(p)?phase:p,"AUTO".equals(w)?weather:w,
                "AUTO".equals(w)?weatherUntil:serverTime+3600000,seed,
                !"AUTO".equals(w)||!"AUTO".equals(p),w,p);
    }
}
