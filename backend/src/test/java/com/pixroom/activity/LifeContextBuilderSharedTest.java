package com.pixroom.activity;

import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.life.LifeContextBuilder;
import com.pixroom.life.LifeRepository;
import com.pixroom.life.PersonaProvider;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.PetRelationshipService;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.room.mapper.RoomPlacementMapper;
import com.pixroom.world.HomeLayoutProvider;
import com.pixroom.world.WorldRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 共同活动事件进入规划/聊天上下文：48h、最多 3 条、不重复。 */
class LifeContextBuilderSharedTest {

    private static final long USER = 1L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Test
    void sharedEventsEnterPlanningAndChatContextCappedAndFresh() {
        long now = Instant.parse("2026-11-07T03:20:00Z").toEpochMilli();
        Clock clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC);

        PersonaProvider persona = mock(PersonaProvider.class);
        PetMapper petMapper = mock(PetMapper.class);
        PetRelationshipService relationships = mock(PetRelationshipService.class);
        PetMemoryService memories = mock(PetMemoryService.class);
        PetLifeService life = mock(PetLifeService.class);
        LifeRepository repository = mock(LifeRepository.class);

        Pet pet = new Pet();
        pet.setId(1L);
        pet.setUserId(USER);
        pet.setName("小鲸");
        pet.setSpecies("WHALE");
        when(petMapper.selectOne(any())).thenReturn(pet);
        when(persona.resolve(pet)).thenReturn(new PersonaProvider.Resolved("你是小鲸，温柔、好奇。", "xiaojing-v1"));
        when(relationships.snapshot(USER)).thenReturn(new PetRelationshipVO(30, 18, 12, 0, 60, 2, 3));
        when(memories.retrieve(anyLong(), anyString(), anyInt())).thenReturn(List.of());

        PetLifeEventVO shared = event(901L, "SHARED", "一起听歌 · 夜曲", now - 3_600_000L);
        PetLifeEventVO sharedRead = event(902L, "SHARED", "一起读书 · 小王子", now - 2 * 3_600_000L);
        PetLifeEventVO sharedStale = event(904L, "SHARED", "五十小时前的旧事", now - 50 * 3_600_000L);
        PetLifeEventVO sharedStar = event(903L, "SHARED", "一起看星星 · 仙后座", now - 4 * 3_600_000L);
        PetLifeEventVO sharedFourth = event(905L, "SHARED", "第四条共同活动", now - 30 * 60_000L);
        when(life.recentSharedActivities(USER))
                .thenReturn(List.of(shared, sharedRead, sharedStale, sharedStar, sharedFourth));
        // 同一批事件可能同时出现在普通事件里：SHARED 不能重复出现，普通事件也不能重复计数。
        PetLifeEventVO world = event(950L, "WORLD", "房间换了新样子", now - 600_000L);
        when(life.recent(USER, 12)).thenReturn(List.of(shared, world, world));

        LifeContextBuilder builder = new LifeContextBuilder(persona, petMapper, relationships, memories, life,
                mock(WorldRepository.class), mock(HomeLayoutProvider.class), mock(RoomMapper.class),
                mock(RoomPlacementMapper.class), mock(PixelComponentMapper.class), repository, clock,
                com.pixroom.pet.MemoryTestSupport.passingSources(), com.pixroom.pet.MemoryTestSupport.emptyReflections());
        LifeContextBuilder.BuiltContext context = builder.buildForChat(USER);

        assertThat(context).isNotNull();
        String planning = context.planningPrompt();
        assertThat(planning)
                .contains("eventId=901").contains("一起听歌 · 夜曲")
                .contains("eventId=902").contains("一起读书 · 小王子")
                .contains("eventId=903").contains("一起看星星 · 仙后座")
                .contains("eventId=950").contains("房间换了新样子")
                .doesNotContain("五十小时前的旧事")
                .doesNotContain("第四条共同活动");
        assertThat(count(planning, "eventId=901")).isEqualTo(1);
        assertThat(count(planning, "eventId=950")).isEqualTo(1);

        String chat = context.chatContext();
        assertThat(chat)
                .contains("最近共同活动：一起听歌 · 夜曲")
                .contains("最近共同活动：一起读书 · 小王子")
                .contains("最近共同活动：一起看星星 · 仙后座")
                .doesNotContain("五十小时前的旧事")
                .doesNotContain("第四条共同活动");
        assertThat(count(chat, "最近共同活动：")).isEqualTo(3);
    }

    private static PetLifeEventVO event(long id, String origin, String title, long epochMillis) {
        LocalDateTime occurredAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZONE);
        return new PetLifeEventVO(id, "HOME", "LISTEN", origin, title, title + "的细节", null, occurredAt);
    }

    private static int count(String text, String needle) {
        int total = 0;
        for (int index = text.indexOf(needle); index >= 0; index = text.indexOf(needle, index + needle.length())) {
            total++;
        }
        return total;
    }
}
