package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.ai.AiModelClient;
import com.pixroom.ai.UserAiSettingService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import reactor.core.publisher.Flux;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LifePlannerTest {

    private final ObjectMapper json = new ObjectMapper();

    private record FakeClient(String reply, boolean available, AtomicReference<String> system,
                              AtomicReference<String> user) implements AiModelClient {
        @Override public boolean available() { return available; }
        @Override public String modelName() { return "fake-model"; }
        @Override public Flux<String> stream(String systemPrompt, String userPrompt) {
            system.set(systemPrompt);
            user.set(userPrompt);
            return Flux.just(reply);
        }
    }

    private LifePlanner planner(JdbcTemplate jdbc, FakeClient client) {
        UserAiSettingService settings = mock(UserAiSettingService.class);
        when(settings.resolve(1L)).thenReturn(new UserAiSettingService.ResolvedAiClient(
                client, "USER", "fake-model"));
        return new LifePlanner(new LifeRepository(jdbc), settings, LifeTestSupport.props(),
                com.pixroom.pet.MemoryTestSupport.passingSources());
    }

    @Test
    void realRequestPayloadContainsPersonaPositionEventMemoryTargetAndActionCatalog() {
        JdbcTemplate jdbc = LifeTestSupport.h2("planner-ok");
        AtomicReference<String> system = new AtomicReference<>();
        AtomicReference<String> user = new AtomicReference<>();
        String reply = """
                {"schemaVersion":1,
                 "thought":{"text":"想回去看看那盏新灯。","kind":"INTENTION"},
                 "evidenceEventIds":[321],"evidenceMemoryIds":[18],"goal":"看看新摆的灯",
                 "steps":[{"type":"TRAVEL","scene":"HOME"},
                          {"type":"ACTIVITY","activity":"EXPLORE","targetPlacementId":"room:67"}],
                 "share":false}
                """;
        FakeClient client = new FakeClient(reply, true, system, user);
        LifePlanner.Outcome outcome = planner(jdbc, client).plan(1L, LifeTestSupport.context(7), 40);
        assertThat(outcome.ok()).isTrue();
        assertThat(outcome.json().path("goal").asText()).isEqualTo("看看新摆的灯");
        assertThat(system.get())
                .contains("你是小鲸")
                .contains("真实位置：海边")
                .contains("eventId=321")
                .contains("memoryId=18")
                .contains("targetId=room:67")
                .contains("本轮任务：自主生活规划")
                .contains("只输出如下 JSON");
        assertThat(user.get()).contains("只输出 JSON");
        Integer runs = jdbc.queryForObject("SELECT COUNT(*) FROM pet_ai_run WHERE status='SUCCEEDED'",
                Integer.class);
        assertThat(runs).isEqualTo(1);
    }

    @Test
    void nonJsonAndEmptyOutputsAreRejectedInsteadOfBeingTurnedIntoActions() {
        JdbcTemplate jdbc = LifeTestSupport.h2("planner-bad");
        AtomicReference<String> system = new AtomicReference<>();
        AtomicReference<String> user = new AtomicReference<>();
        LifePlanner.Outcome chatty = planner(jdbc, new FakeClient("当然可以，我们回家吧！", true,
                system, user)).plan(1L, LifeTestSupport.context(7), 40);
        assertThat(chatty.status()).isEqualTo(LifePlanner.Status.NON_JSON);
        assertThat(chatty.json()).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pet_ai_run WHERE status='FAILED' "
                + "AND failure_code='NON_JSON'", Integer.class)).isEqualTo(1);

        LifePlanner.Outcome empty = planner(jdbc, new FakeClient("", true, system, user))
                .plan(1L, LifeTestSupport.context(7), 40);
        assertThat(empty.status()).isEqualTo(LifePlanner.Status.EMPTY);
        assertThat(empty.json()).isNull();

        LifePlanner.Outcome trailing = planner(jdbc, new FakeClient("""
                {"schemaVersion":1,"thought":{"text":"想回去。","kind":"INTENTION"},
                 "goal":"回家","steps":[{"type":"TRAVEL","scene":"HOME"}]} 希望你喜欢
                """, true, system, user)).plan(1L, LifeTestSupport.context(7), 40);
        assertThat(trailing.status()).isEqualTo(LifePlanner.Status.NON_JSON);
    }

    @Test
    void unavailableModelDoesNotCallTheModel() {
        JdbcTemplate jdbc = LifeTestSupport.h2("planner-unavailable");
        AtomicReference<String> system = new AtomicReference<>();
        AtomicReference<String> user = new AtomicReference<>();
        FakeClient offline = new FakeClient("{}", false, system, user);
        LifePlanner.Outcome unavailable = planner(jdbc, offline).plan(1L, LifeTestSupport.context(7), 40);
        assertThat(unavailable.status()).isEqualTo(LifePlanner.Status.UNAVAILABLE);
        assertThat(system.get()).isNull();
    }

    @Test
    void dailyLimitComesFromTheCallerNotGlobalConfig() {
        JdbcTemplate jdbc = LifeTestSupport.h2("planner-limit-per-level");
        AtomicReference<String> system = new AtomicReference<>();
        AtomicReference<String> user = new AtomicReference<>();
        for (int i = 0; i < 12; i++) {
            new LifeRepository(jdbc).insertAiRun(1L, "PLAN", "AUTO:1", "fake-model", "SUCCEEDED",
                    LifePlanner.PROMPT_VERSION, 10, null, "ok", System.currentTimeMillis());
        }
        LifePlanner.Outcome quiet = planner(jdbc, new FakeClient("{}", true, system, user))
                .plan(1L, LifeTestSupport.context(7), 12);
        assertThat(quiet.status()).isEqualTo(LifePlanner.Status.LIMIT);
        assertThat(system.get()).isNull();

        LifePlanner.Outcome lively = planner(jdbc, new FakeClient("{}", true, system, user))
                .plan(1L, LifeTestSupport.context(7), 80);
        assertThat(lively.status()).isNotEqualTo(LifePlanner.Status.LIMIT);
        assertThat(system.get()).isNotNull();
    }

    @Test
    void extractJsonRejectsCodeFenceWithExtraProseAndAcceptsPureObject() throws Exception {
        assertThat(LifePlanner.extractJson("{\"a\":1}")).isNotNull();
        assertThat(LifePlanner.extractJson("```json\n{\"a\":1}\n```")).isNotNull();
        assertThat(LifePlanner.extractJson("先想一下 {\"a\":1}")).isNull();
        assertThat(LifePlanner.extractJson("{\"a\":1} 然后呢")).isNull();
    }
}
