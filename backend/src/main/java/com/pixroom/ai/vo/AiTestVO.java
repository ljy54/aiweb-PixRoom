package com.pixroom.ai.vo;

public record AiTestVO(boolean ok, String message, String model, long latencyMs) {
}
