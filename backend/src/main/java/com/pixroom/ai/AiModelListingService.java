package com.pixroom.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.exception.ApiException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;
import java.util.List;

/**
 * 读取 OpenAI 兼容服务商的 /models 列表。Key 在服务端使用，不回传前端、不写日志。
 */
@Service
public class AiModelListingService {

    private final ObjectMapper json;
    private final RestClient http;
    /** 建客户端时探测能力用：不想让一次模型列表请求拖慢首次对话，超时更短。 */
    private final RestClient probeHttp;

    public AiModelListingService(ObjectMapper json) {
        this.json = json;
        this.http = client(5, 12);
        this.probeHttp = client(2, 4);
    }

    private static RestClient client(int connectSeconds, int readSeconds) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(connectSeconds));
        factory.setReadTimeout(Duration.ofSeconds(readSeconds));
        return RestClient.builder().requestFactory(factory).build();
    }

    /** 用户点「自动识别模型」时使用，允许稍长的等待。 */
    public List<ModelCatalog.Model> fetch(String baseUrl, String modelsPath, String apiKey) {
        return fetch(http, baseUrl, modelsPath, apiKey);
    }

    /** 解析模型能力时使用；失败/超时由调用方回退到名称启发式。 */
    public List<ModelCatalog.Model> fetchFast(String baseUrl, String modelsPath, String apiKey) {
        return fetch(probeHttp, baseUrl, modelsPath, apiKey);
    }

    private List<ModelCatalog.Model> fetch(RestClient client, String baseUrl, String modelsPath, String apiKey) {
        String url = join(baseUrl, modelsPath);
        try {
            return client.get().uri(url)
                    .headers(headers -> {
                        if (apiKey != null && !apiKey.isBlank()) {
                            headers.setBearerAuth(apiKey);
                        }
                        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
                    })
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 401 || status == 403) {
                            throw ApiException.badRequest("Key 无效或没有权限读取模型列表");
                        }
                        if (status == 404) {
                            throw ApiException.badRequest("该服务商不支持模型列表接口，可以手动填写模型名称");
                        }
                        if (status == 429) {
                            throw ApiException.tooManyRequests("服务商限流了，请稍后再试");
                        }
                        if (status < 200 || status >= 300) {
                            throw new ApiException(50201, 502, "读取模型列表失败（HTTP " + status + "）");
                        }
                        byte[] body = response.getBody().readAllBytes();
                        return ModelCatalog.parse(json.readTree(body));
                    });
        } catch (RestClientException e) {
            throw new ApiException(50201, 502, "读取模型列表失败，请检查接口地址或网络");
        }
    }

    private static String join(String baseUrl, String path) {
        String base = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        String suffix = path == null || path.isBlank() ? "/models" : path.trim();
        if (!suffix.startsWith("/")) {
            suffix = "/" + suffix;
        }
        // 用户可能把版本段也写进 Base URL（如 https://x/v1），避免拼成 /v1/v1/models。
        String first = suffix.substring(1);
        int slash = first.indexOf('/');
        first = slash < 0 ? first : first.substring(0, slash);
        if (!first.isEmpty() && base.endsWith("/" + first)) {
            suffix = suffix.substring(first.length() + 1);
            if (suffix.isEmpty()) {
                suffix = "/models";
            }
        }
        return base + suffix;
    }
}
