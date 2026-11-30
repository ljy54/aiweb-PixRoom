package com.pixroom.life;

/** 只读判断当前用户是否存在可用模型；用于避免无模型时让旧规则活动冒充 AI 生活。 */
public interface ModelAvailability {
    boolean available(long userId);
}
