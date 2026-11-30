package com.pixroom.ai;

import reactor.core.publisher.Flux;

public class NoopModelClient implements AiModelClient {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public String modelName() {
        return "offline";
    }

    @Override
    public Flux<String> stream(String systemPrompt, String userPrompt) {
        return Flux.empty();
    }
}
