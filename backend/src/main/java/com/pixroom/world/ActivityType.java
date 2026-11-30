package com.pixroom.world;
import java.util.*;
import java.util.stream.Collectors;
public enum ActivityType {
 EXPLORE("在房间里探索",45000,Set.of("HOME")),
 READ("安静读书",45000,Set.of("HOME","GARDEN")),
 REST("歇一会儿",45000,Set.of("HOME","GARDEN","BEACH")),
 LOOK_PLANTS("看看花草",45000,Set.of("GARDEN")),
 WATCH_WAVES("听海看浪",45000,Set.of("BEACH")),
 COLLECT_SHELL("寻找贝壳",45000,Set.of("BEACH")),
 STARGAZE("抬头看星星",45000,Set.of("GARDEN")),
 LOOK_UP("抬头看看",2500,Set.of("HOME")),
 MOVE("慢慢走走",100,Set.of("HOME","GARDEN","BEACH")),
 SEAT("坐一会儿",4000,Set.of("HOME","GARDEN")),
 SIT_SWING("轻荡秋千",4000,Set.of("GARDEN")),
 TOUCH_WATER("摸摸海水",3000,Set.of("BEACH")),
 TOGGLE_LAMP("拨亮台灯",2000,Set.of("HOME")),
 WATCH("静静看看",4000,Set.of("HOME","GARDEN","BEACH")),
 SLEEP("安静睡觉",45000,Set.of("HOME"));
 public final String label; public final long durationMs; public final Set<String> scenes;
 ActivityType(String label,long durationMs,Set<String> scenes){this.label=label;this.durationMs=durationMs;this.scenes=scenes;}
 public static ActivityType find(String type){try{return valueOf(type);}catch(Exception e){return null;}}
 public static Map<String,String> labels(){return Arrays.stream(values()).collect(Collectors.toUnmodifiableMap(Enum::name,a->a.label));}
 public static Set<String> activities(){return Arrays.stream(values()).filter(a->a!=MOVE).map(Enum::name).collect(Collectors.toUnmodifiableSet());}
}
