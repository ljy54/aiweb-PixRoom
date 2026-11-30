package com.pixroom.life;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 模型输出的第二道闸门：schema、引用归属、当前世界可执行性分别校验。
 * 任何未知字段、未知动作、越权 ID、伪造场景或不可达目标都必须被拒绝，不能“尽量理解”。
 */
@Component
public class PlanValidator {

    public record PlannedStep(String type, String scene, String activity, String targetPlacementId,
                              Integer waitSeconds) {
    }

    public record ValidatedPlan(String thoughtText, String thoughtKind, List<Long> evidenceEventIds,
                                List<Long> evidenceMemoryIds, String goal, List<PlannedStep> steps) {
        public boolean reflection() {
            return "REFLECTION".equals(thoughtKind);
        }
    }

    public record Result(ValidatedPlan plan, String failureCode, String detail) {
        public boolean ok() {
            return plan != null;
        }

        static Result fail(String code, String detail) {
            return new Result(null, code, detail);
        }
    }

    private static final Set<String> SCENES = Set.of("HOME", "GARDEN", "BEACH");
    private static final Set<String> KINDS = Set.of("INTENTION", "REFLECTION");
    private static final Set<String> FIELDS = Set.of("schemaVersion", "thought", "evidenceEventIds",
            "evidenceMemoryIds", "goal", "steps", "share");
    private static final Set<String> THOUGHT_FIELDS = Set.of("text", "kind");
    private static final Set<String> TRAVEL_FIELDS = Set.of("type", "scene");
    private static final Set<String> ACTIVITY_FIELDS = Set.of("type", "activity", "targetPlacementId");
    private static final Set<String> WAIT_FIELDS = Set.of("type", "waitSeconds");

    private final LifeProperties properties;

    public PlanValidator(LifeProperties properties) {
        this.properties = properties;
    }

    public Result validate(JsonNode rawNode, LifeContextBuilder.BuiltContext context) {
        if (rawNode == null || !rawNode.isObject()) return Result.fail("SCHEMA", "不是 JSON 对象");
        JsonNode node = normalizeThought(rawNode);
        for (String field : fieldNames(node)) {
            if (!FIELDS.contains(field)) return Result.fail("UNKNOWN_FIELD", "未知字段 " + field);
        }
        JsonNode version = node.get("schemaVersion");
        if (version == null || !version.canConvertToInt() || version.asInt() != 1) {
            return Result.fail("SCHEMA", "schemaVersion 必须为 1");
        }
        if (node.has("share") && !node.get("share").isBoolean()) {
            return Result.fail("SCHEMA", "share 必须是布尔值");
        }
        if (node.path("share").asBoolean(false)) {
            return Result.fail("UNSUPPORTED", "本版本不支持主动分享");
        }
        JsonNode thought = node.get("thought");
        if (thought == null || !thought.isObject()) return Result.fail("SCHEMA", "缺少 thought");
        for (String field : fieldNames(thought)) {
            if (!THOUGHT_FIELDS.contains(field)) return Result.fail("UNKNOWN_FIELD", "thought 未知字段 " + field);
        }
        String text = text(thought.get("text"));
        if (text == null || text.isBlank()) return Result.fail("THOUGHT_EMPTY", "念头为空");
        if (text.length() > 100) return Result.fail("THOUGHT_TOO_LONG", "念头超过100字");
        String kind = upper(text(thought.get("kind")));
        if (!KINDS.contains(kind)) return Result.fail("THOUGHT_KIND", "未知念头类型 " + kind);

        List<Long> eventIds = idList(node.get("evidenceEventIds"), 5, "evidenceEventIds");
        List<Long> memoryIds = idList(node.get("evidenceMemoryIds"), 5, "evidenceMemoryIds");
        if (eventIds == null || memoryIds == null) return Result.fail("SCHEMA", "证据 ID 必须是整数数组");
        if (!context.contextEventIds().containsAll(eventIds)) {
            return Result.fail("EVIDENCE_EVENT", "引用了不在本次上下文中的事件");
        }
        if (!context.contextMemoryIds().containsAll(memoryIds)) {
            return Result.fail("EVIDENCE_MEMORY", "引用了不在本次上下文中的记忆");
        }

        List<PlannedStep> steps = new ArrayList<>();
        JsonNode stepsNode = node.get("steps");
        if ("INTENTION".equals(kind)) {
            if (stepsNode == null || !stepsNode.isArray() || stepsNode.isEmpty()) {
                return Result.fail("STEP_EMPTY", "INTENTION 必须有步骤");
            }
            String error = parseSteps(stepsNode, kind, context, steps);
            if (error != null) return Result.fail("STEP", error);
        } else {
            if (stepsNode != null && !stepsNode.isNull()) {
                if (!stepsNode.isArray()) return Result.fail("STEP", "steps 必须是数组");
                if (!stepsNode.isEmpty()) return Result.fail("REFLECTION_STEPS", "REFLECTION 不能包含动作");
            }
        }
        String goal = text(node.get("goal"));
        if (goal != null && goal.length() > 60) return Result.fail("GOAL_TOO_LONG", "目标超过60字");
        if ("INTENTION".equals(kind)) {
            if (goal == null || goal.isBlank()) return Result.fail("GOAL_EMPTY", "INTENTION 必须有目标");
            if (steps.isEmpty()) return Result.fail("STEP_EMPTY", "INTENTION 必须有步骤");
        } else {
            if (!steps.isEmpty()) return Result.fail("REFLECTION_STEPS", "REFLECTION 不能包含动作");
            goal = null;
        }
        return new Result(new ValidatedPlan(text, kind, eventIds, memoryIds, goal, List.copyOf(steps)),
                null, null);
    }

    private String parseSteps(JsonNode stepsNode, String kind, LifeContextBuilder.BuiltContext context,
                              List<PlannedStep> output) {
        if (kind.equals("REFLECTION")) {
            if (stepsNode != null && !stepsNode.isNull() && stepsNode.size() > 0) {
                return "REFLECTION 不能包含动作";
            }
            return null;
        }
        if (stepsNode == null || !stepsNode.isArray() || stepsNode.isEmpty()) return "缺少步骤";
        if (stepsNode.size() > 3) return "步骤不能超过3步";
        String effectiveScene = context.scene();
        boolean travelled = false;
        boolean acted = false;
        boolean waited = false;
        for (JsonNode stepNode : stepsNode) {
            if (stepNode == null || !stepNode.isObject()) return "步骤必须是对象";
            String type = upper(text(stepNode.get("type")));
            if (type == null) return "步骤缺少 type";
            if (waited) return "WAIT 必须是最后一步";
            switch (type) {
                case "DECORATE", "PROPOSE_BUILDING" -> {
                    if (acted || !"GARDEN".equals(effectiveScene)) return "创作只能在花园执行，且每次最多一个行动";
                    if (unknownField(stepNode, Set.of("type", "template")) != null) return "创作包含未知字段";
                    String template = text(stepNode.get("template"));
                    if (context.targets().stream().noneMatch(t -> t.targetId().equals(template) && t.activities().contains(type))) return "没有可用的真实创作候选";
                    acted = true;
                    output.add(new PlannedStep(type, "GARDEN", template, null, null));
                }
                case "WAIT" -> {
                    if (waited) return "最多一个 WAIT";
                    String unknown = unknownField(stepNode, WAIT_FIELDS);
                    if (unknown != null) return "步骤未知字段 " + unknown;
                    Integer seconds = integer(stepNode.get("waitSeconds"));
                    if (seconds == null || seconds < properties.waitMinSeconds()
                            || seconds > properties.waitMaxSeconds()) {
                        return "等待时间需在 " + properties.waitMinSeconds() + "~"
                                + properties.waitMaxSeconds() + " 秒";
                    }
                    waited = true;
                    output.add(new PlannedStep("WAIT", null, null, null, seconds));
                }
                case "TRAVEL" -> {
                    if (travelled || acted || waited) return "TRAVEL 必须在最前";
                    String unknown = unknownField(stepNode, TRAVEL_FIELDS);
                    if (unknown != null) return "步骤未知字段 " + unknown;
                    String scene = upper(text(stepNode.get("scene")));
                    if (!SCENES.contains(scene)) return "未知场景";
                    if (scene.equals(context.scene())) {
                        // 已经在目标场景：把这一步当作无操作丢弃，不惩罚模型的礼貌性描述。
                        continue;
                    }
                    effectiveScene = scene;
                    travelled = true;
                    output.add(new PlannedStep("TRAVEL", scene, null, null, null));
                }
                case "ACTIVITY" -> {
                    if (acted || waited) return "最多一个 ACTIVITY，且必须在 WAIT 前";
                    String unknown = unknownField(stepNode, ACTIVITY_FIELDS);
                    if (unknown != null) return "步骤未知字段 " + unknown;
                    String activity = upper(text(stepNode.get("activity")));
                    if (!LifeContextBuilder.ACTIVITY_TYPES.contains(activity)) return "未知活动 " + activity;
                    String targetId = text(stepNode.get("targetPlacementId"));
                    if (targetId != null && targetId.isBlank()) targetId = null;
                    final String targetRef = targetId;
                    final String activityScene = effectiveScene;
                    if (targetRef != null) {
                        LifeContextBuilder.TargetOption target = context.targets().stream()
                                .filter(item -> item.targetId().equals(targetRef)).findFirst().orElse(null);
                        if (target == null) return "目标不属于当前用户或已不存在";
                        if (!target.scene().equals(activityScene)) return "目标不在计划前往的场景";
                        if (!target.activities().contains(activity)) return "该目标不支持这个活动";
                    } else {
                        boolean exists = context.activities().stream()
                                .anyMatch(item -> item.scene().equals(activityScene)
                                        && item.type().equals(activity));
                        if (!exists) return "场景中没有可用的" + activity;
                    }
                    acted = true;
                    output.add(new PlannedStep("ACTIVITY", activityScene, activity, targetRef, null));
                }
                default -> {
                    return "未知动作 " + type;
                }
            }
        }
        if (output.size() > 3) return "步骤不能超过3步";
        return null;
    }

    private static String unknownField(JsonNode node, Set<String> allowed) {
        for (String field : fieldNames(node)) {
            if (!allowed.contains(field)) return field;
        }
        return null;
    }

    private static List<Long> idList(JsonNode node, int max, String name) {
        if (node == null || node.isNull()) return List.of();
        if (!node.isArray() || node.size() > max) return null;
        Set<Long> ids = new LinkedHashSet<>();
        for (JsonNode item : node) {
            if (item == null || !item.canConvertToLong() || item.asLong() <= 0) return null;
            ids.add(item.asLong());
        }
        return List.copyOf(ids);
    }

    /**
     * 部分模型会把 thought 写成字符串并把 kind 提到顶层。这是可识别的格式变体：
     * 先归一化为约定的 {"text","kind"}，再做完整字段、引用与可执行性校验，不放松任何动作约束。
     */
    private static JsonNode normalizeThought(JsonNode node) {
        JsonNode thought = node.get("thought");
        if (thought == null || !thought.isTextual()) return node;
        ObjectNode copy = node.deepCopy();
        String kind = copy.path("kind").asText(null);
        copy.remove("kind");
        ObjectNode thoughtObject = copy.objectNode();
        thoughtObject.put("text", thought.asText());
        if (kind != null && !kind.isBlank()) thoughtObject.put("kind", kind);
        copy.set("thought", thoughtObject);
        return copy;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull() || !node.isTextual()) return null;
        return node.asText().trim();
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }

    private static Integer integer(JsonNode node) {
        return node != null && node.canConvertToInt() ? node.asInt() : null;
    }
}
