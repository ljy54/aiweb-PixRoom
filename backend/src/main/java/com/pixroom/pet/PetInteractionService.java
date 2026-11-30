package com.pixroom.pet;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.ai.AiModelClient;
import com.pixroom.ai.AiQuotaService;
import com.pixroom.ai.UserAiSettingService;
import com.pixroom.common.config.AiProperties;
import com.pixroom.common.exception.ApiException;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.pet.dto.InteractionLineRequest;
import com.pixroom.pet.entity.PetInteractionLine;
import com.pixroom.pet.mapper.PetInteractionLineMapper;
import com.pixroom.pet.vo.InteractionLineVO;
import com.pixroom.room.RoomService;
import com.pixroom.room.vo.RoomVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 首次互动台词：
 * - 每个用户 + 组件只生成一次，成功后写 pet_interaction_line 缓存；
 * - 只允许为当前房间里的组件生成，避免接口被用来刷公开组件；
 * - 离线/额度用完/模型失败返回 null，前端回退到标签模板，不阻塞房间互动。
 */
@Service
public class PetInteractionService {

    private static final Logger log = LoggerFactory.getLogger(PetInteractionService.class);
    private static final int MAX_LINE_CHARS = 60;

    private final PetInteractionLineMapper lineMapper;
    private final PetService petService;
    private final RoomService roomService;
    private final UserAiSettingService userAiSettingService;
    private final AiProperties aiProperties;
    private final AiQuotaService quotaService;

    public PetInteractionService(PetInteractionLineMapper lineMapper, PetService petService,
                                 RoomService roomService, UserAiSettingService userAiSettingService,
                                 AiProperties aiProperties, AiQuotaService quotaService) {
        this.lineMapper = lineMapper;
        this.petService = petService;
        this.roomService = roomService;
        this.userAiSettingService = userAiSettingService;
        this.aiProperties = aiProperties;
        this.quotaService = quotaService;
    }

    public InteractionLineVO getOrGenerate(long userId, InteractionLineRequest request) {
        long componentId = request.componentId();
        RoomVO room = roomService.getOwned(userId);
        ComponentVO component = room.components().stream()
                .filter(item -> item.id() != null && item.id().equals(componentId))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("这个组件不在房间里"));

        PetInteractionLine cached = findCached(userId, componentId);
        if (cached != null) {
            return new InteractionLineVO(cached.getLineText(), "CACHE");
        }

        UserAiSettingService.ResolvedAiClient resolved = userAiSettingService.resolve(userId);
        boolean online = aiProperties.enabled() && resolved.client().available()
                && !"OFFLINE".equals(resolved.source());
        if (!online) {
            return new InteractionLineVO(null, "OFFLINE");
        }

        // 每日额度只限制服务器默认的免费模型；用户自带 Key 不占额度
        boolean quotaLimited = "SERVER".equals(resolved.source());
        if (quotaLimited && quotaService.usedToday(userId) >= quotaService.dailyLimit()) {
            return new InteractionLineVO(null, "FALLBACK");
        }

        String petName = petService.requireOwned(userId).getName();
        String line = generate(userId, component, request.phase(), petName, resolved.client());
        if (line == null) {
            return new InteractionLineVO(null, "FALLBACK");
        }
        if (quotaLimited && !quotaService.tryConsume(userId)) {
            return new InteractionLineVO(null, "FALLBACK");
        }

        PetInteractionLine row = new PetInteractionLine();
        row.setUserId(userId);
        row.setComponentId(componentId);
        row.setLineText(line);
        row.setModelName(resolved.model());
        row.setCreatedAt(LocalDateTime.now());
        try {
            lineMapper.insert(row);
        } catch (DuplicateKeyException ignored) {
            PetInteractionLine existing = findCached(userId, componentId);
            if (existing != null) {
                return new InteractionLineVO(existing.getLineText(), "CACHE");
            }
        } catch (Exception e) {
            log.warn("AI 互动台词缓存失败 userId={} componentId={} : {}", userId, componentId, e.getMessage());
        }
        return new InteractionLineVO(line, "AI");
    }

    private PetInteractionLine findCached(long userId, long componentId) {
        return lineMapper.selectOne(Wrappers.<PetInteractionLine>lambdaQuery()
                .eq(PetInteractionLine::getUserId, userId)
                .eq(PetInteractionLine::getComponentId, componentId)
                .last("limit 1"));
    }

    private String generate(long userId, ComponentVO component, String phase, String petName,
                            AiModelClient client) {
        String tags = component.tags() == null || component.tags().isEmpty()
                ? "无"
                : String.join("、", component.tags().stream().limit(5).toList());
        String system = "你是 PixRoom 像素小屋里的宠物鲸「" + petName + "」，正在房间里陪主人。\n"
                + "请用一句不超过 30 字的中文，说出你第一次在房间里看到某件物品时的反应。\n"
                + "要求：口语化，像宠物自言自语，可以带一点小动作；必须提到物品名字；"
                + "不要 Markdown、引号或换行；不要提 AI；食物类要表达对主人的感谢。";
        String user = "物品：" + component.name() + "\n标签：" + tags + "\n时段：" + phaseLabel(phase);
        StringBuilder builder = new StringBuilder();
        try {
            for (String chunk : client.stream(system, user)
                    .timeout(Duration.ofSeconds(5))
                    .toIterable()) {
                if (chunk == null || chunk.isEmpty()) {
                    continue;
                }
                builder.append(chunk);
                if (builder.length() > 240) {
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("AI 首次互动台词生成失败 userId={} componentId={} : {}", userId,
                    component.id(), e.getMessage());
            return null;
        }
        return sanitize(builder.toString());
    }

    private String sanitize(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim();
        text = text.replaceAll("^[\"'“”‘’]+|[\"'“”‘’]+$", "").trim();
        text = text.replaceAll("^[\\u4e00-\\u9fa5A-Za-z0-9]{1,10}\\s*[：:]\\s*", "");
        text = text.replaceAll("[#*`>]", "").trim();
        if (text.isBlank()) {
            return null;
        }
        if (text.length() > MAX_LINE_CHARS) {
            text = text.substring(0, MAX_LINE_CHARS).trim();
        }
        return text.isBlank() ? null : text;
    }

    private String phaseLabel(String phase) {
        if (phase == null || phase.isBlank()) {
            return "现在";
        }
        return switch (phase.toUpperCase()) {
            case "DAY" -> "白天";
            case "DUSK" -> "黄昏";
            case "NIGHT" -> "夜晚";
            default -> "现在";
        };
    }
}
