package com.pixroom.ai.vo;

/**
 * 用户 AI 设置。supportsVision 为用户显式覆盖值（null 表示自动判断）；
 * 实际图片能力由 /api/ai/status 的 supportsVision 返回，避免设置页读取时额外探测网络。
 */
public record UserAiSettingVO(
        boolean configured,
        String provider,
        String baseUrl,
        String completionsPath,
        String model,
        String maskedKey,
        String source,
        Boolean supportsVision
) {
}
