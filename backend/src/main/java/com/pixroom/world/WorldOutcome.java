package com.pixroom.world;

/**
 * 一次真实世界推进的完成/受阻结果。只有 OK 才带真实事件 ID；
 * 计划步骤必须用这个结果回写，不能凭模型文本宣布完成。
 */
public record WorldOutcome(String status, String type, String scene, String activity,
                           Long componentId, Long eventId, String detail) {
    public static WorldOutcome ok(String type, String scene, String activity, Long componentId,
                                  Long eventId, String detail) {
        return new WorldOutcome("OK", type, scene, activity, componentId, eventId, detail);
    }

    public static WorldOutcome blocked(String type, String scene, String activity, String detail) {
        return new WorldOutcome("BLOCKED", type, scene, activity, null, null, detail);
    }
}
