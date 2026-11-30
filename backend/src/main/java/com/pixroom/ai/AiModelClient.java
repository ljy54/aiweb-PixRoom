package com.pixroom.ai;

import reactor.core.publisher.Flux;

/**
 * 模型客户端抽象：便于在未配置 Key 时切换到本地规则回复，也便于测试注入假实现。
 */
public interface AiModelClient {

    boolean available();

    String modelName();

    Flux<String> stream(String systemPrompt, String userPrompt);
    record TokenUsage(Integer input, Integer output) {}
    default Flux<String> streamWithUsage(String systemPrompt, String userPrompt, java.util.function.Consumer<TokenUsage> usage) {
        return stream(systemPrompt, userPrompt);
    }

    default boolean supportsVision() {
        return false;
    }

    record Image(byte[] bytes, String mime) {}

    default Flux<String> streamWithImage(String systemPrompt, String userPrompt, Image image,
                                         java.util.function.Consumer<TokenUsage> usage) {
        return streamWithUsage(systemPrompt, userPrompt, usage);
    }
}
