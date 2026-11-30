package com.pixroom.world;

/**
 * 世界引擎与生活引擎之间的窄接口：世界不需要知道模型或计划的实现。
 * aiManaged=true 时旧规则自主选择器不得与新规划器同时调度同一只宠物。
 */
public interface LifeBridge {

    boolean aiManaged(long userId);

    default boolean sharedActivityRunning(long userId) { return false; }

    void userChanged(long userId, String reason);

    LifeBridge INERT = new LifeBridge() {
        @Override
        public boolean aiManaged(long userId) {
            return false;
        }

        @Override
        public void userChanged(long userId, String reason) {
            // no-op
        }
    };
}
