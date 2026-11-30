package com.pixroom.ai;

import com.pixroom.ai.dto.AiModelListRequest;
import com.pixroom.ai.dto.UserAiSettingRequest;
import com.pixroom.ai.entity.UserAiSetting;
import com.pixroom.ai.mapper.UserAiSettingMapper;
import com.pixroom.ai.vo.AiModelListVO;
import com.pixroom.ai.vo.AiTestVO;
import com.pixroom.ai.vo.UserAiSettingVO;
import com.pixroom.common.config.AiProperties;
import com.pixroom.common.exception.ApiException;
import com.pixroom.common.util.RateLimiter;
import com.pixroom.life.LifeRuntimeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用户自带模型接入：Key 加密落库，接口只回传掩码；按用户构建并缓存客户端。
 * 未配置用户 Key 时回退服务器统一配置，服务器也未配置则进入离线陪伴模式。
 */
@Service
public class UserAiSettingService {

    private static final Logger log = LoggerFactory.getLogger(UserAiSettingService.class);

    public record ResolvedAiClient(AiModelClient client, String source, String model) {
    }

    private final UserAiSettingMapper mapper;
    private final AiKeyCipher cipher;
    private final AiProperties defaults;
    private final AiModelClient defaultClient;
    private final AiModelListingService modelListingService;
    private final RateLimiter rateLimiter;
    private final LifeRuntimeService lifeRuntime;
    private final Map<Long, AiModelClient> cache = new ConcurrentHashMap<>();

    public UserAiSettingService(UserAiSettingMapper mapper, AiKeyCipher cipher, AiProperties defaults,
                                AiModelClient defaultClient, AiModelListingService modelListingService,
                                RateLimiter rateLimiter, LifeRuntimeService lifeRuntime) {
        this.mapper = mapper;
        this.cipher = cipher;
        this.defaults = defaults;
        this.defaultClient = defaultClient;
        this.modelListingService = modelListingService;
        this.rateLimiter = rateLimiter;
        this.lifeRuntime = lifeRuntime;
    }

    public UserAiSettingVO getVO(long userId) {
        UserAiSetting setting = mapper.selectById(userId);
        if (setting == null) {
            return new UserAiSettingVO(false, "ZHIPU", defaults.baseUrl(), defaults.completionsPath(),
                    defaults.model(), "", defaultClient.available() ? "SERVER" : "OFFLINE", null);
        }
        return new UserAiSettingVO(true, setting.getProvider(), setting.getBaseUrl(),
                setting.getCompletionsPath(), setting.getModel(), setting.getApiKeyMask(), "USER",
                setting.getSupportsVision());
    }

    @Transactional
    public UserAiSettingVO save(long userId, UserAiSettingRequest request) {
        rateLimiter.check("ai-setting:" + userId, 20, Duration.ofHours(1));
        String baseUrl = normalizeBaseUrl(request.baseUrl());
        String path = normalizePath(request.completionsPath());
        UserAiSetting existing = mapper.selectById(userId);
        boolean newKey = request.apiKey() != null && !request.apiKey().isBlank();
        if (existing == null && !newKey) {
            throw ApiException.badRequest("请填写 API Key");
        }
        LocalDateTime now = LocalDateTime.now();
        UserAiSetting setting = existing == null ? new UserAiSetting() : existing;
        setting.setUserId(userId);
        setting.setProvider(request.provider());
        setting.setBaseUrl(baseUrl);
        setting.setCompletionsPath(path);
        setting.setModel(request.model().trim());
        setting.setSupportsVision(request.supportsVision());
        if (newKey) {
            String key = request.apiKey().trim();
            setting.setApiKeyCipher(cipher.encrypt(key));
            setting.setApiKeyMask(AiKeyCipher.mask(key));
        }
        setting.setUpdatedAt(now);
        if (existing == null) {
            setting.setCreatedAt(now);
            mapper.insert(setting);
        } else {
            mapper.updateById(setting);
        }
        cache.remove(userId);
        // 配好在线模型后立刻让自主思考生效，不用再等上一轮失败退避。
        lifeRuntime.aiConfigChanged(userId);
        return getVO(userId);
    }

    @Transactional
    public void clear(long userId) {
        mapper.deleteById(userId);
        cache.remove(userId);
        lifeRuntime.aiConfigChanged(userId);
    }

    public ResolvedAiClient resolve(long userId) {
        UserAiSetting setting = mapper.selectById(userId);
        if (setting != null) {
            try {
                AiModelClient client = cache.computeIfAbsent(userId, id -> build(setting));
                if (client.available()) {
                    return new ResolvedAiClient(client, "USER", client.modelName());
                }
            } catch (Exception e) {
                log.warn("用户自定义模型初始化失败 userId={} : {}", userId, e.getMessage());
            }
        }
        if (defaultClient.available()) {
            return new ResolvedAiClient(defaultClient, "SERVER", defaultClient.modelName());
        }
        return new ResolvedAiClient(defaultClient, "OFFLINE", "offline");
    }

    public AiTestVO test(long userId) {
        ResolvedAiClient resolved = resolve(userId);
        if (!resolved.client().available()) {
            return new AiTestVO(false, "还没有可用的模型配置，请先保存 API Key", "offline", 0);
        }
        long start = System.currentTimeMillis();
        try {
            String first = resolved.client()
                    .stream("你是一个连通性测试助手，只回复 OK。", "回复 OK")
                    .timeout(Duration.ofSeconds(20))
                    .blockFirst();
            long latency = System.currentTimeMillis() - start;
            if (first == null || first.isBlank()) {
                return new AiTestVO(false, "模型返回了空内容，请检查模型名称", resolved.model(), latency);
            }
            return new AiTestVO(true, "连接成功，模型已可用", resolved.model(), latency);
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (message.length() > 160) message = message.substring(0, 160);
            return new AiTestVO(false, "连接失败：" + message, resolved.model(),
                    System.currentTimeMillis() - start);
        }
    }

    /**
     * 读取当前 Key（或请求里临时填写的 Key）可用的模型列表。不会保存任何配置。
     * 不传 Key 时优先用已保存的 Key；请求里的服务商/地址与已保存不一致时必须重新填 Key，
     * 避免拿 A 服务商的 Key 去请求 B 服务商。
     */
    public AiModelListVO listModels(long userId, AiModelListRequest request) {
        rateLimiter.check("ai-models:" + userId, 20, Duration.ofHours(1));
        UserAiSetting saved = mapper.selectById(userId);
        String provider = firstNonBlank(request.provider(), saved != null ? saved.getProvider() : "ZHIPU");
        String baseUrl = normalizeBaseUrl(firstNonBlank(request.baseUrl(),
                saved != null ? saved.getBaseUrl() : defaults.baseUrl()));
        String completionsPath = normalizePath(firstNonBlank(request.completionsPath(),
                saved != null ? saved.getCompletionsPath() : defaults.completionsPath()));
        String modelsPath = normalizePath(firstNonBlank(request.modelsPath(),
                ModelCatalog.modelsPath(completionsPath)));
        String key = request.apiKey() == null ? "" : request.apiKey().trim();
        String source;
        if (!key.isEmpty()) {
            source = "USER";
        } else if (saved != null && provider.equals(saved.getProvider())
                && baseUrl.equals(saved.getBaseUrl()) && completionsPath.equals(saved.getCompletionsPath())) {
            key = cipher.decrypt(saved.getApiKeyCipher());
            source = "USER";
        } else if (defaults.usable() && provider.equals("ZHIPU")
                && baseUrl.equals(defaults.baseUrl()) && completionsPath.equals(defaults.completionsPath())) {
            key = defaults.apiKey();
            source = "SERVER";
        } else {
            throw ApiException.badRequest("请先填写这个服务商的 API Key");
        }
        List<ModelCatalog.Model> models = modelListingService.fetch(baseUrl, modelsPath, key);
        return new AiModelListVO(
                models.stream().map(item -> new AiModelListVO.ModelInfo(item.id(), item.vision())).toList(),
                modelsPath, source);
    }

    private static String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private AiModelClient build(UserAiSetting setting) {
        String apiKey = cipher.decrypt(setting.getApiKeyCipher());
        AiProperties properties = new AiProperties(true, setting.getBaseUrl(), setting.getCompletionsPath(),
                apiKey, setting.getModel(), defaults.temperature(), defaults.maxTokens(),
                defaults.dailyLimit(), defaults.timeoutSeconds(), defaults.maxInputChars());
        Boolean vision = setting.getSupportsVision();
        if (vision == null && !ModelCatalog.looksVisionCapable(setting.getModel())) {
            // 名称判断不了时，向服务商确认一次该模型的能力（短超时、失败静默回退）。
            vision = detectVision(setting, apiKey);
        }
        return new SpringAiModelClient(properties, vision);
    }

    /** 从服务商模型列表确认当前模型是否支持图片；读不到返回 null，回退到名称判断。 */
    private Boolean detectVision(UserAiSetting setting, String apiKey) {
        try {
            String modelsPath = ModelCatalog.modelsPath(setting.getCompletionsPath());
            return modelListingService.fetchFast(setting.getBaseUrl(), modelsPath, apiKey).stream()
                    .filter(item -> item.id().equalsIgnoreCase(setting.getModel()))
                    .map(ModelCatalog.Model::vision)
                    .findFirst()
                    .orElse(null);
        } catch (RuntimeException e) {
            log.debug("模型能力探测失败，回退名称判断：{}", e.getClass().getSimpleName());
            return null;
        }
    }

    private String normalizeBaseUrl(String value) {
        String url = value.trim().replaceAll("/+$", "");
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw ApiException.badRequest("接口地址必须以 http:// 或 https:// 开头");
        }
        if (url.length() > 255) {
            throw ApiException.badRequest("接口地址过长");
        }
        return url;
    }

    private String normalizePath(String value) {
        String path = value.trim();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (path.length() > 120) {
            throw ApiException.badRequest("补全路径过长");
        }
        return path;
    }
}
