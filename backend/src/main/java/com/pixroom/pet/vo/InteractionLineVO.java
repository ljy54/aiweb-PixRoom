package com.pixroom.pet.vo;

/**
 * AI 首次互动台词。line 为 null 时前端回退模板；source 用于调试/报告。
 */
public record InteractionLineVO(String line, String source) {
}
