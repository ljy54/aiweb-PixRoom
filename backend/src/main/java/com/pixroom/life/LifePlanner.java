package com.pixroom.life;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.ai.AiModelClient;
import com.pixroom.ai.UserAiSettingService;
import com.pixroom.pet.MemorySources;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * 一次规划调用完成“念头 + 目标 + 有限步骤”，避免分别调用后出现“嘴里想回家，行动却看海”。
 * 模型调用不在世界行锁事务内；失败不回退随机活动或模板心声。
 */
@Component
public class LifePlanner {

    private static final Logger log = LoggerFactory.getLogger(LifePlanner.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    public static final String PROMPT_VERSION = "xiaojing-v1-plan-v1";

    public enum Status {SUCCEEDED, NON_JSON, EMPTY, TIMEOUT, UNAVAILABLE, LIMIT, FAILED, STALE}

    public record Outcome(Status status, JsonNode json, String model, int latencyMs,
                          String failureCode, String responseSummary) {
        public boolean ok() {
            return status == Status.SUCCEEDED && json != null;
        }
    }

    private final LifeRepository repository;
    private final UserAiSettingService userAiSettingService;
    private final LifeProperties properties;
    private final MemorySources sources;
    public LifePlanner(LifeRepository repository, UserAiSettingService userAiSettingService,
                       LifeProperties properties, MemorySources sources) {
        this.repository = repository;
        this.userAiSettingService = userAiSettingService;
        this.properties = properties;
        this.sources = sources;
    }

    /**
     * 每日规划额度由调用方按用户当前活跃度档位传入；规划器只做一次模型调用和落运行记录。
     */
    public Outcome plan(long userId, LifeContextBuilder.BuiltContext context, int dailyPlanningLimit) {
        long now = System.currentTimeMillis();
        UserAiSettingService.ResolvedAiClient resolved = userAiSettingService.resolve(userId);
        AiModelClient client = resolved.client();
        if (!client.available() || "OFFLINE".equals(resolved.source())) {
            repository.insertAiRun(userId, "PLAN", triggerKey(context), "offline", "FAILED",
                    PROMPT_VERSION, 0, "UNAVAILABLE", null, now);
            return new Outcome(Status.UNAVAILABLE, null, "offline", 0, "UNAVAILABLE", null);
        }
        LocalDate today = LocalDate.now(ZONE);
        long dayStart = today.atStartOfDay(ZONE).toInstant().toEpochMilli();
        long dayEnd = today.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
        if (repository.countRunsToday(userId, dayStart, dayEnd) >= dailyPlanningLimit) {
            repository.insertAiRun(userId, "PLAN", triggerKey(context), resolved.model(), "FAILED",
                    PROMPT_VERSION, 0, "LIMIT", null, now);
            return new Outcome(Status.LIMIT, null, resolved.model(), 0, "LIMIT", null);
        }

        long start = System.currentTimeMillis();
        if (!sources.allowed(userId, context.sources())) {
            return new Outcome(Status.STALE, null, resolved.model(), 0, "SOURCE_CHANGED", null);
        }
        String raw;
        var usage = new java.util.concurrent.atomic.AtomicReference<AiModelClient.TokenUsage>();
        try {
            Flux<String> stream = client.streamWithUsage(context.planningPrompt(),
                            "现在轮到你决定下一刻。只输出 JSON，不要解释。", usage::set);
            // 对整轮调用限时，不能被持续返回小片段的模型无限续期。
            List<String> chunks = stream.collectList()
                    .block(Duration.ofSeconds(properties.plannerTimeoutSeconds()));
            raw = chunks == null ? "" : String.join("", chunks);
        } catch (Exception e) {
            int latency = (int) (System.currentTimeMillis() - start);
            String code = e.getClass().getSimpleName().toUpperCase();
            if (code.length() > 28) code = code.substring(0, 28);
            log.warn("自主规划调用失败 userId={} : {}", userId, e.getMessage());
            repository.insertAiRun(userId, "PLAN", triggerKey(context), resolved.model(), "FAILED",
                    PROMPT_VERSION, latency, code, null, now);
            return new Outcome(Status.TIMEOUT, null, resolved.model(), latency, code, null);
        } finally {
            repository.recordUsage(userId, "PLAN", usage.get());
        }
        int latency = (int) (System.currentTimeMillis() - start);
        String summary = raw == null ? "" : raw.replaceAll("\\s+", " ").trim();
        if (summary.length() > 200) summary = summary.substring(0, 200);
        if (raw == null || raw.isBlank()) {
            repository.insertAiRun(userId, "PLAN", triggerKey(context), resolved.model(), "FAILED",
                    PROMPT_VERSION, latency, "EMPTY", summary, now);
            return new Outcome(Status.EMPTY, null, resolved.model(), latency, "EMPTY", summary);
        }
        try {
            JsonNode node = extractJson(raw);
            if (node == null || !node.isObject()) {
                log.warn("规划输出不是 JSON userId={} summary={}", userId, summary);
                repository.insertAiRun(userId, "PLAN", triggerKey(context), resolved.model(), "FAILED",
                        PROMPT_VERSION, latency, "NON_JSON", summary, now);
                return new Outcome(Status.NON_JSON, null, resolved.model(), latency, "NON_JSON", summary);
            }
            repository.insertAiRun(userId, "PLAN", triggerKey(context), resolved.model(), "SUCCEEDED",
                    PROMPT_VERSION, latency, null, summary, now);
            return new Outcome(Status.SUCCEEDED, node, resolved.model(), latency, null, summary);
        } catch (Exception e) {
            log.warn("规划输出解析失败 userId={} : {} summary={}", userId, e.getMessage(), summary);
            repository.insertAiRun(userId, "PLAN", triggerKey(context), resolved.model(), "FAILED",
                    PROMPT_VERSION, latency, "NON_JSON", summary, now);
            return new Outcome(Status.NON_JSON, null, resolved.model(), latency, "NON_JSON", summary);
        }
    }


    /** 只接受一个完整 JSON 对象；允许 ```json 围栏和前后空白，拒绝夹带解释文本。 */
    static JsonNode extractJson(String raw) throws Exception {
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstLine = text.indexOf('\n');
            if (firstLine < 0) return null;
            text = text.substring(firstLine + 1).trim();
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3).trim();
            }
        }
        int start = text.indexOf('{');
        if (start < 0) return null;
        if (start > 0 && !text.substring(0, start).isBlank()) return null;
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        int end = -1;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    end = i;
                    break;
                }
            }
        }
        if (end < 0) return null;
        String candidate = text.substring(start, end + 1);
        if (!text.substring(end + 1).trim().isEmpty()) return null;
        if (candidate.length() > 8_000) return null;
        return new ObjectMapper().readTree(candidate);
    }

    private static String triggerKey(LifeContextBuilder.BuiltContext context) {
        String request = context.userRequest() == null ? "" : context.userRequest().trim();
        if (request.length() > 40) request = request.substring(0, 40);
        return (request.isEmpty() ? "AUTO" : "USER") + ":" + context.contextRevision();
    }
}
