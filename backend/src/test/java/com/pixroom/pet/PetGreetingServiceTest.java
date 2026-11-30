package com.pixroom.pet;

import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetLifeEvent;
import com.pixroom.pet.vo.PetGreetingVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PetGreetingServiceTest {

    private static final long USER_ID = 9L;

    private final PetService petService = mock(PetService.class);
    private final PetLifeService lifeService = mock(PetLifeService.class);
    private final PetRelationshipService relationshipService = mock(PetRelationshipService.class);
    private final MemoryPolicy policy = MemoryTestSupport.policy(java.time.Clock.systemUTC());
    private final PetGreetingService service = new PetGreetingService(petService, lifeService, relationshipService,
            MemoryTestSupport.passingSources(), policy);

    @Test
    void firstGreetingUsesYesterdayEvent() {
        stubPetAndRelationship(8);
        PetLifeEvent feed = new PetLifeEvent();
        feed.setId(1L);
        feed.setEventType("FEED");
        feed.setTitle("喂了小鲸");
        feed.setOccurredAt(policy.now().minusDays(1));
        when(lifeService.recentEntities(USER_ID, 16)).thenReturn(List.of(feed));
        when(relationshipService.markGreetedToday(USER_ID)).thenReturn(true);

        PetGreetingVO result = service.greet(USER_ID);

        assertTrue(result.shown());
        assertTrue(result.line().contains("昨天你喂我"));
    }

    @Test
    void repeatedGreetingReturnsNoLine() {
        stubPetAndRelationship(1);
        when(lifeService.recentEntities(USER_ID, 16)).thenReturn(List.of());
        when(relationshipService.markGreetedToday(USER_ID)).thenReturn(false);

        PetGreetingVO result = service.greet(USER_ID);

        assertFalse(result.shown());
        assertNull(result.line());
    }

    @Test
    void longAbsenceFallsBackToWaitingLine() {
        stubPetAndRelationship(9);
        when(lifeService.recentEntities(USER_ID, 16)).thenReturn(List.of());
        when(relationshipService.markGreetedToday(USER_ID)).thenReturn(true);

        PetGreetingVO result = service.greet(USER_ID);

        assertTrue(result.shown());
        assertEquals("主人回来啦，我刚刚还在窗边等你。", result.line());
    }

    private void stubPetAndRelationship(int hoursSinceSeen) {
        Pet pet = new Pet();
        pet.setId(1L);
        pet.setUserId(USER_ID);
        pet.setName("小鲸");
        when(petService.requireOwned(USER_ID)).thenReturn(pet);
        when(relationshipService.snapshot(USER_ID)).thenReturn(
                new PetRelationshipVO(10, 5, 0, 0, 60, hoursSinceSeen, 0));
    }
}
