package com.pixroom.pet;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.pixroom.pet.dto.MemoryCreateRequest;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetMemory;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.mapper.PetMemoryMapper;
import com.pixroom.pet.vo.PetMemoryVO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PetMemoryServiceTest {
    @Test void privateMemoryAndCorrectionInvalidatePreviousDependencies() {
        var memories=mock(PetMemoryMapper.class);
        var runtime=mock(com.pixroom.life.LifeRuntimeService.class);
        var subject=new PetMemoryService(petMapper, memories, mock(PetWorldMemoryService.class), runtime,
                MemoryTestSupport.policy(Clock.systemUTC()), MemoryTestSupport.passingSources());
        stubPet();
        PetMemory row=new PetMemory(); row.setId(11L); row.setUserId(9L); row.setVisibility("AI"); row.setContent("旧内容");
        when(memories.selectOne(any())).thenReturn(row, row, null, null);
        assertEquals("PRIVATE",subject.setAiReadable(9L,11L,false,null).visibility());
        verify(runtime).memoryDeleted(9L,11L);
        assertEquals("纠正后的事实",subject.correctMemory(9L,11L,"纠正后的事实",null,null).content());
        assertEquals("PRIVATE",row.getVisibility());
        verify(runtime,times(2)).memoryDeleted(9L,11L);
        org.junit.jupiter.api.Assertions.assertThrows(com.pixroom.common.exception.ApiException.class,
                ()->subject.setAiReadable(10L,11L,true,null));
        org.junit.jupiter.api.Assertions.assertThrows(com.pixroom.common.exception.ApiException.class,
                ()->subject.correctMemory(10L,11L,"别人的事实",null,null));
    }

    private static final long USER_ID = 9L;
    private final PetMapper petMapper = mock(PetMapper.class);
    private final PetMemoryMapper memoryMapper = mock(PetMemoryMapper.class);
    private final PetMemoryService service = new PetMemoryService(petMapper, memoryMapper,
            mock(PetWorldMemoryService.class), mock(com.pixroom.life.LifeRuntimeService.class),
            MemoryTestSupport.policy(Clock.systemUTC()), MemoryTestSupport.passingSources());

    @Test
    void manualMemoryGetsDedupeKeyAndImportance() {
        stubPetAndEmptyStore();

        PetMemoryVO result = service.addUserMemory(USER_ID,
                new MemoryCreateRequest("PREFERENCE", "我喜欢草莓蛋糕"));

        ArgumentCaptor<PetMemory> captor = ArgumentCaptor.forClass(PetMemory.class);
        verify(memoryMapper).insert(captor.capture());
        PetMemory saved = captor.getValue();
        assertEquals("PREFERENCE", saved.getType());
        assertEquals("我喜欢草莓蛋糕", saved.getContent());
        assertEquals(3, saved.getImportance());
        assertEquals(64, saved.getDedupeKey().length());
        assertEquals("USER", saved.getSource());
        assertNotNull(result);
    }

    @Test
    void sameManualMemoryKeepsItsOriginalVersionAndExpiry() {
        stubPetAndEmptyStore();
        PetMemory existing = memory(1L, "PREFERENCE", "我喜欢草莓蛋糕", 3);
        when(memoryMapper.selectOne(any())).thenReturn(existing);

        service.addUserMemory(USER_ID, new MemoryCreateRequest("PREFERENCE", "我喜欢草莓蛋糕"));

        verify(memoryMapper, times(0)).insert(any(PetMemory.class));
        verify(memoryMapper, times(0)).updateById(existing);
    }

    @Test
    void extractsExplicitPreferenceAndReminder() {
        stubPetAndEmptyStore();

        service.extractFromMessage(USER_ID, 71, "我喜欢草莓蛋糕，记住我不吃香菜");

        ArgumentCaptor<PetMemory> captor = ArgumentCaptor.forClass(PetMemory.class);
        verify(memoryMapper, times(2)).insert(captor.capture());
        List<PetMemory> inserted = captor.getAllValues();
        assertTrue(inserted.stream().anyMatch(item -> item.getType().equals("PREFERENCE")
                && item.getContent().contains("草莓蛋糕")));
        assertTrue(inserted.stream().anyMatch(item -> item.getType().equals("FACT")
                && item.getContent().contains("不吃香菜") && item.getImportance() == 5));
    }

    @Test
    void retrievalPrefersRelevantMemory() {
        stubPet();
        PetMemory cake = memory(1L, "PREFERENCE", "主人喜欢草莓蛋糕", 5);
        PetMemory floor = memory(2L, "PREFERENCE", "主人喜欢木地板", 3);
        when(memoryMapper.selectList(any(Wrapper.class))).thenReturn(List.of(floor, cake), List.of());

        List<PetMemoryService.MemoryHit> hits = service.retrieve(USER_ID, "今天想吃草莓蛋糕", 6);

        assertEquals(1L, hits.get(0).id());
        assertEquals(1, hits.size());
        verify(memoryMapper, times(0)).updateById(any(PetMemory.class));
    }

    @Test
    void expiryAndRecoveryUseExactBoundariesAndRestoreKeepsPrivacy() {
        var clock = Clock.fixed(Instant.parse("2026-11-08T00:00:00Z"), ZoneOffset.UTC);
        var policy = MemoryTestSupport.policy(clock);
        var subject = new PetMemoryService(petMapper, memoryMapper, mock(PetWorldMemoryService.class),
                mock(com.pixroom.life.LifeRuntimeService.class), policy, MemoryTestSupport.passingSources());
        var row = memory(1L, "EVENT", "和主人一起观星", 3);
        row.setSource("AI");
        row.setBaseTier("RECENT");
        row.setTier("RECENT");
        row.setSharedActivity(true);
        row.setVisibility("PRIVATE");
        row.setExpiresAt(policy.now());
        when(memoryMapper.selectOne(any())).thenReturn(row);
        assertEquals(policy.now(), MemoryPolicy.archivedAt(row, policy.now()));
        var restored = subject.restore(USER_ID, 1, 0);
        assertEquals("PRIVATE", restored.visibility());
        assertEquals(policy.now().plusDays(14), restored.expiresAt());
        row.setExpiresAt(policy.now().minusDays(7));
        org.junit.jupiter.api.Assertions.assertThrows(com.pixroom.common.exception.ApiException.class,
                () -> subject.restore(USER_ID, 1, restored.rowVersion()));
        org.junit.jupiter.api.Assertions.assertThrows(com.pixroom.common.exception.ApiException.class,
                () -> subject.pin(USER_ID, 1, true, restored.rowVersion()));
    }

    @Test
    void explicitScheduledFactStopsBeingCurrentAtEndOfTheNamedDay() {
        stubPetAndEmptyStore();
        var clock = Clock.fixed(Instant.parse("2026-11-08T00:00:00Z"), ZoneOffset.UTC);
        var subject = new PetMemoryService(petMapper, memoryMapper, mock(PetWorldMemoryService.class),
                mock(com.pixroom.life.LifeRuntimeService.class), MemoryTestSupport.policy(clock),
                MemoryTestSupport.passingSources());
        subject.extractFromMessage(USER_ID, 72L, "下周三要考试");

        var capture = ArgumentCaptor.forClass(PetMemory.class);
        verify(memoryMapper).insert(capture.capture());
        var row = capture.getValue();
        assertEquals("FACT", row.getType());
        assertEquals(LocalDateTime.of(2026, 11, 12, 0, 0), row.getValidTo());
        assertEquals(row.getValidTo(), row.getExpiresAt());
        assertTrue(MemoryPolicy.valid(row, row.getValidTo().minusNanos(1)));
        org.junit.jupiter.api.Assertions.assertFalse(MemoryPolicy.valid(row, row.getValidTo()));
    }

    @Test
    void delayedArchiveGetsFreshRecoveryWindowAndPurgeRemovesContent() {
        var clock = Clock.fixed(Instant.parse("2026-11-08T00:00:00Z"), ZoneOffset.UTC);
        var policy = MemoryTestSupport.policy(clock);
        var sources = MemoryTestSupport.passingSources();
        when(sources.eventIds(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(List.of());
        when(sources.originIds(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(List.of());
        var runtime = mock(com.pixroom.life.LifeRuntimeService.class);
        var subject = new PetMemoryService(petMapper, memoryMapper, mock(PetWorldMemoryService.class),
                runtime, policy, sources);
        var row = memory(7L, "EVENT", "一段久远的记忆", 2);
        row.setSource("AI");
        row.setTier("RECENT");
        row.setBaseTier("RECENT");
        row.setExpiresAt(policy.now().minusDays(10));
        when(memoryMapper.selectOne(any())).thenReturn(row);

        assertTrue(subject.maintain(USER_ID, 7L, false));
        // 迟到 10 天的归档不再沿用旧到期时间，而是重新给 7 天恢复期。
        assertEquals(policy.now(), row.getArchivedAt());

        row.setArchivedAt(policy.now().minusDays(8));
        assertTrue(subject.maintain(USER_ID, 7L, true));
        verify(memoryMapper).deleteById(7L);
        // 归档时撤销过一次依赖，清理正文时再撤销一次。
        verify(runtime, times(2)).memoryDeleted(USER_ID, 7L);
    }

    private void stubPet() {
        Pet pet = new Pet();
        pet.setId(1L);
        pet.setUserId(USER_ID);
        pet.setName("小鲸");
        when(petMapper.selectOne(any())).thenReturn(pet);
    }

    private void stubPetAndEmptyStore() {
        stubPet();
        when(memoryMapper.selectOne(any())).thenReturn(null);
        when(memoryMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(memoryMapper.insert(any(PetMemory.class))).thenAnswer(call -> {
            call.<PetMemory>getArgument(0).setId(1L);
            return 1;
        });
    }

    private PetMemory memory(long id, String type, String content, int importance) {
        PetMemory memory = new PetMemory();
        memory.setId(id);
        memory.setUserId(USER_ID);
        memory.setPetId(1L);
        memory.setType(type);
        memory.setContent(content);
        memory.setSource("USER");
        memory.setVisibility("AI");
        memory.setImportance(importance);
        memory.setUseCount(0);
        memory.setCreatedAt(LocalDateTime.now().minusDays(1));
        memory.setUpdatedAt(LocalDateTime.now().minusDays(1));
        return memory;
    }
}
