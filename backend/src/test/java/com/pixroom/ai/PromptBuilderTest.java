package com.pixroom.ai;

import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import com.pixroom.pet.vo.PetVO;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptBuilderTest {

    @Test
    void worldContextIsIncludedAlongsideHistoryAsCurrentState() {
        PetVO pet = new PetVO(1L, "小鲸", "WHALE", Map.of(), 1, 0, 100,
                80, 70, 20, LocalDateTime.now());
        String prompt = new PromptBuilder().systemPrompt(pet, List.of(), List.of(), null,
                List.of(), "当前地点：海边；当前活动：看海浪。已建成：阅读亭。");
        assertTrue(prompt.contains("当前地点：海边"));
        assertTrue(prompt.contains("当前活动：看海浪"));
    }

    @Test
    void promptContainsRankedMemoriesAndRelationship() {
        PromptBuilder builder = new PromptBuilder();
        PetVO pet = new PetVO(1L, "小鲸", "WHALE", Map.of(), 3, 120, 80,
                80, 70, 20, LocalDateTime.now());
        PetMemoryService.MemoryHit memory = new PetMemoryService.MemoryHit(
                7L, "PREFERENCE", "主人喜欢草莓蛋糕", 5, LocalDateTime.now(), 0.9);
        PetRelationshipVO relationship = new PetRelationshipVO(30, 18, 24, 0, 60, 8, 3);

        String prompt = builder.systemPrompt(pet, List.of("草莓蛋糕"), List.of(memory), relationship, List.of());

        assertTrue(prompt.contains("主人的偏好 \"主人喜欢草莓蛋糕\""));
        assertTrue(prompt.contains("重要"));
        assertTrue(prompt.contains("亲密度 30"));
        assertTrue(prompt.contains("8 小时"));
    }

    @Test
    void promptContainsTodayLifeEventsWithoutTreatingThemAsUserFacts() {
        PromptBuilder builder = new PromptBuilder();
        PetVO pet = new PetVO(1L, "小鲸", "WHALE", Map.of(), 3, 120, 80,
                80, 70, 20, LocalDateTime.now());
        PetLifeEventVO event = new PetLifeEventVO(11L, "HOME", "FEED", "ACTION",
                "喂了小鲸", "小鲸吃得饱饱的", null,
                LocalDateTime.of(2026, 11, 4, 21, 5));

        String prompt = builder.systemPrompt(pet, List.of(), List.of(), null, List.of(event));

        assertTrue(prompt.contains("今天真实发生的事"));
        assertTrue(prompt.contains("21:05 喂了小鲸"));
        assertTrue(prompt.contains("不要扩写成主人没说过的话"));
    }
}
