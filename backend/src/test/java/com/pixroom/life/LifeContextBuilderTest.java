package com.pixroom.life;

import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.PetRelationshipService;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.vo.PetRelationshipVO;
import com.pixroom.room.entity.Room;
import com.pixroom.room.entity.RoomPlacement;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.room.mapper.RoomPlacementMapper;
import com.pixroom.world.HomeLayoutProvider;
import com.pixroom.world.WorldRepository;
import com.pixroom.world.WorldState;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LifeContextBuilderTest {

    private final long now = Instant.parse("2026-11-05T03:20:00Z").toEpochMilli();

    @Test
    void planningContextContainsRealWorldEventsMemoriesAndTargetsButChatExposesLess() {
        PersonaProvider persona = mock(PersonaProvider.class);
        when(persona.resolve(org.mockito.ArgumentMatchers.any())).thenReturn(
                new PersonaProvider.Resolved("你是小鲸，温柔、好奇。", "xiaojing-v1"));
        PetMapper petMapper = mock(PetMapper.class);
        when(petMapper.selectOne(any())).thenReturn(pet());
        PetRelationshipService relationship = mock(PetRelationshipService.class);
        when(relationship.snapshot(1L)).thenReturn(new PetRelationshipVO(30, 18, 12, 0, 60, 2, 3));
        PetMemoryService memoryService = mock(PetMemoryService.class);
        when(memoryService.retrieve(anyLong(), any(), anyInt())).thenReturn(List.of(
                new PetMemoryService.MemoryHit(18L, "PREFERENCE", "主人喜欢暖色的小灯", 4,
                        LocalDateTime.of(2026, 11, 3, 20, 0), 0.9)));
        PetLifeService life = mock(PetLifeService.class);
        when(life.recent(1L, 12)).thenReturn(List.of(
                LifeTestSupport.event(321L, "HOME", "ROOM_EDIT", "房间换了新样子"),
                LifeTestSupport.event(320L, "BEACH", "WATCH_WAVES", "小鲸听海看浪")));
        WorldRepository worlds = mock(WorldRepository.class);
        when(worlds.find(1L, false)).thenReturn(world());
        HomeLayoutProvider home = mock(HomeLayoutProvider.class);
        when(home.load(1L)).thenReturn(homeScene());
        RoomMapper rooms = mock(RoomMapper.class);
        Room room = new Room();
        room.setId(5L);
        room.setVersion(12);
        when(rooms.selectOne(any())).thenReturn(room);
        RoomPlacementMapper placements = mock(RoomPlacementMapper.class);
        RoomPlacement placement = new RoomPlacement();
        placement.setId(67L);
        placement.setRoomId(5L);
        placement.setComponentId(67L);
        when(placements.selectList(any())).thenReturn(List.of(placement));
        PixelComponentMapper components = mock(PixelComponentMapper.class);
        PixelComponent light = new PixelComponent();
        light.setId(67L);
        light.setName("暖色落地灯");
        when(components.selectById(67L)).thenReturn(light);
        LifeRepository repository = mock(LifeRepository.class);
        when(repository.findRuntime(1L)).thenReturn(new LifeRepository.Runtime(1L, true, 7, now,
                null, null, null, null, now, 24, "NORMAL", null, null, now, now));
        when(repository.findActiveThought(1L, now)).thenReturn(new LifeRepository.Thought(3L, 1L,
                "想回去看看那盏新灯。", "INTENTION", null, "ACTIVE", "MODEL", "xiaojing-v1",
                now - 60_000, now + 3_600_000));
        when(repository.findActivePlan(1L)).thenReturn(null);
        when(repository.findLatestPlan(1L)).thenReturn(new LifeRepository.Plan(2L, 1L, 2L,
                "看看新摆的灯", "SUCCEEDED", "MODEL", 7, 12, now - 60_000, null,
                now - 120_000, now - 60_000));
        when(repository.findSteps(2L)).thenReturn(List.of(new LifeRepository.Step(9L, 2L, 1L, 2,
                "ACTIVITY", "{\"activity\":\"EXPLORE\"}", "SUCCEEDED", now - 100_000,
                now - 60_000, 321L, null, null)));
        Clock clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC);
        LifeContextBuilder builder = new LifeContextBuilder(persona, petMapper, relationship, memoryService,
                life, worlds, home, rooms, placements, components, repository, clock,
                com.pixroom.pet.MemoryTestSupport.passingSources(), com.pixroom.pet.MemoryTestSupport.emptyReflections());

        LifeContextBuilder.BuiltContext context = builder.buildForPlanning(1L);

        assertThat(context).isNotNull();
        assertThat(context.scene()).isEqualTo("BEACH");
        assertThat(context.contextRevision()).isEqualTo(7);
        assertThat(context.targets()).anyMatch(target -> target.targetId().equals("room:67")
                && target.activities().contains("EXPLORE"));
        String prompt = context.planningPrompt();
        assertThat(prompt)
                .contains("你是小鲸")
                .contains("真实位置：海边")
                .contains("targetId=room:67")
                .contains("暖色落地灯")
                .contains("eventId=321")
                .contains("memoryId=18")
                .contains("想回去看看那盏新灯")
                .contains("上一次真实结果")
                .contains("只输出如下 JSON");
        String chatContext = context.chatContext();
        assertThat(chatContext)
                .contains("海边")
                .contains("想回去看看那盏新灯")
                .contains("不要声称")
                .doesNotContain("schemaVersion");
    }

    private Pet pet() {
        Pet pet = new Pet();
        pet.setId(1L);
        pet.setUserId(1L);
        pet.setName("小鲸");
        pet.setSpecies("WHALE");
        pet.setLevel(2);
        pet.setMood(81);
        pet.setEnergy(60);
        pet.setHunger(20);
        return pet;
    }

    private WorldState world() {
        WorldState world = new WorldState();
        world.version = 375;
        world.actor.scene = "BEACH";
        world.actor.state = "IDLE";
        world.actor.x = 8;
        world.actor.y = 5;
        world.actor.activity = "REST";
        world.actor.activityLabel = "歇一会儿";
        return world;
    }

    private WorldState.Scene homeScene() {
        WorldState.Scene scene = com.pixroom.world.WorldLayouts.homeFallback();
        scene.hotspots.removeIf(hotspot -> hotspot.type().equals("EXPLORE"));
        scene.hotspots.add(new WorldState.Hotspot("EXPLORE", "暖色落地灯", 3, 10, 67L, "{\"灯\":true}"));
        scene.hotspots.add(new WorldState.Hotspot("REST", "小屋地板", 10, 12));
        return scene;
    }
}
