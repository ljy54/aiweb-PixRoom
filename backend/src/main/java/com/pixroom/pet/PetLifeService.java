package com.pixroom.pet;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.common.exception.ApiException;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetLifeEvent;
import com.pixroom.pet.mapper.PetLifeEventMapper;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.room.entity.Room;
import com.pixroom.room.entity.RoomPlacement;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.room.mapper.RoomPlacementMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 小鲸真实生活事件：动作、探索、布置、第一次和聊天。
 * 事件是“小鲸的一天”和聊天上下文的唯一事实源；记忆是它的派生层，用户日记仍由用户自己写。
 */
@Service
public class PetLifeService {

    private static final Logger log = LoggerFactory.getLogger(PetLifeService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_LIMIT = 100;

    private final PetMapper petMapper;
    private final PetLifeEventMapper eventMapper;
    private final RoomMapper roomMapper;
    private final RoomPlacementMapper placementMapper;
    private final PixelComponentMapper componentMapper;
    private final PetWorldMemoryService worldMemoryService;
    private final WorldSouvenirService souvenirService;

    public PetLifeService(PetMapper petMapper, PetLifeEventMapper eventMapper,
                          RoomMapper roomMapper, RoomPlacementMapper placementMapper,
                          PixelComponentMapper componentMapper, PetWorldMemoryService worldMemoryService,
                          WorldSouvenirService souvenirService) {
        this.petMapper = petMapper;
        this.eventMapper = eventMapper;
        this.roomMapper = roomMapper;
        this.placementMapper = placementMapper;
        this.componentMapper = componentMapper;
        this.worldMemoryService = worldMemoryService;
        this.souvenirService = souvenirService;
    }

    @Transactional
    public PetLifeEventVO recordAction(long userId, String action) {
        Pet pet = requirePet(userId);
        String title;
        String detail;
        String firstTitle;
        switch (action) {
            case "FEED" -> {
                title = "喂了小鲸";
                detail = "小鲸吃得饱饱的。";
                firstTitle = "第一次喂小鲸";
            }
            case "PET" -> {
                title = "摸了摸小鲸";
                detail = "小鲸蹭了蹭你的手心。";
                firstTitle = "第一次摸小鲸";
            }
            case "PLAY" -> {
                title = "陪小鲸玩了一会儿";
                detail = "小鲸追着小球玩了一圈。";
                firstTitle = "第一次陪小鲸玩";
            }
            default -> {
                return null;
            }
        }
        LocalDateTime now = now();
        var event = recordForPet(pet, "HOME", action, "ACTION", title, detail, null,
                "ACTION:" + action + ":" + today(), now);
        recordFirstForPet(pet, action, firstTitle, null, now);
        return event;
    }

    @Transactional
    public void recordRoomEdit(long userId, int version) {
        // 房间保存不应因为没有宠物而失败；没有宠物时只是没有生活事件
        Pet pet = petMapper.selectOne(Wrappers.<Pet>lambdaQuery().eq(Pet::getUserId, userId));
        if (pet == null) {
            return;
        }
        LocalDateTime now = now();
        recordForPet(pet, "HOME", "ROOM_EDIT", "SYSTEM", "房间换了新样子",
                "你重新布置了房间（版本 v" + version + "）。", null,
                "ROOM_EDIT:" + today(), now);
        recordFirstForPet(pet, "ROOM_EDIT", "第一次重新布置房间", null, now);
    }

    @Transactional
    public void recordChat(long userId) {
        Pet pet = requirePet(userId);
        LocalDateTime now = now();
        recordForPet(pet, "HOME", "CHAT", "ACTION", "今天和我说了话",
                "你来找我说话了。", null, "CHAT:" + today(), now);
        recordFirstForPet(pet, "CHAT", "第一次和小鲸说话", "你说了第一句话。", now);
    }

    @Transactional
    public PetLifeEventVO recordExplore(long userId, long componentId) {
        Pet pet = requirePet(userId);
        Room room = roomMapper.selectOne(Wrappers.<Room>lambdaQuery()
                .eq(Room::getUserId, userId)
                .last("limit 1"));
        if (room == null) {
            throw ApiException.notFound("房间不存在");
        }
        Long placed = placementMapper.selectCount(Wrappers.<RoomPlacement>lambdaQuery()
                .eq(RoomPlacement::getRoomId, room.getId())
                .eq(RoomPlacement::getComponentId, componentId));
        if (placed == null || placed == 0) {
            throw ApiException.badRequest("这个物件不在你的房间里");
        }
        PixelComponent component = componentMapper.selectById(componentId);
        String name = component == null ? "房间里的物件" : component.getName();
        String title = "在「" + name + "」旁边待了一会儿";
        String detail = "小鲸走到" + name + "旁边，认真看了看。";
        return recordForPet(pet, "HOME", "EXPLORE", "CLIENT", title, detail, componentId,
                "EXPLORE:" + componentId + ":" + today(), now());
    }

    @Transactional
    public void recordFirst(long userId, String key, String title, String detail) {
        Pet pet = requirePet(userId);
        recordFirstForPet(pet, key, title, detail, now());
    }

    /** Only trusted server activities call this method; clients cannot submit arbitrary world facts. */
    @Transactional
    public PetLifeEventVO recordWorldEvent(long userId, String scene, String eventType,
                                          String title, String detail, String dedupeKey) {
        if (!List.of("HOME", "GARDEN", "BEACH").contains(scene)) {
            throw ApiException.badRequest("场景不存在");
        }
        Pet pet = requirePet(userId);
        EventRecord record = recordForPetResult(pet, scene, eventType, "WORLD", title, detail,
                null, dedupeKey, now());
        PetLifeEventVO event = record.event();
        worldMemoryService.syncEvent(userId, event.id());
        if ("COLLECT_SHELL".equals(eventType)) souvenirService.ensureShell(userId);
        if (record.created()) recoverEnergyAfterActivity(pet, eventType);
        return event;
    }

    @Transactional
    public void invalidateWorldObjectMemory(long userId, String marker) {
        worldMemoryService.invalidateObjectMemory(userId, marker);
    }

    public List<PetLifeEventVO> recent(long userId, int limit) {
        return recentEntities(userId, limit).stream().map(PetLifeEventVO::from).toList();
    }

    @Transactional
    public PetLifeEventVO recordSharedActivity(long userId, long activityId, String kind, String scene,
                                               String title, String reflection) {
        return recordForPet(requirePet(userId), scene, kind, "SHARED", title, reflection, null,
                kind + ":" + activityId, now());
    }

    public List<PetLifeEventVO> recentSharedActivities(long userId) {
        return eventMapper.selectList(Wrappers.<PetLifeEvent>lambdaQuery()
                        .eq(PetLifeEvent::getUserId, userId)
                        .eq(PetLifeEvent::getOrigin, "SHARED")
                        .ge(PetLifeEvent::getOccurredAt, now().minusHours(48))
                        .orderByDesc(PetLifeEvent::getOccurredAt, PetLifeEvent::getId)
                        .last("LIMIT 3"))
                .stream().map(PetLifeEventVO::from).toList();
    }

    public List<PetLifeEvent> recentEntities(long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(MAX_LIMIT, limit));
        return eventMapper.selectList(Wrappers.<PetLifeEvent>lambdaQuery()
                .eq(PetLifeEvent::getUserId, userId)
                .orderByDesc(PetLifeEvent::getOccurredAt, PetLifeEvent::getId)
                .last("limit " + safeLimit));
    }

    public List<PetLifeEventVO> today(long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(MAX_LIMIT, limit));
        LocalDateTime start = today().atStartOfDay();
        return eventMapper.selectList(Wrappers.<PetLifeEvent>lambdaQuery()
                        .eq(PetLifeEvent::getUserId, userId)
                        .ge(PetLifeEvent::getOccurredAt, start)
                        .lt(PetLifeEvent::getOccurredAt, start.plusDays(1))
                        .orderByDesc(PetLifeEvent::getOccurredAt, PetLifeEvent::getId)
                        .last("limit " + safeLimit))
                .stream().map(PetLifeEventVO::from).toList();
    }

    public List<PetLifeEventVO> byDate(long userId, LocalDate date) {
        LocalDate day = date == null ? today() : date;
        LocalDateTime start = day.atStartOfDay();
        return eventMapper.selectList(Wrappers.<PetLifeEvent>lambdaQuery()
                        .eq(PetLifeEvent::getUserId, userId)
                        .ge(PetLifeEvent::getOccurredAt, start)
                        .lt(PetLifeEvent::getOccurredAt, start.plusDays(1))
                        .orderByAsc(PetLifeEvent::getOccurredAt, PetLifeEvent::getId))
                .stream().map(PetLifeEventVO::from).toList();
    }

    private void recordFirstForPet(Pet pet, String key, String title, String detail, LocalDateTime now) {
        recordForPet(pet, "HOME", "MILESTONE", "SYSTEM", title, detail, null,
                "FIRST:" + key, now);
    }

    private PetLifeEventVO recordForPet(Pet pet, String scene, String eventType, String origin,
                                        String title, String detail, Long componentId,
                                        String dedupeKey, LocalDateTime occurredAt) {
        return recordForPetResult(pet, scene, eventType, origin, title, detail, componentId,
                dedupeKey, occurredAt).event();
    }

    /** 事件本身 + 是否真的新写入：休息回精力等奖励只应在首次落库时结算，重放不重复加。 */
    private record EventRecord(PetLifeEventVO event, boolean created) {
    }

    private EventRecord recordForPetResult(Pet pet, String scene, String eventType, String origin,
                                           String title, String detail, Long componentId,
                                           String dedupeKey, LocalDateTime occurredAt) {
        LocalDateTime time = occurredAt == null ? now() : occurredAt;
        String key = dedupeKey == null ? sha256(eventType + "|" + title + "|" + time.toLocalDate()) : dedupeKey;
        PetLifeEvent existing = find(pet.getUserId(), key);
        if (existing != null) {
            log.debug("life event deduped userId={} key={}", pet.getUserId(), key);
            return new EventRecord(PetLifeEventVO.from(existing), false);
        }
        PetLifeEvent row = new PetLifeEvent();
        row.setUserId(pet.getUserId());
        row.setPetId(pet.getId());
        row.setScene(scene == null || scene.isBlank() ? "HOME" : scene);
        row.setEventType(eventType == null ? "EVENT" : eventType.toUpperCase());
        row.setOrigin(origin == null ? "SYSTEM" : origin.toUpperCase());
        row.setTitle(clip(title, 80));
        row.setDetail(clip(detail, 300));
        row.setComponentId(componentId);
        row.setDedupeKey(key);
        row.setMemoryState("WORLD".equals(origin) ? "PENDING" : "SKIPPED");
        row.setOccurredAt(time);
        row.setCreatedAt(time);
        try {
            eventMapper.insert(row);
        } catch (DuplicateKeyException duplicate) {
            PetLifeEvent raced = find(pet.getUserId(), key);
            if (raced == null) {
                throw duplicate;
            }
            return new EventRecord(PetLifeEventVO.from(raced), false);
        }
        log.debug("life event recorded userId={} type={} key={}", pet.getUserId(), row.getEventType(), key);
        return new EventRecord(PetLifeEventVO.from(row), true);
    }

    /** 休息和睡觉会让精力真的回来；其它世界活动不改变精力。 */
    private void recoverEnergyAfterActivity(Pet pet, String eventType) {
        int gain = switch (eventType) {
            case "REST" -> PetStateCalculator.REST_ENERGY_GAIN;
            case "SLEEP" -> PetStateCalculator.SLEEP_ACTIVITY_ENERGY_GAIN;
            default -> 0;
        };
        if (gain <= 0 || pet.getEnergy() == null || pet.getEnergy() >= 100) return;
        int next = PetStateCalculator.recoverEnergy(pet.getEnergy(), gain);
        if (next <= pet.getEnergy()) return;
        // 只写精力列：世界结算与宠物页的动作可能并发，不能整行覆盖。
        Pet patch = new Pet();
        patch.setId(pet.getId());
        patch.setEnergy(next);
        patch.setUpdatedAt(LocalDateTime.now(ZONE));
        petMapper.updateById(patch);
        pet.setEnergy(next);
    }

    private PetLifeEvent find(long userId, String key) {
        return eventMapper.selectOne(Wrappers.<PetLifeEvent>lambdaQuery()
                .eq(PetLifeEvent::getUserId, userId)
                .eq(PetLifeEvent::getDedupeKey, key)
                .last("limit 1"));
    }

    private Pet requirePet(long userId) {
        Pet pet = petMapper.selectOne(Wrappers.<Pet>lambdaQuery().eq(Pet::getUserId, userId));
        if (pet == null) {
            throw ApiException.notFound("宠物不存在");
        }
        return pet;
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                out.append(String.format("%02x", b));
            }
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }
}
