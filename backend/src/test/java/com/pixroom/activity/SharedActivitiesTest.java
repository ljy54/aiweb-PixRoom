package com.pixroom.activity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.ai.AiModelClient;
import com.pixroom.common.exception.ApiException;
import com.pixroom.life.LifeRepository;
import com.pixroom.life.LifeRuntimeService;
import com.pixroom.pet.PetDiaryService;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.PetRelationshipService;
import com.pixroom.pet.PetService;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.world.WorldEnvironment;
import com.pixroom.world.WorldService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 共同活动运行时：状态机、幂等、位置门槛、结束写入与并发/归属。 */
class SharedActivitiesTest {

    private static final long USER = 7L;
    private static final long OTHER = 8L;
    private static final long PET = 70L;
    private static final long OTHER_PET = 80L;
    private static final long MEDIA = 100L;
    private static final long DURATION = 200_000L;

    private ActivityTestSupport.Db db;
    private JdbcTemplate jdbc;
    private final ActivityModels models = mock(ActivityModels.class);
    private final PetService pets = mock(PetService.class);
    private final PetLifeService life = mock(PetLifeService.class);
    private final PetMemoryService memories = mock(PetMemoryService.class);
    private final PetDiaryService diaries = mock(PetDiaryService.class);
    private final PetRelationshipService relationships = mock(PetRelationshipService.class);
    private final LifeRuntimeService runtime = mock(LifeRuntimeService.class);
    private final WorldService world = mock(WorldService.class);
    private final AudioLibrary audio = mock(AudioLibrary.class);
    private final BookLibrary books = mock(BookLibrary.class);
    private SharedActivities activities;
    private final AtomicLong eventIds = new AtomicLong(500);
    private final AtomicLong memoryIds = new AtomicLong(900);

    @BeforeEach
    void setUp() {
        db = ActivityTestSupport.db("activities");
        jdbc = db.jdbc();
        TransactionTemplate tx = db.tx();
        ActivityTestSupport.seedOwner(jdbc, USER, PET);
        ActivityTestSupport.seedOwner(jdbc, OTHER, OTHER_PET);
        when(pets.requireOwned(USER)).thenReturn(pet(USER, PET));
        when(pets.requireOwned(OTHER)).thenReturn(pet(OTHER, OTHER_PET));
        when(audio.require(eq(USER), eq(MEDIA), anyBoolean())).thenReturn(song());
        when(audio.require(eq(OTHER), anyLong(), anyBoolean())).thenThrow(ActivitySql.missing());
        when(world.environment(USER)).thenReturn(environment("NIGHT", "CLEAR"));
        when(life.recordSharedActivity(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> new PetLifeEventVO(eventIds.incrementAndGet(),
                        invocation.getArgument(3), invocation.getArgument(2), "SHARED",
                        invocation.getArgument(4), invocation.getArgument(5), null, LocalDateTime.now()));
        when(memories.recordSharedActivity(anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyString(), anyInt()))
                .thenAnswer(invocation -> memoryIds.incrementAndGet());
        when(models.cue(eq(USER), anyLong(), anyString(), anyString(), anyLong(), anyLong(), anyLong(),
                anyBoolean(), any())).thenAnswer(invocation -> {
            String cue = invocation.getArgument(2);
            return generated("END".equals(cue) ? endReply() : reaction("她笑了"), 77L);
        });
        activities = new SharedActivities(jdbc, tx, new ObjectMapper(), audio, books, models, pets, life,
                memories, diaries, relationships, runtime, world);
    }

    @Test
    void startCreatesRunningActivityAndActiveReturnsIt() {
        SharedActivities.Activity activity = activities.start(USER, MEDIA, 0);

        assertThat(activity.activityId()).isPositive();
        assertThat(activity.kind()).isEqualTo("LISTEN");
        assertThat(activity.state()).isEqualTo("RUNNING");
        assertThat(activity.song().title()).isEqualTo("夜曲");
        assertThat(activity.petCue()).isEqualTo("sit");
        assertThat(jdbc.queryForObject("SELECT state FROM shared_activity WHERE id=?", String.class,
                activity.activityId())).isEqualTo("RUNNING");
        assertThat(activities.active(USER).activityId()).isEqualTo(activity.activityId());
    }

    @Test
    void concurrentStartSameUserReturns40902() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Object> start = () -> {
                gate.await();
                try {
                    return activities.start(USER, MEDIA, 0);
                } catch (ApiException e) {
                    return e;
                }
            };
            Future<Object> first = pool.submit(start);
            Future<Object> second = pool.submit(start);
            gate.countDown();
            List<Object> results = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));

            assertThat(results).hasSize(2);
            assertThat(results.stream().filter(SharedActivities.Activity.class::isInstance)).hasSize(1);
            List<ApiException> conflicts = results.stream()
                    .filter(ApiException.class::isInstance).map(ApiException.class::cast).toList();
            assertThat(conflicts).hasSize(1);
            assertThat(conflicts.get(0).getCode()).isEqualTo(40902);
            assertThat(ActivityTestSupport.activityCount(jdbc)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cueIsIdempotentAndSecondHitUsesCache() {
        long id = activities.start(USER, MEDIA, 0).activityId();

        ActivityModels.Reply first = activities.cue(USER, id, new SharedActivities.Cue("OPEN", 0, 0, null));
        ActivityModels.Reply second = activities.cue(USER, id, new SharedActivities.Cue("OPEN", 0, 0, null));

        assertThat(second.speech()).isEqualTo(first.speech());
        verify(models, times(1)).cue(eq(USER), eq(id), eq("OPEN"), anyString(), anyLong(), anyLong(),
                anyLong(), anyBoolean(), any());
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM activity_event WHERE activity_id=? AND type='REACTION' AND cue='OPEN'",
                Long.class, id)).isEqualTo(1);
    }

    @Test
    void midRequiresFortyFivePercentAndEndRequiresLastTenSeconds() {
        long id = activities.start(USER, MEDIA, 0).activityId();

        ApiException earlyMid = catchThrowableOfType(() -> activities.cue(USER, id,
                new SharedActivities.Cue("MID", 0, 89_000, null)), ApiException.class);
        ApiException earlyEnd = catchThrowableOfType(() -> activities.cue(USER, id,
                new SharedActivities.Cue("END", DURATION, 189_000, null)), ApiException.class);

        assertThat(earlyMid.getCode()).isEqualTo(40904);
        assertThat(earlyEnd.getCode()).isEqualTo(40904);
        assertThat(activities.cue(USER, id, new SharedActivities.Cue("MID", 0, 90_000, null)).speech())
                .isNotBlank();
        assertThat(activities.cue(USER, id,
                new SharedActivities.Cue("END", DURATION, DURATION - 10_500, null)).speech()).isNotBlank();
    }

    @Test
    void invalidSnapshotDegradesOpenToTextOnly() {
        long id = activities.start(USER, MEDIA, 0).activityId();
        String snapshot = Base64.getEncoder().encodeToString("definitely not a jpeg".getBytes());

        ActivityModels.Reply reply = activities.cue(USER, id,
                new SharedActivities.Cue("OPEN", 0, 0, snapshot));

        assertThat(reply.speech()).isEqualTo("她笑了");
        ArgumentCaptor<AiModelClient.Image> image = ArgumentCaptor.forClass(AiModelClient.Image.class);
        verify(models).cue(eq(USER), eq(id), eq("OPEN"), anyString(), anyLong(), anyLong(), anyLong(),
                anyBoolean(), image.capture());
        assertThat(image.getValue()).isNull();
    }

    @Test
    void cancelSavesProgressAndCancelsActivity() {
        long id = activities.start(USER, MEDIA, 0).activityId();

        activities.cancel(USER, id, 123_000L, 5_000L, null, null);

        assertThat(jdbc.queryForObject("SELECT state FROM shared_activity WHERE id=?", String.class, id))
                .isEqualTo("CANCELLED");
        String progress = jdbc.queryForObject("SELECT progress_json FROM shared_activity WHERE id=?",
                String.class, id);
        assertThat(progress).contains("\"positionMs\":123000");
        assertThat(activities.active(USER)).isNull();
    }

    @Test
    void finishCompletedWritesReflectionAndRepeatedFinishDoesNotDuplicate() {
        long id = activities.start(USER, MEDIA, 0).activityId();

        ActivityModels.Reply result = activities.finish(USER, id,
                new SharedActivities.Finish(DURATION, DURATION, true, null, null));

        assertThat(result).isNotNull();
        assertThat(result.reflection()).isEqualTo("一起听歌很开心");
        assertThat(result.memoryId()).isNotNull();
        assertThat(result.lifeEventId()).isNotNull();
        assertThat(jdbc.queryForObject("SELECT state FROM shared_activity WHERE id=?", String.class, id))
                .isEqualTo("ENDED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM activity_reflection WHERE activity_id=?",
                Long.class, id)).isEqualTo(1);
        verify(life, times(1)).recordSharedActivity(eq(USER), eq(id), eq("LISTEN"), anyString(),
                anyString(), anyString());
        verify(memories, times(1)).recordSharedActivity(eq(USER), eq(id), anyLong(), eq("LISTEN"), anyString(),
                anyString(), anyInt());
        verify(diaries, times(1)).createDraft(eq(USER), any());

        ActivityModels.Reply repeated = activities.finish(USER, id,
                new SharedActivities.Finish(DURATION, DURATION, true, null, null));

        assertThat(repeated.memoryId()).isEqualTo(result.memoryId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM activity_reflection WHERE activity_id=?",
                Long.class, id)).isEqualTo(1);
        verify(life, times(1)).recordSharedActivity(anyLong(), anyLong(), anyString(), anyString(),
                anyString(), anyString());
        verify(memories, times(1)).recordSharedActivity(anyLong(), anyLong(), anyLong(), anyString(), anyString(),
                anyString(), anyInt());
        verify(diaries, times(1)).createDraft(anyLong(), any());
    }

    @Test
    void shortUnfinishedListenIsCancelledWithoutAiMemory() {
        long id = activities.start(USER, MEDIA, 0).activityId();

        assertThat(activities.finish(USER, id,
                new SharedActivities.Finish(5_000, 100_000, false, null, null))).isNull();

        assertThat(jdbc.queryForObject("SELECT state FROM shared_activity WHERE id=?", String.class, id))
                .isEqualTo("CANCELLED");
        verify(life, never()).recordSharedActivity(anyLong(), anyLong(), anyString(), anyString(),
                anyString(), anyString());
        verify(diaries, never()).createDraft(anyLong(), any());
    }

    @Test
    void otherUsersIdReturns40901() {
        long id = activities.start(USER, MEDIA, 0).activityId();

        ApiException read = catchThrowableOfType(() -> activities.get(OTHER, id), ApiException.class);
        ApiException cancel = catchThrowableOfType(() -> activities.cancel(OTHER, id, 0L, 0L, null, null),
                ApiException.class);

        assertThat(read.getCode()).isEqualTo(40901);
        assertThat(cancel.getCode()).isEqualTo(40901);
        assertThat(jdbc.queryForObject("SELECT state FROM shared_activity WHERE id=?", String.class, id))
                .isEqualTo("RUNNING");
    }

    @Test
    void stargazingInDaylightReturns40904() {
        when(world.environment(USER)).thenReturn(environment("DAY", "CLEAR"));

        ApiException error = catchThrowableOfType(() -> activities.startStargazing(USER, null, false),
                ApiException.class);

        assertThat(error.getCode()).isEqualTo(40904);
        assertThat(ActivityTestSupport.activityCount(jdbc)).isZero();
    }

    @Test
    void stargazingStoryIsCachedAndFinishWritesReflection() {
        long id = activities.startStargazing(USER, null, false).activityId();
        SharedActivities.Sky sky = activities.get(USER, id).sky();
        when(models.star(USER, id, sky.constellation(), sky.dayPhase(), sky.weather()))
                .thenReturn(generated(endReply(), 88L));

        SharedActivities.Story story = activities.story(USER, id,
                new SharedActivities.StoryRequest(sky.constellation(), sky.dayPhase(), sky.weather()));
        SharedActivities.Story cached = activities.story(USER, id,
                new SharedActivities.StoryRequest(sky.constellation(), sky.dayPhase(), sky.weather()));

        assertThat(story.story()).isEqualTo("听完了");
        assertThat(cached.story()).isEqualTo("听完了");
        verify(models, times(1)).star(USER, id, sky.constellation(), sky.dayPhase(), sky.weather());

        ActivityModels.Reply result = activities.finish(USER, id,
                new SharedActivities.Finish(0, 0, true, null, null));

        assertThat(result).isNotNull();
        assertThat(jdbc.queryForObject("SELECT state FROM shared_activity WHERE id=?", String.class, id))
                .isEqualTo("ENDED");
        verify(world).recordSharedStargazingNight(eq(USER), anyLong());
        verify(diaries, times(1)).createDraft(eq(USER), any());
    }

    @Test
    void staleHeartbeatIsRejectedAndExpiryRestoresAutonomousPlanning() {
        long id = activities.start(USER, MEDIA, 0).activityId();
        LifeRepository repository = new LifeRepository(jdbc);
        assertThat(repository.sharedActivityRunning(USER)).isTrue();

        jdbc.update("UPDATE shared_activity SET last_heartbeat_at=NOW(3) - INTERVAL '3' HOUR WHERE id=?", id);
        ApiException error = catchThrowableOfType(() -> activities.heartbeat(USER, id), ApiException.class);

        assertThat(error.getCode()).isEqualTo(40901);
        // 心跳过期不再阻塞生活调度；定时任务再把活动置 CANCELLED，避免僵尸状态。
        assertThat(repository.sharedActivityRunning(USER)).isFalse();
        activities.expireStale();
        assertThat(jdbc.queryForObject("SELECT state FROM shared_activity WHERE id=?", String.class, id))
                .isEqualTo("CANCELLED");
        assertThat(repository.sharedActivityRunning(USER)).isFalse();
    }

    @Test
    void freshHeartbeatRefreshesActivity() {
        long id = activities.start(USER, MEDIA, 0).activityId();
        jdbc.update("UPDATE shared_activity SET last_heartbeat_at=NOW(3) - INTERVAL '1' HOUR WHERE id=?", id);

        activities.heartbeat(USER, id);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM shared_activity WHERE id=? AND last_heartbeat_at > NOW(3) - INTERVAL '10' MINUTE",
                Long.class, id)).isEqualTo(1);
    }

    private static Pet pet(long userId, long petId) {
        Pet pet = new Pet();
        pet.setId(petId);
        pet.setUserId(userId);
        pet.setName("小鲸");
        pet.setMood(70);
        return pet;
    }

    private static AudioLibrary.Audio song() {
        return new AudioLibrary.Audio(MEDIA, "夜曲", "audio/mpeg", 1_024L, DURATION);
    }

    private static WorldEnvironment environment(String phase, String weather) {
        long now = System.currentTimeMillis();
        return new WorldEnvironment(now, phase, weather, now + 3_600_000L, 5L);
    }

    private static ActivityModels.Reply reaction(String speech) {
        return new ActivityModels.Reply(speech, new ActivityModels.Tts(1.0, 1.0, "soft", "browser"),
                "calm", null, null, null, null, null);
    }

    private static ActivityModels.Reply endReply() {
        return new ActivityModels.Reply("听完了", new ActivityModels.Tts(1.0, 1.0, "soft", "browser"),
                "calm", "一起听歌很开心", "夜曲的晚上", "安静地听完了这首歌", null, null);
    }

    private static ActivityModels.Generated generated(ActivityModels.Reply reply, long runId) {
        return new ActivityModels.Generated(reply, runId);
    }
}
