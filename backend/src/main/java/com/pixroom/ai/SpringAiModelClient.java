package com.pixroom.ai;

import com.pixroom.common.config.AiProperties;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 基于 Spring AI 的 OpenAI 兼容客户端。智谱使用自定义 completionsPath（/v4/chat/completions），
 * 因此不使用 starter 自动配置，保证未配置 Key 时应用仍能启动。
 */
public class SpringAiModelClient implements AiModelClient {

    private final AiProperties properties;
    private final Boolean visionOverride;
    private final ChatClient chatClient;

    public SpringAiModelClient(AiProperties properties) {
        this(properties, null);
    }

    /**
     * @param visionOverride 用户显式指定的图片能力；null 时按模型名自动判断。
     */
    public SpringAiModelClient(AiProperties properties, Boolean visionOverride) {
        this.properties = properties;
        this.visionOverride = visionOverride;
        Duration timeout = Duration.ofSeconds(Math.max(1, properties.timeoutSeconds()));
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        RestClient.Builder restClientBuilder = RestClient.builder().requestFactory(requestFactory);
        JdkClientHttpConnector connector = new JdkClientHttpConnector(httpClient);
        connector.setReadTimeout(timeout);
        WebClient.Builder webClientBuilder = WebClient.builder().clientConnector(connector);

        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl(properties.baseUrl())
                .apiKey(properties.apiKey())
                .completionsPath(properties.completionsPath())
                .restClientBuilder(restClientBuilder)
                .webClientBuilder(webClientBuilder)
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(properties.model())
                .temperature(properties.temperature())
                .maxTokens(properties.maxTokens())
                .streamUsage(true)
                .build();
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(options)
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).noBackoff().build())
                .build();
        this.chatClient = ChatClient.create(chatModel);
    }

    @Override
    public boolean available() {
        return properties.usable();
    }

    @Override
    public String modelName() {
        return properties.model();
    }

    @Override
    public Flux<String> stream(String systemPrompt, String userPrompt) {
        return chatClient.prompt().system(systemPrompt).user(userPrompt).stream().content();
    }
    @Override
    public Flux<String> streamWithUsage(String systemPrompt, String userPrompt, java.util.function.Consumer<TokenUsage> sink) {
        return streamWithImage(systemPrompt, userPrompt, null, sink);
    }

    @Override
    public boolean supportsVision() {
        if (visionOverride != null) {
            return visionOverride;
        }
        return ModelCatalog.looksVisionCapable(modelName());
    }

    @Override
    public Flux<String> streamWithImage(String systemPrompt, String userPrompt, Image image,
                                        java.util.function.Consumer<TokenUsage> sink) {
        var prompt = chatClient.prompt().system(systemPrompt);
        if (image == null) prompt.user(userPrompt);
        else prompt.user(user -> user.text(userPrompt).media(org.springframework.util.MimeTypeUtils.parseMimeType(image.mime()),
                new org.springframework.core.io.ByteArrayResource(image.bytes())));
        return prompt.stream().chatResponse()
                .map(response -> {
                    var usage=response.getMetadata().getUsage();
                    if (usage != null && usage.getTotalTokens() != null && usage.getTotalTokens()>0)
                        sink.accept(new TokenUsage(usage.getPromptTokens(),usage.getCompletionTokens()));
                    return response.getResult()==null || response.getResult().getOutput().getText()==null
                            ? "" : response.getResult().getOutput().getText();
                });
    }
}
