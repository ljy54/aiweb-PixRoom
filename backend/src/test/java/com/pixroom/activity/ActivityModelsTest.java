package com.pixroom.activity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.ai.AiModelClient;
import com.pixroom.ai.AiQuotaService;
import com.pixroom.ai.UserAiSettingService;
import com.pixroom.common.exception.ApiException;
import com.pixroom.life.PersonaProvider;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.PetRelationshipService;
import com.pixroom.pet.PetService;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.vo.PetRelationshipVO;
import com.pixroom.world.WorldEnvironment;
import com.pixroom.world.WorldService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 模型调用边界：严格 JSON、42201 重试、截图降级、成功预算与额度。 */
class ActivityModelsTest {

    private static final long USER = 7L;
    private static final String TTS = "\"tts\":{\"rate\":1,\"pitch\":1,\"voiceStyle\":\"soft\"}";

    private JdbcTemplate jdbc;
    private UserAiSettingService settings;
    private AiQuotaService quota;
    private ActivityModels models;
    private StubClient client;

    @BeforeEach
    void setUp() {
        var db = ActivityTestSupport.db("models");
        jdbc = db.jdbc();
        settings = mock(UserAiSettingService.class);
        quota = mock(AiQuotaService.class);
        PetService pets = mock(PetService.class);
        PersonaProvider personas = mock(PersonaProvider.class);
        PetRelationshipService relationships = mock(PetRelationshipService.class);
        PetMemoryService memories = mock(PetMemoryService.class);
        PetLifeService life = mock(PetLifeService.class);
        WorldService world = mock(WorldService.class);
        client = new StubClient();
        Pet pet = new Pet();
        pet.setId(70L);
        pet.setName("小鲸");
        pet.setMood(70);
        when(pets.requireOwned(USER)).thenReturn(pet);
        when(personas.resolve(pet)).thenReturn(new PersonaProvider.Resolved("你是小鲸", "test-v1"));
        when(relationships.snapshot(USER)).thenReturn(new PetRelationshipVO(30, 18, 12, 0, 60, 2, 3));
        when(world.environment(USER)).thenReturn(new WorldEnvironment(1L, "NIGHT", "CLEAR", 2L, 3L));
        when(memories.retrieve(eq(USER), anyString(), eq(3))).thenReturn(List.of());
        when(life.recentSharedActivities(USER)).thenReturn(List.of());
        when(quota.dailyLimit()).thenReturn(40);
        when(quota.usedToday(USER)).thenReturn(0);
        when(quota.tryConsume(USER)).thenReturn(true);
        stub("USER");
        models = new ActivityModels(settings, quota, pets, personas, relationships, memories, life, world,
                jdbc, new ObjectMapper(), com.pixroom.pet.MemoryTestSupport.passingSources());
    }

    private void stub(String source) {
        when(settings.resolve(USER))
                .thenReturn(new UserAiSettingService.ResolvedAiClient(client, source, "fake-model"));
    }

    private static String cueJson(String speech, String emotion) {
        return "{\"speech\":\"" + speech + "\"," + TTS + ",\"emotion\":\"" + emotion + "\"}";
    }

    @Test
    void strictJsonValidationRejectsBadShapeLengthAndEnums() {
        List<String> invalid = List.of(
                "[]",
                "{\"speech\":\"" + "长".repeat(41) + "\"," + TTS + ",\"emotion\":\"calm\"}",
                cueJson("嗯", "angry"),
                "{\"speech\":\"嗯\"," + TTS + ",\"emotion\":\"calm\",\"extra\":1}",
                "{\"speech\":\"嗯\",\"tts\":{\"rate\":1.5,\"pitch\":1,\"voiceStyle\":\"soft\"},\"emotion\":\"calm\"}");
        for (int i = 0; i < invalid.size(); i++) {
            client.reset();
            client.reply(invalid.get(i));
            long activityId = 100 + i;
            ApiException error = catchThrowableOfType(() -> models.cue(USER, activityId, "OPEN", "夜曲",
                    200_000, 0, 0, false, null), ApiException.class);
            assertThat(error).as("case %d", i).isNotNull();
            assertThat(error.getCode()).as("case %d", i).isEqualTo(42201);
            assertThat(client.calls.get()).as("case %d 只重试一次", i).isEqualTo(2);
        }
        // 失败调用仍写 ai_run，便于统计；但不再占用成功预算。
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM pet_ai_run WHERE trigger_key='LISTEN:100' AND status='FAILED'", Long.class))
                .isEqualTo(2);
    }

    @Test
    void invalidOutputIsRetriedOnceThenSucceeds() {
        client.replies(List.of("{}", cueJson("开始", "calm")));

        ActivityModels.Reply reply = models.cue(USER, 31, "OPEN", "夜曲", 200_000, 0, 0, false, null).reply();

        assertThat(reply.speech()).isEqualTo("开始");
        assertThat(client.calls.get()).isEqualTo(2);
        assertThat(jdbc.queryForList(
                "SELECT status FROM pet_ai_run WHERE trigger_key='LISTEN:31' ORDER BY id", String.class))
                .containsExactly("FAILED", "SUCCESS");
    }

    @Test
    void seeAcceptsPlainTextReplyAndStarRetriesInvalidOutputOnce() {
        client.vision = true;
        // 视觉模型不按 JSON 输出时，把纯文本当作 comment，不再无意义地重试。
        client.replies(List.of("房间暖暖的，窗边有一盏灯。"));

        ActivityModels.VisionReply vision = models.see(USER, null,
                new AiModelClient.Image(new byte[] {1, 2}, "image/jpeg"));

        assertThat(vision.comment()).isEqualTo("房间暖暖的，窗边有一盏灯。");
        assertThat(client.calls.get()).isEqualTo(1);

        client.reset();
        client.vision = true;
        client.replies(List.of("{\"comment\":\"房间暖暖的\",\"emotion\":\"calm\"," + TTS + "}"));

        ActivityModels.VisionReply lenientVision = models.see(USER, null,
                new AiModelClient.Image(new byte[] {1, 2}, "image/jpeg"));

        assertThat(lenientVision.comment()).isEqualTo("房间暖暖的");
        assertThat(client.calls.get()).isEqualTo(1);

        client.reset();
        client.replies(List.of("[]", "{\"constellation\":\"仙后座\",\"story\":\"星星很亮\"," + TTS + "}"));
        var story = models.star(USER, 40L, "仙后座", "NIGHT", "CLEAR");

        assertThat(story.reply().speech()).isEqualTo("星星很亮");
        assertThat(client.calls.get()).isEqualTo(2);
    }

    @Test
    void invalidSnapshotIsDroppedAndNeverBreaksOpen() {
        assertThat(ActivityModels.snapshot(null)).isNull();
        assertThat(ActivityModels.snapshot("")).isNull();
        assertThat(ActivityModels.snapshot("not-base64!!")).isNull();
        assertThat(ActivityModels.snapshot(Base64.getEncoder().encodeToString("not a jpeg".getBytes()))).isNull();
        assertThat(ActivityModels.snapshot("A".repeat(400_001))).isNull();

        client.vision = true;
        client.reply(cueJson("开始", "calm"));
        ActivityModels.Reply reply = models.cue(USER, 32, "OPEN", "夜曲", 200_000, 0, 0, false, null).reply();

        assertThat(reply.speech()).isEqualTo("开始");
        assertThat(client.visionCalls.get()).isZero();
    }

    @Test
    void visionIsAttemptedOnceThenFallsBackToText() {
        client.vision = true;
        client.replies(List.of("[]", cueJson("她看了看房间", "calm")));

        ActivityModels.Reply reply = models.cue(USER, 33, "OPEN", "夜曲", 200_000, 0, 0, false,
                new AiModelClient.Image(new byte[] {1, 2}, "image/jpeg")).reply();

        assertThat(reply.speech()).isEqualTo("她看了看房间");
        assertThat(client.visionCalls.get()).isEqualTo(1);
        assertThat(client.calls.get()).isEqualTo(2);

        // 重试 OPEN 时视觉不再尝试，只走文本（避免重复花视觉额度/拖慢开场）。
        client.reply(cueJson("她又看了看", "calm"));
        ActivityModels.Reply retried = models.cue(USER, 33, "OPEN", "夜曲", 200_000, 0, 0, false,
                new AiModelClient.Image(new byte[] {1, 2}, "image/jpeg")).reply();

        assertThat(retried.speech()).isEqualTo("她又看了看");
        assertThat(client.visionCalls.get()).isEqualTo(1);
        assertThat(client.calls.get()).isEqualTo(3);
    }

    @Test
    void budgetCountsOnlySuccessfulRuns() {
        for (int i = 0; i < 6; i++) seedRun("LISTEN:21", "FAILED", false);
        client.reply(cueJson("开始", "calm"));

        ActivityModels.Reply reply = models.cue(USER, 21, "OPEN", "夜曲", 200_000, 0, 0, false, null).reply();

        assertThat(reply.speech()).isEqualTo("开始");
        for (int i = 0; i < 4; i++) seedRun("LISTEN:22", "SUCCESS", false);
        ApiException error = catchThrowableOfType(() -> models.cue(USER, 22, "END", "夜曲", 200_000,
                200_000, 200_000, true, null), ApiException.class);

        assertThat(error).isNotNull();
        assertThat(error.getCode()).isEqualTo(42902);
    }

    @Test
    void serverQuotaExhaustedReturns42901() {
        stub("SERVER");
        when(quota.usedToday(USER)).thenReturn(40);
        when(quota.dailyLimit()).thenReturn(40);

        ApiException error = catchThrowableOfType(() -> models.cue(USER, 23, "OPEN", "夜曲",
                200_000, 0, 0, false, null), ApiException.class);

        assertThat(error).isNotNull();
        assertThat(error.getCode()).isEqualTo(42901);
        assertThat(client.calls.get()).isZero();
    }

    @Test
    void rejectedQuotaConsumptionReturns42901() {
        stub("SERVER");
        when(quota.usedToday(USER)).thenReturn(0);
        when(quota.dailyLimit()).thenReturn(40);
        when(quota.tryConsume(USER)).thenReturn(false);

        ApiException error = catchThrowableOfType(() -> models.cue(USER, 24, "OPEN", "夜曲",
                200_000, 0, 0, false, null), ApiException.class);

        assertThat(error).isNotNull();
        assertThat(error.getCode()).isEqualTo(42901);
    }

    private void seedRun(String key, String status, boolean vision) {
        jdbc.update("""
                INSERT INTO pet_ai_run(user_id,purpose,trigger_key,model,status,vision,created_at)
                VALUES (?,?,?,?,?,?,NOW(3))
                """, USER, "LISTEN_OPEN", key, "fake-model", status, vision);
    }

    private static final class StubClient implements AiModelClient {
        private final List<String> responses = new ArrayList<>();
        private final AtomicInteger calls = new AtomicInteger();
        private final AtomicInteger visionCalls = new AtomicInteger();
        private boolean vision;

        void reply(String response) {
            responses.add(response);
        }

        void replies(List<String> values) {
            responses.addAll(values);
        }

        void reset() {
            responses.clear();
            calls.set(0);
            visionCalls.set(0);
        }

        @Override public boolean available() { return true; }

        @Override public String modelName() { return "fake-model"; }

        @Override public boolean supportsVision() { return vision; }

        @Override public Flux<String> stream(String systemPrompt, String userPrompt) {
            int index = calls.getAndIncrement();
            String response = responses.isEmpty() ? "{}" : responses.get(Math.min(index, responses.size() - 1));
            return Flux.just(response);
        }

        @Override public Flux<String> streamWithUsage(String systemPrompt, String userPrompt,
                                                     Consumer<TokenUsage> usage) {
            usage.accept(new TokenUsage(10, 20));
            return stream(systemPrompt, userPrompt);
        }

        @Override public Flux<String> streamWithImage(String systemPrompt, String userPrompt, Image image,
                                                      Consumer<TokenUsage> usage) {
            if (image != null) visionCalls.incrementAndGet();
            return streamWithUsage(systemPrompt, userPrompt, usage);
        }
    }
}
