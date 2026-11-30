package com.pixroom.life;

import com.fasterxml.jackson.databind.JsonNode;
import com.pixroom.pet.MemorySources;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/** 聊天的行动承诺先通过与自主规划相同的校验，再展示给用户。 */
@Service
public class ChatPlanService {
    private final LifeContextBuilder contexts;
    private final PlanValidator validator;
    private final LifePlanStore store;
    private final LifeProperties properties;
    private final LifeRepository runtime;
    public ChatPlanService(LifeContextBuilder contexts, PlanValidator validator, LifePlanStore store,
                           LifeProperties properties, LifeRepository runtime) {
        this.contexts = contexts; this.validator = validator; this.store = store; this.properties = properties;
        this.runtime = runtime;
    }
    /**
     * 暂停自主生活的用户仍可普通聊天，但不再通过聊天提出新的行动计划：
     * 暂停期间计划不会被接收，强行走动作信封会让用户连普通回复都收不到。
     * 恢复后聊天自动回到“语音 + proposedPlan”信封。
     */
    public LifeContextBuilder.BuiltContext context(long userId) {
        if (!properties.enabled()) return null;
        LifeRepository.Runtime row = runtime.findRuntime(userId);
        return row != null && row.enabled() ? contexts.buildForChatPlanning(userId) : null;
    }
    public String instructions(LifeContextBuilder.BuiltContext context) {
        return context.planningPrompt() + "\n以上协议仅用于 proposedPlan 的内部结构。请只返回一个 JSON 对象，字段必须为 speech（自然中文回复）和 proposedPlan（计划或 null）。"
                + "普通聊天用 null。用户明确请求你行动时，从下面真实能力中产生计划；"
                + "speech 只能说打算或准备做，不能说已经完成。执行结果只由服务端确认。"
                + "不能生成建筑同意或不存在的能力。proposedPlan 的格式遵循下面的规划协议，"
                + "但最外层仍是 speech/proposedPlan 信封。\n";
    }
    public record Reply(String speech, Long planId, String rejection) {}
    public Reply accept(long userId, LifeContextBuilder.BuiltContext context, String raw) throws Exception {
        return accept(userId, context, raw, List.of());
    }
    public Reply accept(long userId, LifeContextBuilder.BuiltContext context, String raw,
                        Collection<MemorySources.Ref> additional) throws Exception {
        JsonNode envelope = LifePlanner.extractJson(raw);
        if (envelope == null || !envelope.isObject() || envelope.size() != 2
                || !envelope.path("speech").isTextual() || !envelope.has("proposedPlan"))
            throw new IllegalArgumentException("聊天回应格式不正确，请重试");
        String speech = envelope.get("speech").asText().trim();
        if (speech.isBlank() || speech.length() > 2000) throw new IllegalArgumentException("聊天回应长度不正确");
        if (envelope.get("proposedPlan").isNull()) return new Reply(speech, null, null);
        var checked = validator.validate(envelope.get("proposedPlan"), context);
        if (!checked.ok() || checked.plan().reflection())
            return new Reply(null, null, "这次行动未通过检查，请重新提出请求");
        var accepted = additional.isEmpty() ? store.accept(userId, context, checked.plan(), true)
                : store.accept(userId, context, checked.plan(), true, null, additional);
        if (accepted == null) return new Reply(null, null, "状态已经变化或已有计划正在执行，这次行动未接收");
        return new Reply(speech, accepted.planId(), null);
    }
}
