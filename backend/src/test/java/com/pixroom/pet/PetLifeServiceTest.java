package com.pixroom.pet;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.pixroom.common.exception.ApiException;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetLifeEvent;
import com.pixroom.pet.mapper.PetLifeEventMapper;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.room.entity.Room;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.room.mapper.RoomPlacementMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PetLifeServiceTest {

    private static final long USER_ID = 9L;
    private static final long PET_ID = 1L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final PetMapper petMapper = mock(PetMapper.class);
    private final PetLifeEventMapper eventMapper = mock(PetLifeEventMapper.class);
    private final RoomMapper roomMapper = mock(RoomMapper.class);
    private final RoomPlacementMapper placementMapper = mock(RoomPlacementMapper.class);
    private final PixelComponentMapper componentMapper = mock(PixelComponentMapper.class);
    private final PetLifeService service = new PetLifeService(
            petMapper, eventMapper, roomMapper, placementMapper, componentMapper,
            mock(PetWorldMemoryService.class), mock(WorldSouvenirService.class));

    @Test
    void actionWritesDailyEventAndFirstMilestone() {
        stubPet();
        when(eventMapper.selectOne(any())).thenReturn(null);

        service.recordAction(USER_ID, "FEED");

        ArgumentCaptor<PetLifeEvent> captor = ArgumentCaptor.forClass(PetLifeEvent.class);
        verify(eventMapper, times(2)).insert(captor.capture());
        List<PetLifeEvent> inserted = captor.getAllValues();
        assertTrue(inserted.stream().anyMatch(event -> "FEED".equals(event.getEventType())
                && event.getDedupeKey().startsWith("ACTION:FEED:")));
        assertTrue(inserted.stream().anyMatch(event -> "MILESTONE".equals(event.getEventType())
                && "FIRST:FEED".equals(event.getDedupeKey())));
    }

    @Test
    void duplicateExploreReturnsExistingWithoutInserting() {
        stubPet();
        Room room = new Room();
        room.setId(3L);
        room.setUserId(USER_ID);
        when(roomMapper.selectOne(any())).thenReturn(room);
        when(placementMapper.selectCount(any())).thenReturn(1L);
        PixelComponent component = new PixelComponent();
        component.setId(25L);
        component.setName("草莓蛋糕");
        when(componentMapper.selectById(25L)).thenReturn(component);

        PetLifeEvent existing = new PetLifeEvent();
        existing.setId(77L);
        existing.setUserId(USER_ID);
        existing.setEventType("EXPLORE");
        existing.setTitle("在「草莓蛋糕」旁边待了一会儿");
        existing.setOccurredAt(LocalDateTime.now(ZONE));
        when(eventMapper.selectOne(any())).thenReturn(existing);

        PetLifeEventVO result = service.recordExplore(USER_ID, 25L);

        assertEquals(77L, result.id());
        verify(eventMapper, never()).insert(any(PetLifeEvent.class));
    }

    @Test
    void exploreRejectsComponentOutsideOwnRoom() {
        stubPet();
        Room room = new Room();
        room.setId(3L);
        room.setUserId(USER_ID);
        when(roomMapper.selectOne(any())).thenReturn(room);
        when(placementMapper.selectCount(any())).thenReturn(0L);

        assertThrows(ApiException.class, () -> service.recordExplore(USER_ID, 25L));
        verify(eventMapper, never()).insert(any(PetLifeEvent.class));
    }

    @Test
    void byDateFiltersByUserAndDate() {
        when(eventMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                event(1L, "FEED", "喂了小鲸"),
                event(2L, "EXPLORE", "在「木桌」旁边待了一会儿")));

        List<PetLifeEventVO> result = service.byDate(USER_ID, LocalDate.of(2026, 11, 4));

        assertEquals(2, result.size());
        verify(eventMapper).selectList(any(Wrapper.class));
    }

    @Test
    void restActivityRestoresEnergyForTiredPet() {
        Pet pet = stubPet();
        pet.setEnergy(30);
        when(eventMapper.selectOne(any())).thenReturn(null);
        when(eventMapper.insert(any(PetLifeEvent.class))).thenAnswer(call -> {
            call.getArgument(0, PetLifeEvent.class).setId(88L);
            return 1;
        });

        service.recordWorldEvent(USER_ID, "HOME", "REST", "小鲸歇一会儿",
                "小鲸在木床旁完成了歇一会儿。", "WORLD:ACTIVITY:9");

        verify(petMapper).updateById(any(Pet.class));
        assertEquals(50, pet.getEnergy());
    }

    private Pet stubPet() {
        Pet pet = new Pet();
        pet.setId(PET_ID);
        pet.setUserId(USER_ID);
        pet.setName("小鲸");
        when(petMapper.selectOne(any())).thenReturn(pet);
        return pet;
    }

    private PetLifeEvent event(long id, String type, String title) {
        PetLifeEvent event = new PetLifeEvent();
        event.setId(id);
        event.setUserId(USER_ID);
        event.setPetId(PET_ID);
        event.setScene("HOME");
        event.setEventType(type);
        event.setOrigin("ACTION");
        event.setTitle(title);
        event.setOccurredAt(LocalDateTime.of(2026, 11, 4, 12, 0));
        return event;
    }
}
