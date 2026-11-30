package com.pixroom.pet;

import com.pixroom.ai.AiModelClient;
import com.pixroom.ai.AiQuotaService;
import com.pixroom.ai.UserAiSettingService;
import com.pixroom.common.config.AiProperties;
import com.pixroom.component.vo.AuthorVO;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.component.vo.PixelDataVO;
import com.pixroom.pet.dto.InteractionLineRequest;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetInteractionLine;
import com.pixroom.pet.mapper.PetInteractionLineMapper;
import com.pixroom.pet.vo.InteractionLineVO;
import com.pixroom.room.RoomService;
import com.pixroom.room.vo.RoomVO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PetInteractionServiceTest {

    private static final long USER_ID = 7L;
    private static final long COMPONENT_ID = 25L;

    private final PetInteractionLineMapper lineMapper = mock(PetInteractionLineMapper.class);
    private final PetService petService = mock(PetService.class);
    private final RoomService roomService = mock(RoomService.class);
    private final UserAiSettingService settingService = mock(UserAiSettingService.class);
    private final AiQuotaService quotaService = mock(AiQuotaService.class);
    private final AiProperties properties = new AiProperties(true, "http://localhost", "/v1", "key",
            "fake-model", 0.5, 100, 40, 60, 800);

    private PetInteractionService service() {
        return new PetInteractionService(lineMapper, petService, roomService, settingService,
                properties, quotaService);
    }

    @Test
    void generatesLineOnceAndCachesIt() {
        stubRoom();
        ChatClientStub client = new ChatClientStub(Flux.just("“小鲸：草莓蛋糕甜甜的，", "谢谢主人！”"));
        when(settingService.resolve(USER_ID))
                .thenReturn(new UserAiSettingService.ResolvedAiClient(client, "SERVER", "fake-model"));
        when(quotaService.usedToday(USER_ID)).thenReturn(0);
        when(quotaService.dailyLimit()).thenReturn(40);
        when(quotaService.tryConsume(USER_ID)).thenReturn(true);

        InteractionLineVO result = service().getOrGenerate(USER_ID,
                new InteractionLineRequest(COMPONENT_ID, "NIGHT"));

        assertEquals("AI", result.source());
        assertEquals("草莓蛋糕甜甜的，谢谢主人！", result.line());
        ArgumentCaptor<PetInteractionLine> captor = ArgumentCaptor.forClass(PetInteractionLine.class);
        verify(lineMapper).insert(captor.capture());
        assertEquals("草莓蛋糕甜甜的，谢谢主人！", captor.getValue().getLineText());
    }

    @Test
    void userOwnedModelSkipsDailyQuota() {
        stubRoom();
        ChatClientStub client = new ChatClientStub(Flux.just("第一次见到蛋糕，好香！"));
        when(settingService.resolve(USER_ID))
                .thenReturn(new UserAiSettingService.ResolvedAiClient(client, "USER", "my-model"));

        InteractionLineVO result = service().getOrGenerate(USER_ID,
                new InteractionLineRequest(COMPONENT_ID, "DAY"));

        assertEquals("AI", result.source());
        assertEquals("第一次见到蛋糕，好香！", result.line());
        verify(quotaService, never()).usedToday(USER_ID);
        verify(quotaService, never()).tryConsume(USER_ID);
    }

    @Test
    void serverQuotaExhaustedReturnsFallbackWithoutCallingModel() {
        stubRoom();
        AiModelClient client = mock(AiModelClient.class);
        when(client.available()).thenReturn(true);
        when(client.modelName()).thenReturn("fake-model");
        when(client.stream(anyString(), anyString())).thenReturn(Flux.just("不该被调用"));
        when(settingService.resolve(USER_ID))
                .thenReturn(new UserAiSettingService.ResolvedAiClient(client, "SERVER", "fake-model"));
        when(quotaService.usedToday(USER_ID)).thenReturn(40);
        when(quotaService.dailyLimit()).thenReturn(40);

        InteractionLineVO result = service().getOrGenerate(USER_ID,
                new InteractionLineRequest(COMPONENT_ID, "DAY"));

        assertEquals("FALLBACK", result.source());
        assertNull(result.line());
        verify(client, never()).stream(anyString(), anyString());
        verify(lineMapper, never()).insert(any(PetInteractionLine.class));
    }

    @Test
    void modelFailureReturnsFallbackWithoutCaching() {
        stubRoom();
        AiModelClient failing = new ChatClientStub(Flux.error(new IllegalStateException("429")));
        when(settingService.resolve(USER_ID))
                .thenReturn(new UserAiSettingService.ResolvedAiClient(failing, "SERVER", "fake-model"));
        when(quotaService.usedToday(USER_ID)).thenReturn(0);
        when(quotaService.dailyLimit()).thenReturn(40);

        InteractionLineVO result = service().getOrGenerate(USER_ID,
                new InteractionLineRequest(COMPONENT_ID, "DAY"));

        assertEquals("FALLBACK", result.source());
        assertNull(result.line());
        verify(lineMapper, never()).insert(any(PetInteractionLine.class));
    }

    @Test
    void cachedLineSkipsModelCall() {
        stubRoom();
        PetInteractionLine cached = new PetInteractionLine();
        cached.setLineText("我认识这块蛋糕。");
        when(lineMapper.selectOne(any())).thenReturn(cached);

        InteractionLineVO result = service().getOrGenerate(USER_ID,
                new InteractionLineRequest(COMPONENT_ID, "DAY"));

        assertEquals("CACHE", result.source());
        assertEquals("我认识这块蛋糕。", result.line());
        verify(settingService, never()).resolve(USER_ID);
    }

    private void stubRoom() {
        ComponentVO component = new ComponentVO(COMPONENT_ID, "草莓蛋糕", "FURNITURE", 16, 16,
                new PixelDataVO(16, 16, List.of("#00000000"), List.of(0)),
                new AuthorVO(1L, "官方", null), 0, 0, 1, 1, 3,
                List.of("甜点", "蛋糕", "食物"), "PUBLIC", "ACTIVE", 0, null, LocalDateTime.now());
        RoomVO room = new RoomVO(1L, "小鲸的窝", 24, 16, "night", "wood", 1, "PRIVATE",
                null, null, null, 2L, "像素小鲸", List.of(), List.of(component), LocalDateTime.now());
        when(roomService.getOwned(USER_ID)).thenReturn(room);
        Pet pet = new Pet();
        pet.setName("小鲸");
        when(petService.requireOwned(USER_ID)).thenReturn(pet);
    }

    private static final class ChatClientStub implements AiModelClient {
        private final Flux<String> flux;

        private ChatClientStub(Flux<String> flux) {
            this.flux = flux;
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public String modelName() {
            return "fake-model";
        }

        @Override
        public Flux<String> stream(String systemPrompt, String userPrompt) {
            return flux;
        }
    }
}
