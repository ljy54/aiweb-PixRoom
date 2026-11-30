package com.pixroom.pet;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.exception.ApiException;
import com.pixroom.life.LifeRuntimeService;
import com.pixroom.pet.dto.MemoryCreateRequest;
import com.pixroom.pet.dto.PetActionRequest;
import com.pixroom.pet.dto.PetUpdateRequest;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetActionLog;
import com.pixroom.pet.mapper.PetActionLogMapper;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.vo.PetActionVO;
import com.pixroom.pet.vo.PetMemoryVO;
import com.pixroom.pet.vo.PetVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class PetService {

    private record ActionSpec(long cooldownSeconds, String message) {
    }

    private static final Map<String, ActionSpec> ACTIONS = Map.of(
            "FEED", new ActionSpec(30, "小鲸开心地吃完了，肚子饱饱的"),
            "PET", new ActionSpec(10, "小鲸蹭了蹭你的手心"),
            "PLAY", new ActionSpec(60, "小鲸追着小球玩了一圈")
    );

    private final PetMapper petMapper;
    private final PetActionLogMapper actionLogMapper;
    private final ObjectMapper objectMapper;
    private final PetMemoryService memoryService;
    private final PetRelationshipService relationshipService;
    private final PetLifeService lifeService;
    private final LifeRuntimeService lifeRuntimeService;

    public PetService(PetMapper petMapper, PetActionLogMapper actionLogMapper, ObjectMapper objectMapper,
                      PetMemoryService memoryService, PetRelationshipService relationshipService,
                      PetLifeService lifeService, LifeRuntimeService lifeRuntimeService) {
        this.petMapper = petMapper;
        this.actionLogMapper = actionLogMapper;
        this.objectMapper = objectMapper;
        this.memoryService = memoryService;
        this.relationshipService = relationshipService;
        this.lifeService = lifeService;
        this.lifeRuntimeService = lifeRuntimeService;
    }

    public PetVO getOwned(long userId) {
        Pet pet = requireOwned(userId);
        LocalDateTime now = LocalDateTime.now();
        PetStateCalculator.applyDecay(pet, now);
        petMapper.updateById(pet);
        return toVO(pet);
    }

    @Transactional
    public PetVO setForm(long userId, String form) {
        if (!"WHALE".equals(form) && !"HUMANOID".equals(form)) throw ApiException.badRequest("无效的宠物形态");
        Pet pet = requireOwned(userId);
        if (!form.equals(pet.getForm())) {
            // Update only appearance columns: concurrent life ticks cannot be overwritten.
            petMapper.update(null, Wrappers.<Pet>lambdaUpdate().eq(Pet::getId, pet.getId())
                    .set(Pet::getForm, form).set(Pet::getAppearanceJson, null)
                    .set(Pet::getUpdatedAt, LocalDateTime.now()));
            pet.setForm(form); pet.setAppearanceJson(null);
        }
        return toVO(pet);
    }

    @Transactional
    public PetPersona setPersona(long userId, PetPersona input) {
        PetPersona persona = PetPersona.validate(input);
        Pet pet = requireOwned(userId);
        try {
            petMapper.update(null, Wrappers.<Pet>lambdaUpdate().eq(Pet::getId,pet.getId())
                    .set(Pet::getPersonaJson, persona == null ? null : objectMapper.writeValueAsString(persona))
                    .set(Pet::getUpdatedAt,LocalDateTime.now()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw ApiException.badRequest("人设格式错误"); }
        lifeRuntimeService.userChanged(userId, "persona-edit");
        return persona;
    }

    public PetPersona persona(Pet pet) {
        try { return pet.getPersonaJson() == null ? null : objectMapper.readValue(pet.getPersonaJson(),PetPersona.class); }
        catch (Exception e) { return null; }
    }

    public Pet requireOwned(long userId) {
        Pet pet = petMapper.selectOne(Wrappers.<Pet>lambdaQuery().eq(Pet::getUserId, userId));
        if (pet == null) {
            throw ApiException.notFound("宠物不存在");
        }
        return pet;
    }

    @Transactional
    public PetActionVO act(long userId, PetActionRequest request) {
        String action = request.action().toUpperCase();
        ActionSpec spec = ACTIONS.get(action);
        if (spec == null) {
            throw ApiException.badRequest("不支持的动作");
        }
        Pet pet = requireOwned(userId);
        LocalDateTime now = LocalDateTime.now();
        PetStateCalculator.applyDecay(pet, now);

        LocalDateTime lastAt = switch (action) {
            case "FEED" -> pet.getLastFeedAt();
            case "PET" -> pet.getLastPetAt();
            default -> pet.getLastPlayAt();
        };
        if (PetStateCalculator.isCooling(lastAt, now, spec.cooldownSeconds())) {
            throw new ApiException(42901, 429, "动作还在冷却中",
                    Map.of("cooldownUntil", PetStateCalculator.cooldownUntil(lastAt, spec.cooldownSeconds())));
        }
        if ("PLAY".equals(action) && pet.getEnergy() < 10) {
            throw ApiException.badRequest("小鲸太累了，先让它休息一会儿吧");
        }

        switch (action) {
            case "FEED" -> {
                pet.setHunger(PetStateCalculator.clamp(pet.getHunger() - 25));
                pet.setMood(PetStateCalculator.clamp(pet.getMood() + 5));
                pet.setExp(pet.getExp() + 2);
                pet.setLastFeedAt(now);
            }
            case "PET" -> {
                pet.setMood(PetStateCalculator.clamp(pet.getMood() + 3));
                pet.setExp(pet.getExp() + 1);
                pet.setLastPetAt(now);
            }
            default -> {
                pet.setEnergy(PetStateCalculator.clamp(pet.getEnergy() - 10));
                pet.setMood(PetStateCalculator.clamp(pet.getMood() + 8));
                pet.setExp(pet.getExp() + 3);
                pet.setLastPlayAt(now);
            }
        }
        pet.setLevel(PetStateCalculator.levelForExp(pet.getExp()));
        pet.setLastTickAt(now);
        petMapper.updateById(pet);

        PetActionLog log = new PetActionLog();
        log.setPetId(pet.getId());
        log.setUserId(userId);
        log.setAction(action);
        log.setDeltaExp("FEED".equals(action) ? 2 : "PET".equals(action) ? 1 : 3);
        log.setCreatedAt(now);
        actionLogMapper.insert(log);
        relationshipService.touchAction(userId, action);
        var event = lifeService.recordAction(userId, action);
        if (event != null) memoryService.recordAction(userId, action, event.id());
        lifeRuntimeService.userChanged(userId, "pet-action");

        return new PetActionVO(toVO(pet), spec.message(), PetStateCalculator.cooldownUntil(now, spec.cooldownSeconds()));
    }

    @Transactional
    public PetVO update(long userId, PetUpdateRequest request) {
        Pet pet = requireOwned(userId);
        if (request.name() != null && !request.name().isBlank()) {
            pet.setName(request.name().trim());
        }
        if (request.palette() != null && !request.palette().isEmpty()) {
            validatePalette(request.palette());
            try {
                pet.setPaletteJson(objectMapper.writeValueAsString(request.palette()));
            } catch (Exception e) {
                throw ApiException.badRequest("配色格式不正确");
            }
        }
        pet.setUpdatedAt(LocalDateTime.now());
        petMapper.updateById(pet);
        return toVO(pet);
    }

    public List<PetMemoryVO> listMemories(long userId) {
        return memoryService.listMemories(userId);
    }

    public PetMemoryVO addMemory(long userId, MemoryCreateRequest request) {
        return memoryService.addUserMemory(userId, request);
    }

    public void deleteMemory(long userId, long memoryId) {
        memoryService.deleteMemory(userId, memoryId);
    }

    public PetVO toVO(Pet pet) {
        Map<String, String> palette;
        try {
            palette = objectMapper.readValue(pet.getPaletteJson(), new TypeReference<>() {
            });
        } catch (Exception e) {
            palette = Map.of();
        }
        int exp = pet.getExp() == null ? 0 : pet.getExp();
        return new PetVO(pet.getId(), pet.getName(), pet.getSpecies(), palette,
                pet.getLevel(), exp, Math.max(0, 100 - exp % 100),
                pet.getMood(), pet.getEnergy(), pet.getHunger(), pet.getLastTickAt(),
                "HUMANOID".equals(pet.getForm()) ? "HUMANOID" : "WHALE",
                Map.of(), persona(pet));
    }

    private void validatePalette(Map<String, String> palette) {
        if (palette.size() > 8) {
            throw ApiException.badRequest("配色数量过多");
        }
        for (String value : palette.values()) {
            if (value == null || !value.matches("^#[0-9a-fA-F]{6}$")) {
                throw ApiException.badRequest("颜色需为 #RRGGBB 格式");
            }
        }
    }
}
