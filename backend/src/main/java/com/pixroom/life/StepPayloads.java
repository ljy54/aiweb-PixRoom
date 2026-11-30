package com.pixroom.life;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** 计划步骤的受限 payload：服务端生成、服务端解析，不接受客户端提交。 */
public final class StepPayloads {

    private StepPayloads() {
    }

    public static String encode(PlanValidator.PlannedStep step, ObjectMapper json) {
        ObjectNode node = json.createObjectNode();
        switch (step.type()) {
            case "TRAVEL" -> node.put("scene", step.scene());
            case "DECORATE", "PROPOSE_BUILDING" -> node.put("template", step.activity());
            case "ACTIVITY" -> {
                node.put("activity", step.activity());
                if (step.scene() != null) node.put("scene", step.scene());
                if (step.targetPlacementId() != null) node.put("targetPlacementId", step.targetPlacementId());
            }
            case "WAIT" -> node.put("waitSeconds", step.waitSeconds());
            default -> throw new IllegalArgumentException("未知步骤类型 " + step.type());
        }
        try {
            return json.writeValueAsString(node);
        } catch (Exception e) {
            throw new IllegalStateException("序列化计划步骤失败", e);
        }
    }

    public static JsonNode decode(LifeRepository.Step step, ObjectMapper json) {
        try {
            JsonNode node = json.readTree(step.payloadJson());
            return node == null || node.isNull() ? json.createObjectNode() : node;
        } catch (Exception e) {
            return json.createObjectNode();
        }
    }

    public static String scene(LifeRepository.Step step, ObjectMapper json) {
        return decode(step, json).path("scene").asText(null);
    }

    public static String activity(LifeRepository.Step step, ObjectMapper json) {
        return decode(step, json).path("activity").asText(null);
    }

    public static String target(LifeRepository.Step step, ObjectMapper json) {
        String value = decode(step, json).path("targetPlacementId").asText(null);
        return value == null || value.isBlank() ? null : value;
    }

    public static int waitSeconds(LifeRepository.Step step, ObjectMapper json) {
        return decode(step, json).path("waitSeconds").asInt(60);
    }

    public static String label(LifeRepository.Step step, ObjectMapper json) {
        if (step.type().equals("DECORATE")) return "布置花园小装饰";
        if (step.type().equals("PROPOSE_BUILDING")) return "和你商量新建筑";
        return switch (step.type()) {
            case "TRAVEL" -> "去" + LifeContextBuilder.sceneName(scene(step, json));
            case "ACTIVITY" -> LifeContextBuilder.activityName(activity(step, json));
            case "WAIT" -> "安静待一会儿";
            default -> "下一步";
        };
    }
}
