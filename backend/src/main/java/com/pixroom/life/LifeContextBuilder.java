package com.pixroom.life;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.node.TextNode;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.pet.MemorySources;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.PetRelationshipService;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import com.pixroom.room.entity.Room;
import com.pixroom.room.entity.RoomPlacement;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.room.mapper.RoomPlacementMapper;
import com.pixroom.world.HomeLayoutProvider;
import com.pixroom.world.WorldRepository;
import com.pixroom.world.WorldState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 只读组装聊天与规划共用的六层上下文。
 * 用户家具名、标签、聊天、日记都是带边界的数据；本类不会把它们拼成系统指令。
 * 所有查询都以登录 userId 为边界，跨用户数据不会进入提示词或缓存键。
 */
@Component
public class LifeContextBuilder {

    private static final Logger log = LoggerFactory.getLogger(LifeContextBuilder.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /** L1 允许模型选择的真实活动；服务端仍会按当前场景热点与可达性二次校验。 */
    public static final Set<String> ACTIVITY_TYPES = com.pixroom.world.ActivityType.activities();

    public static final Map<String, String> SCENE_NAMES = Map.of(
            "HOME", "小屋", "GARDEN", "小花园", "BEACH", "海边");

    private static final Map<String, String> ACTIVITY_NAMES = com.pixroom.world.ActivityType.labels();

    public record TargetOption(String targetId, String scene, String kind, String name,
                               List<String> activities) {
    }

    public record ActivityOption(String scene, String type, String label, int spots) {
    }

    public record BuiltContext(
            long userId,
            long petId,
            String petName,
            String species,
            int level,
            int mood,
            int energy,
            int hunger,
            PetRelationshipVO relationship,
            long contextRevision,
            long worldVersion,
            int roomVersion,
            String scene,
            String actorState,
            String activity,
            String activityLabel,
            String targetScene,
            List<PetLifeEventVO> events,
            List<PetMemoryService.MemoryHit> memories,
            List<TargetOption> targets,
            List<ActivityOption> activities,
            LifeRepository.Thought thought,
            LifeRepository.Plan plan,
            LifeRepository.Step lastResultStep,
            PetLifeEventVO lastResultEvent,
            String userRequest,
            String persona,
            String personaVersion,
            long now,
            Set<MemorySources.Ref> inheritedSources
    ) {
        public Set<Long> contextEventIds() {
            Set<Long> ids = new LinkedHashSet<>();
            for (PetLifeEventVO event : events) ids.add(event.id());
            return ids;
        }

        public Set<Long> contextMemoryIds() {
            Set<Long> ids = new LinkedHashSet<>();
            for (PetMemoryService.MemoryHit memory : memories) ids.add(memory.id());
            return ids;
        }

        public Set<MemorySources.Ref> sources() {
            Set<MemorySources.Ref> refs = new LinkedHashSet<>(inheritedSources);
            for (long id : contextEventIds()) refs.add(new MemorySources.Ref("EVENT", id));
            for (var memory : memories) refs.add(memory.source());
            return refs;
        }

        public String planningPrompt() {
            StringBuilder sb = new StringBuilder(4096);
            sb.append("【角色与约束】\n").append(persona).append("\n\n");
            sb.append("【输出纪律】\n");
            sb.append("你只能返回一个 JSON 对象，不要 Markdown、不要代码块、不要解释。")
                    .append("你只能从下面的候选场景、活动、目标中选择；不能编造不存在的目标 ID、事件 ID 或记忆 ID。")
                    .append("计划只是想做，不是已经做成；不要声称用户没说过的话。\n\n");

            sb.append("【持续状态】\n");
            sb.append("你是").append(petName).append("（").append(species).append("），等级 ").append(level)
                    .append("；心情 ").append(mood).append("/100，精力 ").append(energy)
                    .append("/100，饥饿 ").append(hunger).append("/100。");
            if (relationship != null) {
                sb.append("与主人：亲密度 ").append(relationship.affinity())
                        .append("/100，信任 ").append(relationship.trust())
                        .append("/100，好奇心 ").append(relationship.curiosity()).append("/100");
                if (relationship.hoursSinceSeen() >= 6) {
                    sb.append("；主人已经约 ").append(relationship.hoursSinceSeen()).append(" 小时没来了。");
                }
                sb.append("。\n");
            } else {
                sb.append("\n");
            }
            sb.append("现在时间：").append(time(now)).append("。\n\n");

            sb.append("【当前世界】\n");
            sb.append("真实位置：").append(sceneName(scene)).append("；状态：").append(stateLabel(actorState))
                    .append("；正在做：").append(activityLabel);
            if ("TRAVELING".equals(actorState) && targetScene != null) {
                sb.append("；正在前往").append(sceneName(targetScene)).append("，尚未到达");
            }
            sb.append("。\n");
            sb.append("可去场景：小屋、小花园、海边（服务端会计算真实路线与可达性）。\n");
            if (!targets.isEmpty()) {
                sb.append("可以明确选择的目标：\n");
                for (TargetOption target : targets) {
                    sb.append("- targetId=").append(target.targetId())
                            .append(" | ").append(sceneName(target.scene()))
                            .append(" | ").append(target.kind()).append("「").append(target.name())
                            .append("」 | 可用活动=").append(String.join(",", target.activities())).append("\n");
                }
            }
            if (!activities.isEmpty()) {
                sb.append("当前各场景可用活动（type=活动名 × 热点数）：\n");
                for (ActivityOption option : activities) {
                    sb.append("- ").append(sceneName(option.scene())).append(" ")
                            .append(option.type()).append("=").append(option.label())
                            .append(" ×").append(option.spots()).append("\n");
                }
            }
            sb.append("\n");

            sb.append("【经历与记忆】\n");
            if (events.isEmpty()) {
                sb.append("最近没有可引用的真实事件；不要编造共同经历。\n");
            } else {
                sb.append("最近真实事件（eventId 可作证据引用）：\n");
                for (PetLifeEventVO event : events) {
                    sb.append("- eventId=").append(event.id()).append(" | ")
                            .append(event.occurredAt() == null ? "" : event.occurredAt().format(TIME)).append(" | ")
                            .append(sceneName(event.scene())).append(" | ").append(event.eventType()).append(" | ")
                            .append(event.title());
                    if (event.detail() != null && !event.detail().isBlank()) {
                        sb.append("（").append(event.detail()).append("）");
                    }
                    sb.append("\n");
                }
            }
            if (!memories.isEmpty()) {
                sb.append("有效记忆资料（核心优先，memoryId 可作证据引用）：\n");
                for (PetMemoryService.MemoryHit memory : memories) {
                    sb.append("- memoryId=").append(memory.id()).append(" | ").append(memory.tier())
                            .append(" | ").append(memory.type()).append(" | ").append(TextNode.valueOf(memory.content())).append("\n");
                }
            }
            sb.append("\n");

            sb.append("【短期连续性】\n");
            if (thought != null) {
                sb.append("尚未过期的上一个念头：").append(thought.text()).append("（").append(thought.kind())
                        .append("，").append(time(thought.createdAt())).append(" 形成）。\n");
            } else {
                sb.append("目前没有有效念头。\n");
            }
            if (plan != null) {
                sb.append("当前计划：").append(plan.goal()).append("（状态 ").append(plan.status()).append("）。\n");
            } else {
                sb.append("当前没有进行中的计划。\n");
            }
            if (lastResultEvent != null) {
                sb.append("上一次真实结果：").append(lastResultEvent.title());
                if (lastResultEvent.detail() != null) sb.append("（").append(lastResultEvent.detail()).append("）");
                sb.append("。可以基于它形成新的感受或延续，但不要改写结果。\n");
            } else {
                sb.append("之前没有可引用的完成结果。\n");
            }
            List<String> repeats = recentRepeats();
            if (!repeats.isEmpty()) {
                sb.append("近期重复过的活动：").append(String.join("、", repeats))
                        .append("。避免机械重复，除非有新的理由。\n");
            }
            if (userRequest != null && !userRequest.isBlank()) {
                sb.append("【主人刚刚的明确请求】").append(userRequest)
                        .append("。本轮必须围绕这个请求给出可执行计划；不能只回复感受。\n");
            } else {
                sb.append("本轮没有用户明确请求，你可以沉默、继续独处、延续或改变自己的计划。\n");
            }
            sb.append("\n");

            sb.append("【本轮任务：自主生活规划】\n");
            sb.append("根据真实状态、经历和记忆，决定下一刻想做什么。只输出如下 JSON：\n");
            sb.append("""
                    {
                      "schemaVersion": 1,
                      "thought": {"text": "一句简短可展示的念头，最多100字", "kind": "INTENTION 或 REFLECTION"},
                      "evidenceEventIds": [真实 eventId],
                      "evidenceMemoryIds": [真实 memoryId],
                      "goal": "最多60字；REFLECTION 时可为空",
                      "steps": [
                        {"type": "TRAVEL", "scene": "HOME|GARDEN|BEACH"},
                        {"type": "ACTIVITY", "activity": "使用 activities 中的 type", "targetPlacementId": "可选，来自 targetId"},
                        {"type": "WAIT", "waitSeconds": 30到900}
                      ],
                      "share": false
                    }
                    """);
            sb.append("规则：\n");
            sb.append("- kind=INTENTION 时必须有 goal 和 1~3 个 steps；kind=REFLECTION 时 steps 必须为空数组，goal 可为空。\n");
            sb.append("- 最多 3 步；最多 1 个 ACTIVITY 与 1 个 WAIT；ACTIVITY 必须是当前或旅行目标场景真实存在的活动。\n");
            sb.append("- steps 形式：[TRAVEL, ACTIVITY]、[TRAVEL, ACTIVITY, WAIT]、[ACTIVITY]、[ACTIVITY, WAIT]、[TRAVEL]、[WAIT]；WAIT 只能放在最后。创作候选存在时，ACTIVITY 可以替换为 {\"type\":\"DECORATE\",\"template\":\"候选targetId\"} 或 {\"type\":\"PROPOSE_BUILDING\",\"template\":\"候选targetId\"}。创作必须先到 GARDEN；建筑只提出等待主人确认的方案，不直接建造。\n");
            sb.append("- ACTIVITY 想指定具体家具/建筑时，只能填上面列出的 targetId；不要自造。\n");
            sb.append("- 只有服务端执行成功才等于做到；不要写“已经看过/已经到家”。\n");
            sb.append("- share 固定 false；不要输出任何额外字段。\n");
            return sb.toString();
        }

        private List<String> recentRepeats() {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (PetLifeEventVO event : events) {
                if (event.eventType() == null) continue;
                if (Set.of("TRAVEL", "ROOM_EDIT", "CHAT", "OFFLINE_NOTE", "MILESTONE").contains(event.eventType())) continue;
                counts.merge(event.eventType() + "(" + sceneName(event.scene()) + ")", 1, Integer::sum);
            }
            List<String> repeats = new ArrayList<>();
            counts.forEach((key, count) -> {
                if (count >= 2) repeats.add(key + "×" + count);
            });
            return repeats;
        }

        /** 给聊天层：只含真实位置、正在做的事、念头/计划状态与上一结果，不暴露模型内部推理。 */
        private void appendRecentActivities(StringBuilder sb) {
            for (PetLifeEventVO event : events) {
                if ("SHARED".equals(event.origin())) {
                    sb.append("\n最近共同活动：").append(event.title()).append("（").append(event.detail()).append("）\n");
                }
            }
        }

        public String chatContext() {
            StringBuilder sb = new StringBuilder();
            sb.append("真实位置：").append(sceneName(scene)).append("；状态：").append(stateLabel(actorState))
                    .append("；正在做：").append(activityLabel).append("。");
            if ("TRAVELING".equals(actorState) && targetScene != null) {
                sb.append("正在前往").append(sceneName(targetScene)).append("，尚未到达。");
            }
            if (thought != null) {
                sb.append("你最近形成的念头：").append(thought.text()).append("。");
            }
            if (plan != null) {
                sb.append("当前计划：").append(plan.goal()).append("（").append(plan.status())
                        .append("）。计划未执行完成前不要说已经做到。");
            }
            if (lastResultEvent != null) {
                sb.append("上一件真实发生的事：").append(lastResultEvent.title());
                if (lastResultEvent.detail() != null) sb.append("（").append(lastResultEvent.detail()).append("）");
                sb.append("。");
            }
            appendRecentActivities(sb);
            sb.append("聊天回答要与此一致；不要声称自己在别处或完成未发生的事。");
            return sb.toString();
        }
    }

    private final PersonaProvider persona;
    private final DailyReflectionStore reflections;
    private final MemorySources sources;
    private final PetMapper petMapper;
    private final PetRelationshipService relationshipService;
    private final PetMemoryService memoryService;
    private final PetLifeService lifeService;
    private final WorldRepository worldRepository;
    private final HomeLayoutProvider homeLayoutProvider;
    private final RoomMapper roomMapper;
    private final RoomPlacementMapper placementMapper;
    private final PixelComponentMapper componentMapper;
    private final LifeRepository lifeRepository;
    private final Clock clock;

    public LifeContextBuilder(PersonaProvider persona, PetMapper petMapper,
                              PetRelationshipService relationshipService, PetMemoryService memoryService,
                              PetLifeService lifeService, WorldRepository worldRepository,
                              HomeLayoutProvider homeLayoutProvider, RoomMapper roomMapper,
                              RoomPlacementMapper placementMapper, PixelComponentMapper componentMapper,
                              LifeRepository lifeRepository, Clock clock, MemorySources sources,
                              DailyReflectionStore reflections) {
        this.persona = persona;
        this.petMapper = petMapper;
        this.relationshipService = relationshipService;
        this.memoryService = memoryService;
        this.lifeService = lifeService;
        this.worldRepository = worldRepository;
        this.homeLayoutProvider = homeLayoutProvider;
        this.roomMapper = roomMapper;
        this.placementMapper = placementMapper;
        this.componentMapper = componentMapper;
        this.lifeRepository = lifeRepository;
        this.clock = clock;
        this.sources = sources;
        this.reflections = reflections;
    }

    /** 规划上下文；世界未初始化或没有宠物时返回 null，调用方必须诚实跳过。 */
    public BuiltContext buildForPlanning(long userId) {
        return build(userId, true);
    }

    public BuiltContext buildForChatPlanning(long userId) {
        return build(userId, false);
    }

    private BuiltContext build(long userId, boolean recallMemories) {
        long now = clock.millis();
        Pet pet = petMapper.selectOne(Wrappers.<Pet>lambdaQuery().eq(Pet::getUserId, userId));
        if (pet == null) return null;
        WorldState world = worldRepository.find(userId, false);
        if (world == null) return null;
        LifeRepository.Runtime runtime = lifeRepository.findRuntime(userId);
        PetRelationshipVO relationship = relationshipService.snapshot(userId);

        List<PetLifeEventVO> events = safeEvents(userId);
        String userRequest = runtime == null ? null : runtime.pendingRequest();
        var memories = recallMemories ? retrieveMemories(userId, events, userRequest)
                : List.<PetMemoryService.MemoryHit>of();
        Room room = roomMapper.selectOne(Wrappers.<Room>lambdaQuery().eq(Room::getUserId, userId));
        int roomVersion = room == null ? 0 : room.getVersion();
        List<TargetOption> targets = homeTargets(userId, room, world);
        targets = new ArrayList<>(targets);
        for (String template : com.pixroom.world.WorldService.creationOptions(world, clock.millis())) {
            String type = Set.of("shell", "pebbles").contains(template) ? "DECORATE" : "PROPOSE_BUILDING";
            targets.add(new TargetOption(template, "GARDEN", "创作候选", template, List.of(type)));
        }
        List<ActivityOption> activities = activityOptions(userId, world);

        LifeRepository.Thought thought = lifeRepository.findActiveThought(userId, now);
        LifeRepository.Plan plan = lifeRepository.findActivePlan(userId);
        Set<MemorySources.Ref> inherited = new LinkedHashSet<>();
        if (thought != null && !addAllowed(inherited, userId, "THOUGHT", thought.id())) thought = null;
        if (plan != null && !addAllowed(inherited, userId, "PLAN", plan.id())) plan = null;
        var reflection = reflections.context(userId);
        for (long id : reflection.eventIds()) inherited.add(new MemorySources.Ref("EVENT", id));
        Completion completion = lastCompletion(userId, events, now);
        var resolved = persona.resolve(pet);
        return new BuiltContext(userId, pet.getId(), pet.getName(), pet.getSpecies(),
                intValue(pet.getLevel(), 1), intValue(pet.getMood(), 70), intValue(pet.getEnergy(), 80),
                intValue(pet.getHunger(), 20), relationship,
                runtime == null ? 0 : runtime.contextRevision(),
                world.version, roomVersion,
                world.actor.scene, world.actor.state, world.actor.activity,
                world.actor.activityLabel, world.actor.targetScene,
                events, memories, targets, activities, thought, plan,
                completion.step, completion.event, userRequest,
                resolved.text() + reflection.text(), resolved.version(), now, Set.copyOf(inherited));
    }

    /** 聊天用上下文；允许世界尚未初始化（返回基础状态）。 */
    public BuiltContext buildForChat(long userId) {
        BuiltContext planning = buildForChatPlanning(userId);
        if (planning != null) return planning;
        long now = clock.millis();
        Pet pet = petMapper.selectOne(Wrappers.<Pet>lambdaQuery().eq(Pet::getUserId, userId));
        if (pet == null) return null;
        List<PetLifeEventVO> events = safeEvents(userId);
        LifeRepository.Runtime runtime = lifeRepository.findRuntime(userId);
        var resolved = persona.resolve(pet);
        return new BuiltContext(userId, pet.getId(), pet.getName(), pet.getSpecies(),
                intValue(pet.getLevel(), 1), intValue(pet.getMood(), 70), intValue(pet.getEnergy(), 80),
                intValue(pet.getHunger(), 20),
                relationshipService.snapshot(userId), runtime == null ? 0 : runtime.contextRevision(),
                0, 0, "HOME", "UNKNOWN", "休息中", "休息中", null,
                events, List.of(), List.of(), List.of(), null, null,
                null, null, null, resolved.text(), resolved.version(), now, Set.of());
    }

    private boolean addAllowed(Set<MemorySources.Ref> inherited, long userId, String type, long id) {
        var refs = sources.ownerSources(userId, type, id);
        if (!sources.allowed(userId, refs)) return false;
        inherited.addAll(refs);
        return true;
    }

    private List<PetLifeEventVO> safeEvents(long userId) {
        try {
            List<PetLifeEventVO> events = lifeService.recent(userId, 12);
            List<PetLifeEventVO> shared = sources.filterEvents(userId, lifeService.recentSharedActivities(userId));
            long cutoff = clock.millis() - 48 * 3_600_000L;
            List<PetLifeEventVO> result = new ArrayList<>();
            Set<Long> seen = new LinkedHashSet<>();
            // 最近共同活动只保留 48h 内最多 3 条；重复/超期/非 SHARED 的都不能进提示词。
            if (shared != null) {
                for (PetLifeEventVO event : shared) {
                    if (result.size() >= 3) break;
                    if (event.id() == null || !"SHARED".equals(event.origin())) continue;
                    if (event.occurredAt() == null
                            || event.occurredAt().atZone(ZONE).toInstant().toEpochMilli() < cutoff) continue;
                    if (seen.add(event.id())) result.add(event);
                }
            }
            if (events != null) {
                for (PetLifeEventVO event : events) {
                    if ("SHARED".equals(event.origin())) continue;
                    if (event.id() != null && !seen.add(event.id())) continue;
                    result.add(event);
                }
            }
            return sources.filterEvents(userId, result);
        } catch (Exception e) {
            log.warn("读取生活事件上下文失败 userId={} : {}", userId, e.getMessage());
            return List.of();
        }
    }

    private List<PetMemoryService.MemoryHit> retrieveMemories(long userId, List<PetLifeEventVO> events,
                                                              String userRequest) {
        StringBuilder query = new StringBuilder();
        for (int i = 0; i < Math.min(4, events.size()); i++) {
            PetLifeEventVO event = events.get(i);
            query.append(event.title()).append(' ');
            if (event.detail() != null) query.append(event.detail()).append(' ');
        }
        if (userRequest != null) query.append(userRequest);
        try {
            var hits = new ArrayList<>(memoryService.core(userId));
            if (!query.isEmpty()) {
                Set<Long> eventIds = new LinkedHashSet<>();
                for (var event : events) eventIds.add(event.id());
                memoryService.retrieve(userId, query.toString(), 6).stream()
                        .filter(hit -> sources.eventIds(userId, hit.id()).stream().noneMatch(eventIds::contains))
                        .forEach(hits::add);
            }
            return List.copyOf(hits);
        } catch (Exception e) {
            log.warn("读取记忆上下文失败 userId={} : {}", userId, e.getMessage());
            return List.of();
        }
    }

    private List<TargetOption> homeTargets(long userId, Room room, WorldState world) {
        if (room == null) return List.of();
        List<TargetOption> targets = new ArrayList<>();
        try {
            WorldState.Scene home = homeLayoutProvider.load(userId);
            Map<Long, Set<String>> activitiesByComponent = new LinkedHashMap<>();
            for (WorldState.Hotspot hotspot : home.hotspots) {
                if (hotspot.componentId() == null) continue;
                if (!ACTIVITY_TYPES.contains(hotspot.type())) continue;
                activitiesByComponent.computeIfAbsent(hotspot.componentId(), key -> new LinkedHashSet<>())
                        .add(hotspot.type());
            }
            List<RoomPlacement> placements = placementMapper.selectList(Wrappers.<RoomPlacement>lambdaQuery()
                    .eq(RoomPlacement::getRoomId, room.getId())
                    .orderByAsc(RoomPlacement::getY, RoomPlacement::getX));
            for (RoomPlacement placement : placements) {
                Set<String> activities = activitiesByComponent.get(placement.getComponentId());
                if (activities == null || activities.isEmpty()) continue;
                PixelComponent component = componentMapper.selectById(placement.getComponentId());
                if (component == null) continue;
                targets.add(new TargetOption("room:" + placement.getId(), "HOME", "家具",
                        component.getName(), List.copyOf(activities)));
                if (targets.size() >= 20) break;
            }
        } catch (Exception e) {
            log.warn("读取小屋目标失败 userId={} : {}", userId, e.getMessage());
        }
        // 花园里真实存在、可互动的建筑也作为可选目标；ID 来自世界聚合，稳定且需权限校验。
        for (WorldState.Placement placement : world.placements) {
            if (!placement.active || !"BUILDING".equals(placement.kind)) continue;
            List<String> activities = "reading_pavilion".equals(placement.template)
                    ? List.of("READ") : List.of("STARGAZE");
            targets.add(new TargetOption("world:" + placement.id, "GARDEN", "建筑",
                    placement.name, activities));
            if (targets.size() >= 24) break;
        }
        return targets;
    }

    private List<ActivityOption> activityOptions(long userId, WorldState world) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> scenes = List.of("HOME", "GARDEN", "BEACH");
        try {
            WorldState.Scene home = homeLayoutProvider.load(userId);
            for (String scene : scenes) {
                WorldState.Scene loaded = scene.equals("HOME") ? home : outdoor(scene, world);
                for (WorldState.Hotspot hotspot : loaded.hotspots) {
                    if (!ACTIVITY_TYPES.contains(hotspot.type())) continue;
                    counts.merge(scene + ":" + hotspot.type(), 1, Integer::sum);
                }
            }
        } catch (Exception e) {
            log.warn("读取活动目录失败 userId={} : {}", userId, e.getMessage());
        }
        List<ActivityOption> options = new ArrayList<>();
        counts.forEach((key, count) -> {
            String[] parts = key.split(":", 2);
            options.add(new ActivityOption(parts[0], parts[1],
                    ACTIVITY_NAMES.getOrDefault(parts[1], parts[1]), count));
        });
        options.sort(Comparator.comparing(ActivityOption::scene));
        return options;
    }

    private static WorldState.Scene outdoor(String scene, WorldState world) {
        // 只读活动目录：复用世界布局生成器，避免复制热点规则。
        return com.pixroom.world.WorldLayouts.outdoor(scene, world);
    }

    private Completion lastCompletion(long userId, List<PetLifeEventVO> events, long now) {
        LifeRepository.Plan latest = lifeRepository.findLatestPlan(userId);
        if (latest == null || latest.active()) return new Completion(null, null);
        List<LifeRepository.Step> steps = lifeRepository.findSteps(latest.id());
        LifeRepository.Step resultStep = null;
        for (int i = steps.size() - 1; i >= 0; i--) {
            if (steps.get(i).resultEventId() != null) {
                resultStep = steps.get(i);
                break;
            }
        }
        if (resultStep == null) return new Completion(null, null);
        for (PetLifeEventVO event : events) {
            if (event.id().equals(resultStep.resultEventId())) {
                return new Completion(resultStep, event);
            }
        }
        return new Completion(resultStep, null);
    }

    private record Completion(LifeRepository.Step step, PetLifeEventVO event) {
    }

    private static int intValue(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    private static String safeLabel(String activity) {
        return ACTIVITY_NAMES.getOrDefault(activity, activity == null ? "休息中" : activity);
    }

    public static String sceneName(String code) {
        return SCENE_NAMES.getOrDefault(code == null ? "HOME" : code, "小屋");
    }

    public static String activityName(String type) {
        return ACTIVITY_NAMES.getOrDefault(type, type == null ? "活动" : type);
    }

    private static String stateLabel(String state) {
        return switch (state == null ? "IDLE" : state) {
            case "TRAVELING" -> "在路上";
            case "ACTING" -> "正在做事";
            case "SLEEPING" -> "在睡觉";
            default -> "空闲";
        };
    }

    private static String time(long millis) {
        return ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), ZONE).format(TIME);
    }
}
