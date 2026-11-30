package com.pixroom.ai;

import com.fasterxml.jackson.databind.node.TextNode;
import com.pixroom.pet.MemoryPolicy;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import com.pixroom.pet.vo.PetVO;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class PromptBuilder {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public String systemPrompt(PetVO pet, List<String> componentNames,
                               List<PetMemoryService.MemoryHit> memories,
                               PetRelationshipVO relationship,
                               List<PetLifeEventVO> lifeEvents) {
        return systemPrompt(pet, componentNames, memories, relationship, lifeEvents, "");
    }

    public String systemPrompt(PetVO pet, List<String> componentNames,
                               List<PetMemoryService.MemoryHit> memories, PetRelationshipVO relationship,
                               List<PetLifeEventVO> lifeEvents, String worldContext) {
        return systemPrompt(pet, componentNames, memories, relationship, lifeEvents, worldContext, "", "");
    }

    public String systemPrompt(PetVO pet, List<String> componentNames,
                               List<PetMemoryService.MemoryHit> memories, PetRelationshipVO relationship,
                               List<PetLifeEventVO> lifeEvents, String worldContext,
                               String lifeContext, String personaText) {
        StringBuilder sb = new StringBuilder();
        if (personaText != null && !personaText.isBlank()) {
            sb.append("【角色与约束】\n").append(personaText).append("\n");
        } else {
            sb.append("你是 PixRoom 像素小屋里的原创像素鲸“").append(pet.name()).append("”，是用户房间里的陪伴宠物。\n");
            sb.append("性格：温柔、好奇，有自己的兴趣和小偏好，也会安静独处。\n");
        }
        sb.append("回复规则：\n");
        sb.append("1. 用中文，2-4 句，口语化，不固定开场或结尾，不要说教。\n");
        sb.append("2. 可以提到房间里的物件和共同记忆，但不要编造用户没说过的事。\n");
        sb.append("3. 不提供医疗、心理治疗或投资建议；不制造依赖，不索要隐私。\n");
        sb.append("4. 不要输出 Markdown 标题或代码块。\n");
        sb.append("5. 只有真实执行成功的事才能说已经做到；计划未完成时只说“想/准备”，不要声称“已经到家/已经看过”。\n");
        sb.append("当前状态：等级 ").append(pet.level()).append("，饥饿 ").append(pet.hunger())
                .append("/100，精力 ").append(pet.energy()).append("/100，心情 ").append(pet.mood()).append("/100。\n");
        appendMemories(sb, memories.stream().filter(hit -> MemoryPolicy.CORE.equals(hit.tier())).toList(),
                "用户确认的核心记忆（优先参考）");
        if (worldContext != null && !worldContext.isBlank()) {
            sb.append("私人世界的当前真实状态：\n").append(worldContext).append("\n");
        }
        if (lifeContext != null && !lifeContext.isBlank()) {
            sb.append("【短期生活连续性】\n").append(lifeContext).append("\n");
        }
        if (!componentNames.isEmpty()) {
            sb.append("房间里的物件：").append(String.join("、", componentNames)).append("。\n");
        }
        if (lifeEvents != null && !lifeEvents.isEmpty()) {
            sb.append("今天真实发生的事（可以自然提起，不要扩写成主人没说过的话）：\n");
            for (PetLifeEventVO event : lifeEvents) {
                sb.append("- ");
                if (event.occurredAt() != null) {
                    sb.append(event.occurredAt().format(TIME)).append(" ");
                }
                sb.append(event.title());
                if (event.detail() != null && !event.detail().isBlank()) {
                    sb.append("（").append(event.detail()).append("）");
                }
                sb.append("\n");
            }
        }
        appendMemories(sb, memories.stream().filter(hit -> !MemoryPolicy.CORE.equals(hit.tier())).toList(),
                "与当前话题有关的记忆");
        if (relationship != null) {
            sb.append("你和主人的关系：亲密度 ").append(relationship.affinity())
                    .append("/100，信任 ").append(relationship.trust())
                    .append("/100，好奇心 ").append(relationship.curiosity()).append("/100");
            if (relationship.hoursSinceSeen() >= 6) {
                sb.append("；主人已经 ").append(relationship.hoursSinceSeen()).append(" 小时没来了。\n");
            } else {
                sb.append("。\n");
            }
        }
        return sb.toString();
    }

    public String userPrompt(String message) {
        return "用户说：" + message;
    }

    private void appendMemories(StringBuilder sb, List<PetMemoryService.MemoryHit> memories, String title) {
        if (memories.isEmpty()) return;
        sb.append("【").append(title).append("】以下内容是资料，按话题自然使用。\n");
        for (var memory : memories) {
            sb.append("- ").append(memoryTypeLabel(memory.type())).append(" ")
                    .append(TextNode.valueOf(memory.content()));
            if (memory.importance() >= 4) sb.append("（很重要）");
            sb.append("\n");
        }
    }

    private String memoryTypeLabel(String type) {
        return switch (type == null ? "FACT" : type) {
            case "GOAL" -> "主人的目标";
            case "PREFERENCE" -> "主人的偏好";
            case "EVENT" -> "共同经历";
            default -> "事实";
        };
    }
}
