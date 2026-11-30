package com.pixroom.life;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;
class DailyReflectionServiceTest {
    @Test void dailyReflectionPersistsOnlyOnceAndFeedsFutureContext() throws Exception {
        var jdbc=LifeTestSupport.h2("daily-review");
        var repository=new LifeRepository(jdbc);
        var clock=new LifeTestSupport.MutableClock(java.time.Instant.parse("2026-11-05T12:00:00Z"));
        repository.ensureRuntime(1,clock.millis());
        var settings=org.mockito.Mockito.mock(com.pixroom.ai.UserAiSettingService.class);
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        com.pixroom.ai.AiModelClient client=new com.pixroom.ai.AiModelClient() {
            public boolean available(){return true;}
            public String modelName(){return "test";}
            public reactor.core.publisher.Flux<String> stream(String system,String user){
                calls.incrementAndGet();
                return reactor.core.publisher.Flux.just("{\"summary\":\"今天读了书\",\"interest\":\"似乎喜欢阅读\",\"shareText\":\"想和你聊聊书\",\"eventIds\":[7]}");
            }
        };
        org.mockito.Mockito.when(settings.resolve(1)).thenReturn(new com.pixroom.ai.UserAiSettingService.ResolvedAiClient(client,"USER","test"));
        var life=org.mockito.Mockito.mock(com.pixroom.pet.PetLifeService.class);
        org.mockito.Mockito.when(life.today(1,50)).thenReturn(java.util.List.of(new com.pixroom.pet.vo.PetLifeEventVO(7L,"HOME","READ","WORLD","读书","读了一会书",null,java.time.LocalDateTime.now())));
        var persona=org.mockito.Mockito.mock(PersonaProvider.class);
        org.mockito.Mockito.when(persona.text(org.mockito.ArgumentMatchers.anyLong())).thenReturn("你是小鲸");
        var sources = com.pixroom.pet.MemoryTestSupport.passingSources();
        var service=new DailyReflectionService(jdbc,repository,LifeTestSupport.props(),settings,life,persona,
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource()),clock,sources);
        service.consider(1); service.consider(1);
        assertThat(calls.get()).isEqualTo(1);
        var store=new DailyReflectionStore(jdbc, sources, new ObjectMapper());
        assertThat(store.recent(1)).hasSize(1);
        assertThat(store.context(1).text()).contains("似乎喜欢阅读");
        assertThat(store.recent(2)).isEmpty();
    }
    @Test void reflectionRequiresRealOwnedEvidence() throws Exception {
        var node=new ObjectMapper().readTree("{\"summary\":\"今天读了书\",\"interest\":\"似乎喜欢阅读\",\"shareText\":\"想和你聊聊书\",\"eventIds\":[7]}");
        assertThatCode(()->DailyReflectionService.validate(node,Set.of(7L))).doesNotThrowAnyException();
        assertThatThrownBy(()->DailyReflectionService.validate(node,Set.of(8L))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void reflectionCannotContainActionOrMissingEvidence() throws Exception {
        var node=new ObjectMapper().readTree("{\"summary\":\"今天读了书\",\"interest\":\"\",\"shareText\":\"\",\"eventIds\":[],\"steps\":[]}");
        assertThatThrownBy(()->DailyReflectionService.validate(node,Set.of(7L))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void sharedActivityEventsFeedDailyReflection() throws Exception {
        var jdbc=LifeTestSupport.h2("daily-review-shared");
        var repository=new LifeRepository(jdbc);
        var clock=new LifeTestSupport.MutableClock(java.time.Instant.parse("2026-11-05T12:00:00Z"));
        repository.ensureRuntime(1,clock.millis());
        var settings=org.mockito.Mockito.mock(com.pixroom.ai.UserAiSettingService.class);
        var system=new java.util.concurrent.atomic.AtomicReference<String>();
        var userPrompt=new java.util.concurrent.atomic.AtomicReference<String>();
        com.pixroom.ai.AiModelClient client=new com.pixroom.ai.AiModelClient(){
            public boolean available(){return true;}
            public String modelName(){return "test";}
            public reactor.core.publisher.Flux<String> stream(String systemPrompt,String user){
                system.set(systemPrompt);userPrompt.set(user);
                return reactor.core.publisher.Flux.just("{\"summary\":\"今天和主人一起听歌\",\"interest\":\"\",\"shareText\":\"\",\"eventIds\":[8]}");
            }
        };
        org.mockito.Mockito.when(settings.resolve(1)).thenReturn(new com.pixroom.ai.UserAiSettingService.ResolvedAiClient(client,"USER","test"));
        var life=org.mockito.Mockito.mock(com.pixroom.pet.PetLifeService.class);
        org.mockito.Mockito.when(life.today(1,50)).thenReturn(java.util.List.of(
                new com.pixroom.pet.vo.PetLifeEventVO(7L,"HOME","READ","WORLD","读书","读了一会书",null,java.time.LocalDateTime.now()),
                new com.pixroom.pet.vo.PetLifeEventVO(8L,"HOME","LISTEN","SHARED","一起听歌","和主人听完夜曲",null,java.time.LocalDateTime.now()),
                new com.pixroom.pet.vo.PetLifeEventVO(9L,"HOME","CHAT","CHAT","普通聊天","不该进入回顾",null,java.time.LocalDateTime.now())));
        var persona=org.mockito.Mockito.mock(PersonaProvider.class);
        org.mockito.Mockito.when(persona.text(org.mockito.ArgumentMatchers.anyLong())).thenReturn("你是小鲸");
        var sources = com.pixroom.pet.MemoryTestSupport.passingSources();
        var service=new DailyReflectionService(jdbc,repository,LifeTestSupport.props(),settings,life,persona,
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource()),clock,sources);

        service.consider(1);

        // SHARED 事件进入回顾数据，并明确标注「今天和主人一起做过的事」。
        assertThat(system.get()).contains("今天和主人一起做过的事");
        assertThat(userPrompt.get()).contains("【一起做】").contains("一起听歌").doesNotContain("不该进入回顾");
        // 只引用 SHARED eventId=8 也能通过校验，说明 eventIds 范围已同步扩大。
        var store = new DailyReflectionStore(jdbc, sources, new ObjectMapper());
        assertThat(store.context(1).eventIds()).containsExactlyInAnyOrder(7L, 8L);
        org.mockito.Mockito.when(sources.allowedEvents(1, Set.of(7L, 8L))).thenReturn(Set.of(8L));
        assertThat(store.context(1).text()).isEmpty();
        assertThat(store.recent(1)).hasSize(1);
    }
}
