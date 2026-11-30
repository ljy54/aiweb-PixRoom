package com.pixroom.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 模型目录：解析 OpenAI 兼容的 /models 响应，并从模型名/能力字段推断是否支持图片输入。
 *
 * <p>不同服务商的模型列表结构略有差异（OpenAI 的 data[].id、Ollama /api/tags 的 models[].name），
 * 这里都兼容；读取失败时由 Service 转成可读提示，前端仍可手填模型名。</p>
 */
public final class ModelCatalog {

    /** 常见多模态模型名特征；读不到能力字段时用它给出默认值，用户仍可手动覆盖。 */
    private static final String VISION_PATTERN =
            ".*(vision|vl|glm-4(?:\\.[0-9]+)?v|glm-4v|gpt-4o|gpt-4\\.1|gpt-5|gemini|claude-3|"
                    + "claude-(sonnet|opus|haiku)-4|qwen[^/]*-vl|llava|pixtral|internvl|minicpm-v|"
                    + "deepseek-vl|deepseek[^/]*vision).*";

    private ModelCatalog() {
    }

    public record Model(String id, boolean vision) {
    }

    /**
     * 从补全路径推导模型列表路径：/v4/chat/completions → /v4/models，
     * /v1/chat/completions → /v1/models；无法识别时退回同级的 /models。
     */
    public static String modelsPath(String completionsPath) {
        String path = completionsPath == null ? "" : completionsPath.trim();
        if (path.isEmpty()) {
            return "/models";
        }
        String normalized = path.replaceAll("/+$", "");
        String suffix = "/chat/completions";
        if (normalized.endsWith(suffix)) {
            return normalized.substring(0, normalized.length() - suffix.length()) + "/models";
        }
        int slash = normalized.lastIndexOf('/');
        return slash > 0 ? normalized.substring(0, slash) + "/models" : "/models";
    }

    /** 按模型名粗判图片能力；这是启发式，只用于默认值，允许用户手动覆盖。 */
    public static boolean looksVisionCapable(String modelId) {
        return modelId != null && !modelId.isBlank()
                && modelId.toLowerCase(Locale.ROOT).matches(VISION_PATTERN);
    }

    /** 解析模型列表响应。返回顺序保持服务商顺序，并按 id 去重。 */
    public static List<Model> parse(JsonNode root) {
        if (root == null) {
            return List.of();
        }
        Map<String, Model> byId = new LinkedHashMap<>();
        collect(root.get("data"), byId);
        // Ollama 的 /api/tags 使用 models[].name
        collect(root.get("models"), byId);
        return new ArrayList<>(byId.values());
    }

    private static void collect(JsonNode array, Map<String, Model> out) {
        if (array == null || !array.isArray()) {
            return;
        }
        for (JsonNode item : array) {
            if (item == null) {
                continue;
            }
            if (item.isTextual()) {
                add(item.asText(), null, out);
                continue;
            }
            String id = text(item, "id");
            if (id == null) {
                id = text(item, "name");
            }
            if (id == null) {
                id = text(item, "model");
            }
            if (id == null || id.isBlank()) {
                continue;
            }
            add(id, item, out);
        }
    }

    private static void add(String rawId, JsonNode item, Map<String, Model> out) {
        String id = rawId.trim();
        if (id.isEmpty() || out.containsKey(id)) {
            return;
        }
        out.put(id, new Model(id, looksVisionCapable(id) || declaresVision(item)));
    }

    /** 部分服务商会在列表里额外返回能力信息，优先采信字段声明。 */
    private static boolean declaresVision(JsonNode item) {
        if (item == null) {
            return false;
        }
        for (String field : new String[]{"capabilities", "input_modalities", "modalities"}) {
            JsonNode node = item.get(field);
            if (node == null || !node.isArray()) {
                continue;
            }
            for (JsonNode value : node) {
                String text = value == null ? "" : value.asText("");
                if ("vision".equalsIgnoreCase(text) || "image".equalsIgnoreCase(text)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String text(JsonNode item, String field) {
        JsonNode value = item == null ? null : item.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asText("");
        return text.isBlank() ? null : text;
    }
}
