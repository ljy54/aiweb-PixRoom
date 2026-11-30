package com.pixroom.life;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 调度独立于页面，也独立于 AI 规划开关：即使 app.life.enabled=false，
 * 仍由调度器按旧规则推进世界；关闭 AI 规划不等于冻结旅行/活动。
 */
@Configuration
@EnableScheduling
public class LifeConfiguration {
}
