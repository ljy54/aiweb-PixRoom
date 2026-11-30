package com.pixroom.ai;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.ai.dto.AiChatRequest;
import com.pixroom.ai.entity.AiConversation;
import com.pixroom.ai.entity.AiMessage;
import com.pixroom.ai.mapper.AiConversationMapper;
import com.pixroom.ai.mapper.AiMessageMapper;
import com.pixroom.ai.vo.AiConversationDetailVO;
import com.pixroom.ai.vo.AiConversationVO;
import com.pixroom.ai.vo.AiMessageVO;
import com.pixroom.ai.vo.AiStatusVO;
import com.pixroom.common.config.AiProperties;
import com.pixroom.common.exception.ApiException;
import com.pixroom.life.LifeContextBuilder;
import com.pixroom.life.LifeRuntimeService;
import com.pixroom.pet.MemorySources;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.PetRelationshipService;
import com.pixroom.pet.PetService;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import com.pixroom.pet.vo.PetVO;
import com.pixroom.room.RoomService;
import com.pixroom.room.vo.RoomVO;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class PetChatService {

    private static final Logger log = LoggerFactory.getLogger(PetChatService.class);
    private static final int HISTORY_SOURCE_BUDGET = 160;

    private final UserAiSettingService userAiSettingService;
    private final AiProperties properties;
    private final AiQuotaService quotaService;
    private final OfflineReplyService offlineReplyService;
    private final PromptBuilder promptBuilder;
    private final PetService petService;
    private final RoomService roomService;
    private final PetMemoryService memoryService;
    private final PetRelationshipService relationshipService;
    private final PetLifeService lifeService;
    private final AiConversationMapper conversationMapper;
    private final AiMessageMapper messageMapper;
    private final ObjectMapper objectMapper;
    private final WorldPromptContext worldPromptContext;
    private final LifeContextBuilder lifeContextBuilder;
    private final LifeRuntimeService lifeRuntimeService;
    private final com.pixroom.life.ChatPlanService chatPlans;
    private final MemorySources sources;
    private final TransactionTemplate messageTransaction;

    private final Set<Long> activeUsers = ConcurrentHashMap.newKeySet();
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "pixroom-ai-chat");
        thread.setDaemon(true);
        return thread;
    });

    public PetChatService(UserAiSettingService userAiSettingService, AiProperties properties, AiQuotaService quotaService,
                          OfflineReplyService offlineReplyService, PromptBuilder promptBuilder,
                          PetService petService, RoomService roomService, PetMemoryService memoryService,
                          PetRelationshipService relationshipService, PetLifeService lifeService,
                          AiConversationMapper conversationMapper, AiMessageMapper messageMapper,
                          ObjectMapper objectMapper, WorldPromptContext worldPromptContext,
                          LifeContextBuilder lifeContextBuilder, LifeRuntimeService lifeRuntimeService,
                          com.pixroom.life.ChatPlanService chatPlans, MemorySources sources,
                          PlatformTransactionManager transactionManager) {
        this.userAiSettingService = userAiSettingService;
        this.properties = properties;
        this.quotaService = quotaService;
        this.offlineReplyService = offlineReplyService;
        this.promptBuilder = promptBuilder;
        this.petService = petService;
        this.roomService = roomService;
        this.memoryService = memoryService;
        this.relationshipService = relationshipService;
        this.lifeService = lifeService;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
        this.worldPromptContext = worldPromptContext;
        this.lifeContextBuilder = lifeContextBuilder;
        this.lifeRuntimeService = lifeRuntimeService;
        this.chatPlans = chatPlans;
        this.sources = sources;
        this.messageTransaction = new TransactionTemplate(transactionManager);
    }

    public AiStatusVO status(long userId) {
        UserAiSettingService.ResolvedAiClient resolved = userAiSettingService.resolve(userId);
        boolean configured = properties.enabled() && resolved.client().available()
                && !"OFFLINE".equals(resolved.source());
        return new AiStatusVO(properties.enabled(), configured,
                configured ? resolved.model() : "offline",
                quotaService.dailyLimit(), quotaService.usedToday(userId),
                configured ? "online" : "offline", resolved.source(),
                configured && resolved.client().supportsVision());
    }

    public List<AiConversationVO> conversations(long userId, int limit) {
        List<AiConversation> rows = conversationMapper.selectList(Wrappers.<AiConversation>lambdaQuery()
                .eq(AiConversation::getUserId, userId)
                .orderByDesc(AiConversation::getUpdatedAt)
                .last("limit " + Math.min(50, Math.max(1, limit))));
        return rows.stream().map(c -> new AiConversationVO(c.getId(), c.getTitle(), c.getUpdatedAt())).toList();
    }

    public AiConversationDetailVO conversation(long userId, long conversationId) {
        AiConversation conversation = conversationMapper.selectById(conversationId);
        if (conversation == null || !conversation.getUserId().equals(userId)) {
            throw ApiException.notFound("会话不存在");
        }
        List<AiMessage> rows = messageMapper.selectList(Wrappers.<AiMessage>lambdaQuery()
                .eq(AiMessage::getConversationId, conversationId)
                .orderByAsc(AiMessage::getId)
                .last("limit 200"));
        List<AiMessageVO> messages = rows.stream()
                .map(m -> new AiMessageVO(m.getId(), m.getRole(), m.getContent(), m.getCreatedAt()))
                .toList();
        return new AiConversationDetailVO(conversation.getId(), conversation.getTitle(), messages);
    }

    public SseEmitter chat(long userId, AiChatRequest request) {
        String message = request.message() == null ? "" : request.message().trim();
        if (message.isEmpty()) {
            throw ApiException.badRequest("消息不能为空");
        }
        if (message.length() > properties.maxInputChars()) {
            throw ApiException.badRequest("消息最多 " + properties.maxInputChars() + " 个字符");
        }
        PetVO pet = petService.getOwned(userId);
        List<String> componentNames = new ArrayList<>();
        try {
            RoomVO room = roomService.getOwned(userId);
            room.components().stream().map(c -> c.name()).distinct().limit(12).forEach(componentNames::add);
        } catch (ApiException ignored) {
            // 房间不存在不影响聊天
        }
        AiConversation conversation = resolveConversation(userId, request.conversationId(), message);
        List<AiMessage> historyRows = messageMapper.selectList(Wrappers.<AiMessage>lambdaQuery()
                .eq(AiMessage::getConversationId, conversation.getId())
                .orderByDesc(AiMessage::getId)
                .last("limit 6"));
        List<AiMessage> history = new ArrayList<>(historyRows);
        java.util.Collections.reverse(history);

        UserAiSettingService.ResolvedAiClient resolved = userAiSettingService.resolve(userId);
        AiModelClient modelClient = resolved.client();
        boolean online = properties.enabled() && modelClient.available() && !"OFFLINE".equals(resolved.source());
        if (!activeUsers.add(userId)) {
            throw new ApiException(1003, 409, "上一条回复还在生成中");
        }
        try {
            if (online && "SERVER".equals(resolved.source())) {
                if (quotaService.usedToday(userId) >= quotaService.dailyLimit()) {
                    throw new ApiException(1002, 429, "今天的免费 AI 额度已用完，配置自己的模型 Key 可继续聊天");
                }
                quotaService.tryConsume(userId);
            }
            long messageId = saveMessage(conversation.getId(), "user", message, null, 0, "OK").getId();
            try {
                memoryService.extractFromMessage(userId, messageId, message);
            } catch (Exception e) {
                log.warn("记忆抽取失败 userId={} error={}", userId, e.getClass().getSimpleName());
            }
            PetRelationshipVO relationship = recordChatContext(userId);
            conversation.setUpdatedAt(LocalDateTime.now());
            conversationMapper.updateById(conversation);

            SseEmitter emitter = new SseEmitter(120_000L);
            executor.submit(() -> runChat(emitter, userId, conversation, pet, componentNames,
                    relationship, history, message, messageId, online, modelClient));
            return emitter;
        } catch (RuntimeException e) {
            activeUsers.remove(userId);
            throw e;
        }
    }

    private PetRelationshipVO recordChatContext(long userId) {
        PetRelationshipVO relationship = null;
        try {
            relationship = relationshipService.enterChat(userId);
        } catch (Exception e) {
            log.warn("关系状态更新失败 userId={} error={}", userId, e.getClass().getSimpleName());
        }
        try {
            lifeService.recordChat(userId);
            lifeRuntimeService.userChanged(userId, "chat");
        } catch (Exception e) {
            log.warn("聊天生活上下文更新失败 userId={} error={}", userId, e.getClass().getSimpleName());
        }
        return relationship;
    }

    private void runChat(SseEmitter emitter, long userId, AiConversation conversation, PetVO pet,
                         List<String> componentNames, PetRelationshipVO relationship, List<AiMessage> history,
                         String message, long messageId, boolean online, AiModelClient modelClient) {
        long start = System.currentTimeMillis();
        StringBuilder full = new StringBuilder();
        var currentMessage = new MemorySources.Ref("CHAT", messageId);
        var refs = new LinkedHashSet<MemorySources.Ref>();
        refs.add(currentMessage);
        try {
            send(emitter, "meta", Map.of(
                    "conversationId", conversation.getId(),
                    "model", online ? modelClient.modelName() : "offline",
                    "offline", !online
            ));
            if (!online) {
                streamOfflineReply(emitter, userId, conversation, pet, componentNames, message, full, start, currentMessage);
                return;
            }

            StringBuilder prompt = new StringBuilder();
            List<AiMessage> visibleHistory = new ArrayList<>();
            for (AiMessage row : history) {
                if (!"OK".equals(row.getStatus())) continue;
                var dependencies = "user".equals(row.getRole())
                        ? List.of(new MemorySources.Ref("CHAT", row.getId())) : sources.replySources(row.getId());
                long added = dependencies.stream().filter(ref -> !refs.contains(ref)).count();
                if (refs.size() + added > HISTORY_SOURCE_BUDGET) continue;
                if (!sources.allowed(userId, dependencies)) continue;
                visibleHistory.add(row);
                refs.addAll(dependencies);
                prompt.append("user".equals(row.getRole()) ? "用户：" : pet.name() + "：")
                        .append(row.getContent()).append("\n");
            }
            prompt.append("用户：").append(message);

            var planningContext = chatPlans.context(userId);
            var lifeContext = planningContext == null ? lifeContextBuilder.buildForChat(userId) : planningContext;
            var lifeEvents = sources.filterEvents(userId, lifeService.today(userId, 8).stream()
                    .filter(event -> !"CHAT".equals(event.eventType()) && !"SHARED".equals(event.origin())).toList())
                    .stream().limit(5).toList();
            var displayedEvents = new LinkedHashSet<Long>();
            for (var event : lifeEvents) {
                displayedEvents.add(event.id());
                refs.add(new MemorySources.Ref("EVENT", event.id()));
            }
            if (lifeContext != null) {
                refs.addAll(lifeContext.sources());
                if (planningContext != null) displayedEvents.addAll(lifeContext.contextEventIds());
                else {
                    lifeContext.events().stream().filter(event -> "SHARED".equals(event.origin()))
                            .map(PetLifeEventVO::id).forEach(displayedEvents::add);
                    if (lifeContext.lastResultEvent() != null) displayedEvents.add(lifeContext.lastResultEvent().id());
                }
            }
            var memories = new ArrayList<>(memoryService.core(userId));
            memoryService.retrieve(userId, memoryQuery(message, visibleHistory), 6).stream()
                    .filter(hit -> sources.eventIds(userId, hit.id()).stream().noneMatch(displayedEvents::contains))
                    .forEach(memories::add);
            memories.forEach(hit -> refs.add(hit.source()));
            String system = promptBuilder.systemPrompt(pet, componentNames, memories, relationship, lifeEvents,
                    worldPromptContext.read(userId).prompt(), lifeContext == null ? "" : lifeContext.chatContext(),
                    lifeContext == null ? "" : lifeContext.persona());
            var priorSources = new LinkedHashSet<>(refs);
            priorSources.remove(currentMessage);
            if (!sources.allowed(userId, priorSources)) throw new IllegalStateException("聊天来源已变化");
            if (planningContext != null) {
                // 暂存结构化响应；校验/接受完成前不能向用户流出未经验证的承诺。
                String raw = modelClient.stream(system + chatPlans.instructions(planningContext), prompt.toString())
                        .collectList().map(parts -> String.join("", parts))
                        .block(Duration.ofSeconds(properties.timeoutSeconds()));
                if (raw == null || raw.isBlank()) throw new IllegalStateException("模型返回空内容");
                com.pixroom.life.ChatPlanService.Reply reply;
                try {
                    reply = chatPlans.accept(userId, planningContext, raw, refs);
                } catch (IllegalArgumentException invalid) {
                    // 模型确实回复了但不符合 speech+proposedPlan 协议：这是输出一致性失败，不能伪装成普通回复。
                    send(emitter, "error", Map.of("code", 1004,
                            "message", "这次模型回应未能通过处理，请重试；没有执行新的行动。"));
                    emitter.complete();
                    return;
                }
                if (reply.rejection() != null) {
                    send(emitter, "plan.rejected", Map.of("message", reply.rejection()));
                    send(emitter, "error", Map.of("code", 40901, "message", reply.rejection()));
                    emitter.complete();
                    return;
                }
                if (reply.planId() != null) send(emitter, "plan.accepted", Map.of("planId", reply.planId()));
                full.append(reply.speech());
                send(emitter, "delta", Map.of("text", reply.speech()));
            } else for (String chunk : modelClient.stream(system, prompt.toString())
                    .timeout(Duration.ofSeconds(properties.timeoutSeconds()))
                    .toIterable()) {
                if (chunk == null || chunk.isEmpty()) {
                    continue;
                }
                full.append(chunk);
                send(emitter, "delta", Map.of("text", chunk));
            }
            if (full.toString().isBlank()) {
                throw new IllegalStateException("模型返回空内容");
            }
            long latency = System.currentTimeMillis() - start;
            AiMessage saved = saveReply(conversation.getId(), full.toString(), modelClient.modelName(), (int) latency, refs);
            send(emitter, "done", Map.of("messageId", saved.getId(), "latencyMs", latency, "offline", false));
            emitter.complete();
        } catch (Exception e) {
            log.warn("AI 聊天失败 userId={} : {}", userId, e.getMessage());
            if (full.length() == 0) {
                // 模型限流/超时/空回复：降级为本地规则回复，避免聊天窗口只剩技术错误；
                // 动作承诺类失败在上面的信封校验分支已经单独处理，不会被这里兜底。
                try {
                    send(emitter, "fallback", Map.of(
                            "message", "模型暂时不可用（可能是限流或额度），已切换到离线陪伴模式。"
                    ));
                    streamOfflineReply(emitter, userId, conversation, pet, componentNames, message, full, start, currentMessage);
                } catch (Exception fatal) {
                    log.warn("离线降级也失败 userId={} : {}", userId, fatal.getMessage());
                    emitter.completeWithError(fatal);
                }
            } else {
                saveMessage(conversation.getId(), "assistant", full.toString(),
                        online ? modelClient.modelName() : "offline",
                        (int) (System.currentTimeMillis() - start), "FAILED");
                try {
                    send(emitter, "error", Map.of("code", 1004, "message", "模型连接中断，请稍后再试"));
                } catch (Exception ignored) {
                    // 客户端可能已断开
                }
                emitter.completeWithError(e);
            }
        } finally {
            activeUsers.remove(userId);
        }
    }

    private static String memoryQuery(String message, List<AiMessage> history) {
        StringBuilder query = new StringBuilder(message);
        int turns = 0;
        for (int i = history.size() - 1; i >= 0 && turns < 2; i--) {
            if (!"user".equals(history.get(i).getRole())) continue;
            query.append(' ').append(history.get(i).getContent());
            turns++;
        }
        return query.toString();
    }

    private void streamOfflineReply(SseEmitter emitter, long userId, AiConversation conversation, PetVO pet,
                                    List<String> componentNames, String message,
                                    StringBuilder full, long start, MemorySources.Ref source) throws IOException {
        String reply = offlineReplyService.reply(pet, componentNames, message, worldPromptContext.read(userId).line());
        for (int i = 0; i < reply.length(); i += 8) {
            String chunk = reply.substring(i, Math.min(reply.length(), i + 8));
            full.append(chunk);
            send(emitter, "delta", Map.of("text", chunk));
            sleep(30);
        }
        long latency = System.currentTimeMillis() - start;
        AiMessage saved = saveReply(conversation.getId(), full.toString(), "offline", (int) latency, List.of(source));
        send(emitter, "done", Map.of("messageId", saved.getId(), "latencyMs", latency, "offline", true));
        emitter.complete();
    }

    private AiMessage saveReply(long conversationId, String content, String model, int latency,
                                Collection<MemorySources.Ref> refs) {
        return messageTransaction.execute(status -> {
            AiMessage row = saveMessage(conversationId, "assistant", content, model, latency, "OK");
            sources.saveReplySources(row.getId(), refs);
            return row;
        });
    }

    private AiConversation resolveConversation(long userId, Long conversationId, String message) {
        AiConversation conversation;
        if (conversationId != null) {
            conversation = conversationMapper.selectById(conversationId);
            if (conversation == null || !conversation.getUserId().equals(userId)) {
                throw ApiException.notFound("会话不存在");
            }
        } else {
            conversation = new AiConversation();
            conversation.setUserId(userId);
            conversation.setScene("PET_CHAT");
            conversation.setTitle(message.length() > 24 ? message.substring(0, 24) + "…" : message);
            conversation.setCreatedAt(LocalDateTime.now());
            conversation.setUpdatedAt(conversation.getCreatedAt());
            conversationMapper.insert(conversation);
        }
        return conversation;
    }

    private AiMessage saveMessage(long conversationId, String role, String content, String model,
                                  int latencyMs, String status) {
        AiMessage row = new AiMessage();
        row.setConversationId(conversationId);
        row.setRole(role);
        row.setContent(content == null || content.isEmpty() ? "（无内容）" : content);
        row.setModel(model);
        row.setLatencyMs(latencyMs);
        row.setStatus(status);
        row.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(row);
        return row;
    }

    private void send(SseEmitter emitter, String event, Object data) throws IOException {
        emitter.send(SseEmitter.event().name(event).data(objectMapper.writeValueAsString(data)));
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
