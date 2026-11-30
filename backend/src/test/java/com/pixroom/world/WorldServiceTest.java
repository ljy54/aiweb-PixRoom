package com.pixroom.world;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.exception.ApiException;
import com.pixroom.pet.PetLifeService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorldServiceTest {
    JdbcTemplate jdbc; WorldRepository repository; WorldService service; TransactionTemplate tx;
    MutableClock clock; PetLifeService life; HomeLayoutProvider home;
    @BeforeEach void setup() {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE private_world(user_id BIGINT PRIMARY KEY, version BIGINT NOT NULL, state_json LONGTEXT NOT NULL)");
        repository = new WorldRepository(jdbc, new ObjectMapper());
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        clock = new MutableClock(Instant.parse("2026-11-04T04:00:00Z"));
        home = mock(HomeLayoutProvider.class);
        when(home.load(anyLong())).thenAnswer(a -> WorldLayouts.homeFallback());
        life = mock(PetLifeService.class);
        service = new WorldService(repository, home, life, clock, LifeBridge.INERT);
    }
    <T> T inTx(Supplier<T> operation) { return tx.execute(s -> operation.get()); }
    WorldSnapshot init(long user) { return inTx(() -> service.reconcile(user)); }
    @Test void sharedActivityEarlyReturnStillAdvancesReconcileTimeAndSkipsOfflineNote() {
        init(1);
        LifeBridge running = new LifeBridge() {
            @Override public boolean aiManaged(long userId) { return true; }
            @Override public boolean sharedActivityRunning(long userId) { return true; }
            @Override public void userChanged(long userId, String reason) { }
        };
        WorldService withActivity = new WorldService(repository, home, life, clock, running);
        WorldState before = repository.find(1, false);
        long reconcileBefore = before.lastReconciledAt;
        long versionBefore = before.version;
        clock.plus(400_000);

        WorldTick tick = inTx(() -> withActivity.tick(1));

        WorldState after = repository.find(1, false);
        assertThat(after.lastReconciledAt).isEqualTo(clock.millis()).isGreaterThan(reconcileBefore);
        assertThat(after.version).isEqualTo(versionBefore);
        assertThat(tick.snapshot().offlineNote()).isNull();
        assertThat(tick.outcomes()).isEmpty();
        verify(life, never()).recordWorldEvent(anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString());
    }
    @Test void m3OutdoorActivitiesUseServerTimingAndSettleOnce(){
        init(1);
        for(String type:List.of("SIT_SWING","TOUCH_WATER","SEAT","WATCH")){
            String code=type.equals("TOUCH_WATER")?"BEACH":"GARDEN";
            inTx(()->{var state=repository.find(1,true);state.actor.scene=code;state.actor.state="IDLE";state.actor.x=1;state.actor.y=10;repository.save(1,state);return null;});
            var started=inTx(()->service.activity(1,type));
            assertThat(started.actor().interaction.type()).isEqualTo(type);
            assertThat(started.actor().endsAt-started.actor().pathEndsAt).isEqualTo(ActivityType.valueOf(type).durationMs);
            assertThatThrownBy(()->inTx(()->service.activity(1,type))).isInstanceOf(ApiException.class);
            clock.plus(12000);inTx(()->service.reconcile(1));
            assertThat(service.get(1).actor().state).isEqualTo("IDLE");
        }
    }
    @Test void modelCreationNeedsEvidenceAndNeverBuildsWithoutConsent() {
        init(1);
        inTx(() -> {
            var state=repository.find(1,true);
            state.actor.scene="GARDEN"; state.actor.state="IDLE"; state.actor.x=10; state.actor.y=8;
            state.collection.add("shell"); state.readEvidence.addAll(List.of("read:1","read:2","read:3"));
            repository.save(1,state);
            return null;
        });
        inTx(()->service.planCreation(1,"DECORATE","shell","摆放找到的贝壳",901));
        inTx(()->service.planCreation(1,"DECORATE","shell","摆放找到的贝壳",901));
        assertThat(service.get(1).scenes().get(1).placements).hasSize(1);
        assertThatThrownBy(()->inTx(()->service.planCreation(1,"DECORATE","shell","再摆一次",902))).isInstanceOf(ApiException.class);
        inTx(()->service.planCreation(1,"PROPOSE_BUILDING","reading_pavilion","想有个安静读书的地方",903));
        assertThat(service.get(1).proposals()).hasSize(1);
        assertThat(service.get(1).proposals().get(0).status).isEqualTo("PENDING");
        assertThat(service.get(1).scenes().get(1).placements).noneMatch(p->"BUILDING".equals(p.kind));
    }
    WorldSnapshot activity(long user, String type) {
        inTx(() -> service.activity(user, type)); clock.plus(120_000);
        return inTx(() -> service.reconcile(user));
    }
    @Test void getIsReadOnlyAndUsersCannotModifyEachOthersObjects() {
        assertThatThrownBy(() -> service.get(1)).isInstanceOf(ApiException.class);
        init(1); init(2);
        WorldSnapshot one = inTx(() -> service.addPlacement(1, "shell", 3, 3, 1));
        String id = one.scenes().get(1).placements.get(0).id;
        assertThatThrownBy(() -> inTx(() -> service.removePlacement(2, id, 1))).isInstanceOf(ApiException.class);
        long version = service.get(1).version(); clock.plus(1_000_000);
        assertThat(service.get(1).version()).isEqualTo(version);
        assertThat(service.get(1).scenes().get(1).placements.get(0).active).isTrue();
    }
    @Test void completionEvidenceIsIdempotentAndBuildingsNeedSpecificRevisionConsent() {
        init(1);
        for (int i=0;i<3;i++) activity(1, "READ");
        WorldSnapshot s = service.get(1);
        assertThat(s.scenes().get(1).placements).noneMatch(p -> p.kind.equals("BUILDING"));
        var proposal = s.proposals().get(0);
        inTx(() -> service.relocate(1, proposal.id, 13, 1, proposal.revision));
        assertThatThrownBy(() -> inTx(() -> service.respond(1, proposal.id, "ACCEPT", proposal.revision)))
                .isInstanceOf(ApiException.class);
        WorldSnapshot built = inTx(() -> service.respond(1, proposal.id, "ACCEPT", proposal.revision+1));
        String building = built.proposals().get(0).completedPlacementId;
        inTx(() -> service.respond(1, proposal.id, "ACCEPT", proposal.revision+1));
        assertThat(service.get(1).scenes().get(1).placements.stream().filter(p -> p.kind.equals("BUILDING")).count()).isEqualTo(1);
        assertThat(built.scenes().get(1).placements).anyMatch(p -> p.id.equals(building));
    }
    @Test void travelPersistsBothPhasesAndRefreshCompletesWithoutCallback() {
        init(1); WorldSnapshot s = inTx(() -> service.travel(1,"GARDEN"));
        assertThat(s.actor().travelPhase).isEqualTo("APPROACH_EXIT");
        clock.plus(30_000); s = inTx(() -> service.reconcile(1));
        assertThat(s.actor().scene).isEqualTo("GARDEN");
        assertThat(s.actor().state).isNotEqualTo("TRAVELING");
        assertThat(service.get(1).scenes().get(1).walkable[1][1]).isTrue();
    }
    @Test void decorationDailyLimitUndoDoesNotRefundAndNextShanghaiDayResets() {
        init(1); inTx(() -> service.travel(1,"GARDEN")); clock.plus(30_000); inTx(() -> service.reconcile(1));
        for(int i=0;i<4;i++) activity(1,"LOOK_PLANTS");
        var placed = service.get(1).scenes().get(1).placements;
        assertThat(placed.stream().filter(p -> p.source.equals("PET")).count()).isEqualTo(2);
        String id=placed.get(0).id;
        inTx(() -> service.decoration(1,id,false)); activity(1,"LOOK_PLANTS");
        assertThat(service.get(1).scenes().get(1).placements.stream().filter(p -> p.active).count()).isEqualTo(1);
        inTx(() -> service.decoration(1,id,true));
        clock.set(Instant.parse("2026-11-04T16:01:00Z"));
        inTx(() -> service.poke(1)); activity(1,"LOOK_PLANTS");
        assertThat(service.get(1).scenes().get(1).placements.stream().filter(p -> p.active).count()).isEqualTo(3);
    }
    @Test void sleepRejectsFloorAndTravelButExplicitPokeWakes() {
        init(1); clock.set(Instant.parse("2026-11-04T18:00:00Z"));
        assertThat(inTx(() -> service.reconcile(1)).actor().state).isEqualTo("SLEEPING");
        assertThatThrownBy(() -> inTx(() -> service.move(1,4,10))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> inTx(() -> service.travel(1,"GARDEN"))).isInstanceOf(ApiException.class);
        assertThat(inTx(() -> service.poke(1)).actor().state).isEqualTo("IDLE");
    }
    @Test void stargazingNeedsThreeDifferentRealNightsAndDaytimeCannotQualify() {
        init(1); inTx(() -> service.travel(1,"GARDEN")); clock.plus(30_000); inTx(() -> service.reconcile(1));
        assertThatThrownBy(() -> inTx(() -> service.activity(1,"STARGAZE"))).isInstanceOf(ApiException.class);
        for(int day=4;day<=6;day++) {
            clock.set(Instant.parse("2026-11-0"+day+"T12:00:00Z")); inTx(() -> service.poke(1));
            activity(1,"STARGAZE"); activity(1,"STARGAZE");
            if(day<6) assertThat(service.get(1).proposals()).isEmpty();
        }
        assertThat(service.get(1).proposals()).anyMatch(p -> p.template.equals("stargazing_deck"));
    }
    @Test void simultaneousReconcileUsesRealDatabaseLockAndSingleWorldIdentity() throws Exception {
        init(1); inTx(() -> service.activity(1,"READ")); clock.plus(120_000);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try { var a=pool.submit(() -> inTx(() -> service.reconcile(1))); var b=pool.submit(() -> inTx(() -> service.reconcile(1)));
            a.get(10,TimeUnit.SECONDS); b.get(10,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM private_world",Integer.class)).isEqualTo(1);
        verify(life,times(1)).recordWorldEvent(eq(1L),eq("HOME"),eq("READ"),anyString(),anyString(),anyString());
    }
    @Test void concurrentFirstInitializationIsUniqueWithoutAnExistingLockRow() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {var a=pool.submit(() -> init(1));var b=pool.submit(() -> init(1));a.get(10,TimeUnit.SECONDS);b.get(10,TimeUnit.SECONDS);}
        finally {pool.shutdownNow();}
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM private_world",Integer.class)).isEqualTo(1);
    }
    @Test void acceptAndRejectRaceHasOneWinnerAndNoPartialBuilding() throws Exception {
        init(1); for(int i=0;i<3;i++)activity(1,"READ");var p=service.get(1).proposals().get(0);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        List<Future<?>> futures=new ArrayList<>();
        try {
            for(String decision:List.of("ACCEPT","REJECT"))futures.add(pool.submit(() -> {
                try {inTx(() -> service.respond(1,p.id,decision,p.revision));}catch(ApiException conflict){assertThat(conflict.getHttpStatus()).isEqualTo(409);}
            }));
            for(var future:futures)future.get(10,TimeUnit.SECONDS);
        } finally {pool.shutdownNow();}
        var result=service.get(1);var status=result.proposals().get(0).status;
        assertThat(status).isIn("COMPLETED","REJECTED");
        assertThat(result.scenes().get(1).placements.stream().filter(o->o.kind.equals("BUILDING")).count()).isEqualTo(status.equals("COMPLETED")?1:0);
    }
    @Test void rejectedAndRemovedBuildingsRespectSevenDayCooldown() {
        init(1);for(int i=0;i<3;i++)activity(1,"READ");var p=service.get(1).proposals().get(0);
        inTx(() -> service.respond(1,p.id,"REJECT",p.revision));
        clock.plus(86_400_000);
        assertThatThrownBy(() -> inTx(() -> service.propose(1,"reading_pavilion"))).isInstanceOf(ApiException.class).hasMessageContaining("7天");
        clock.plus(6*86_400_000L);inTx(() -> service.propose(1,"reading_pavilion"));
        var next=service.get(1).proposals().get(1);
        var built=inTx(() -> service.respond(1,next.id,"ACCEPT",next.revision));
        inTx(() -> service.removePlacement(1,built.proposals().get(1).completedPlacementId,built.scenes().get(1).version));
        clock.plus(86_400_000);
        assertThatThrownBy(() -> inTx(() -> service.propose(1,"reading_pavilion"))).isInstanceOf(ApiException.class).hasMessageContaining("7天");
    }
    @Test void offlineCompletesOnlySavedActivityWithoutDecoratingOrBuildingAndNotesCapAtThree() {
        init(1);inTx(() -> service.travel(1,"GARDEN"));clock.plus(30_000);inTx(() -> service.reconcile(1));
        for(int i=0;i<4;i++){
            inTx(() -> service.activity(1,"READ"));clock.plus(360_000);
            var result=inTx(() -> service.reconcile(1));
            if(i<3)assertThat(result.offlineNote()).contains("离线小记");else assertThat(result.offlineNote()).isNull();
            assertThat(result.scenes().get(1).placements).isEmpty();assertThat(result.proposals()).isEmpty();
        }
        assertThat(inTx(() -> service.reconcile(1)).offlineNote()).isNull();
        assertThat(repository.find(1,false).dailyOffline.values()).containsExactly(3);
    }
    @Test void autonomousDecorationsCapAtSixPersistAcrossReloadAndCannotUndoTakenOverObject() {
        init(1);inTx(() -> service.travel(1,"GARDEN"));clock.plus(30_000);inTx(() -> service.reconcile(1));
        for(int day=4;day<=7;day++){
            clock.set(Instant.parse("2026-11-0"+day+"T04:00:00Z"));inTx(() -> service.poke(1));
            activity(1,"LOOK_PLANTS");activity(1,"LOOK_PLANTS");
        }
        var result=service.get(1);assertThat(result.scenes().get(1).placements).hasSize(6);
        var p=result.scenes().get(1).placements.get(0);
        inTx(() -> service.movePlacement(1,p.id,16,7,result.scenes().get(1).version));
        assertThatThrownBy(() -> inTx(() -> service.decoration(1,p.id,false))).isInstanceOf(ApiException.class).hasMessageContaining("接管");
        verify(life).invalidateWorldObjectMemory(1,p.id);
    }
    @Test void impossibleOrOverflowingPlacementDoesNotMutateWorld() {
        init(1);long version=service.get(1).version();
        assertThatThrownBy(() -> inTx(() -> service.addPlacement(1,"shell",Integer.MAX_VALUE,4,1))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> inTx(() -> service.addPlacement(1,"reading_pavilion",3,3,1))).isInstanceOf(ApiException.class);
        assertThat(service.get(1).version()).isEqualTo(version);
    }
    @Test void blockedExitAndMissingLandingNeverLeavePermanentTravel() {
        init(1);inTx(() -> service.travel(1,"GARDEN"));
        HomeLayoutProvider changed=mock(HomeLayoutProvider.class);
        when(changed.load(anyLong())).thenAnswer(a->{var s=WorldLayouts.homeFallback();s.walkable[11][19]=false;return s;});
        service=new WorldService(repository,changed,life,clock, LifeBridge.INERT);clock.plus(30_000);
        var blocked=inTx(() -> service.reconcile(1));
        assertThat(blocked.actor().scene).isEqualTo("HOME");assertThat(blocked.actor().state).isEqualTo("IDLE");
        service=new WorldService(repository,mockHome(),life,clock, LifeBridge.INERT);
        inTx(() -> service.travel(1,"GARDEN"));clock.plus(30_000);inTx(() -> service.reconcile(1));
        inTx(() -> service.travel(1,"HOME"));
        when(changed.load(anyLong())).thenAnswer(a->{var s=WorldLayouts.homeFallback();for(var row:s.walkable)Arrays.fill(row,false);return s;});
        service=new WorldService(repository,changed,life,clock, LifeBridge.INERT);clock.plus(30_000);
        var failed=inTx(() -> service.reconcile(1));assertThat(failed.actor().scene).isEqualTo("GARDEN");assertThat(failed.actor().state).isEqualTo("IDLE");
    }
    @Test void publicPathsIncludeOriginAndFinishWalkingBeforeActivityOrCrossingEnds() {
        var initial=init(1);var reading=inTx(() -> service.activity(1,"READ"));
        assertThat(reading.actor().path.get(0)).isEqualTo(new WorldState.Cell(initial.actor().x,initial.actor().y));
        assertThat(reading.actor().pathEndsAt-reading.actor().startedAt).isEqualTo((reading.actor().path.size()-1)*100L);
        assertThat(reading.actor().endsAt-reading.actor().pathEndsAt).isEqualTo(45_000);
        clock.plus(120_000);inTx(() -> service.reconcile(1));
        var traveling=inTx(() -> service.travel(1,"GARDEN"));
        assertThat(traveling.actor().endsAt-traveling.actor().pathEndsAt).isEqualTo(1_500);
        clock.plus(traveling.actor().pathEndsAt-clock.millis()+1);
        assertThat(inTx(() -> service.reconcile(1)).actor().travelPhase).isEqualTo("CROSS_SCENE");
    }
    @Test void wallArtLookUpTargetsExactComponentAndFinishesQuickly() {
        init(1);
        var homeScene = WorldLayouts.homeFallback();
        homeScene.hotspots.add(new WorldState.Hotspot("LOOK_UP", "蓝色挂画", 10, 10, 42L, "[]"));
        when(home.load(1L)).thenReturn(homeScene);
        assertThatThrownBy(() -> inTx(() -> service.activity(1, "LOOK_UP", 99L)))
                .isInstanceOf(ApiException.class);
        WorldSnapshot started = inTx(() -> service.activity(1, "LOOK_UP", 42L));
        assertThat(started.actor().state).isEqualTo("ACTING");
        assertThat(started.actor().activity).isEqualTo("LOOK_UP");
        assertThat(started.actor().targetComponentId).isEqualTo(42L);
        assertThat(started.actor().endsAt - started.actor().startedAt).isLessThan(20_000L);
        clock.plus(30_000);
        assertThat(inTx(() -> service.reconcile(1)).actor().state).isEqualTo("IDLE");
    }
    @Test void beachCollectsPrivatelyAndOnlyDecoratesAfterReturningToGarden() {
        init(1);inTx(() -> service.travel(1,"BEACH"));clock.plus(60_000);inTx(() -> service.reconcile(1));
        var found=activity(1,"COLLECT_SHELL");assertThat(found.collection()).containsExactly("shell");
        assertThat(found.scenes().get(1).placements).isEmpty();
        inTx(() -> service.travel(1,"GARDEN"));clock.plus(30_000);inTx(() -> service.reconcile(1));
        var garden=activity(1,"LOOK_PLANTS");assertThat(garden.scenes().get(1).placements).anyMatch(p->p.template.equals("shell"));
    }
    @Test void removingRealActivityFurnitureBeforeCompletionCannotFabricateReadingEvidence() {
        var home=mock(HomeLayoutProvider.class);
        when(home.load(anyLong())).thenAnswer(a->{var room=WorldLayouts.homeFallback();room.hotspots.clear();room.hotspots.add(new WorldState.Hotspot("READ","真实书架",7,11,42L,"[\"书本\"]"));return room;});
        service=new WorldService(repository,home,life,clock, LifeBridge.INERT);init(1);inTx(() -> service.activity(1,"READ"));
        assertThat(repository.find(1,false).actor.targetComponentId).isEqualTo(42L);
        when(home.load(anyLong())).thenAnswer(a->{var room=WorldLayouts.homeFallback();room.hotspots.clear();return room;});
        clock.plus(120_000);inTx(() -> service.reconcile(1));
        assertThat(repository.find(1,false).readEvidence).isEmpty();
        verify(life,never()).recordWorldEvent(anyLong(),anyString(),eq("READ"),anyString(),anyString(),anyString());
    }
    @Test void legacyHomeActorInOldWallRowSnapsToWalkableFloorAfterGridMigration() {
        HomeLayoutProvider migrated = mock(HomeLayoutProvider.class);
        when(migrated.load(anyLong())).thenAnswer(a -> home24x16());
        service = new WorldService(repository, migrated, life, clock, LifeBridge.INERT);
        init(1);
        inTx(() -> {
            WorldState s = repository.find(1, true);
            s.actor.scene = "HOME"; s.actor.state = "IDLE"; s.actor.x = 3; s.actor.y = 8;
            repository.save(1, s);
            return null;
        });
        WorldSnapshot healed = inTx(() -> service.reconcile(1));
        assertThat(healed.actor().y).isGreaterThanOrEqualTo(10);
        assertThat(healed.actor().x).isEqualTo(3);
        assertThat(healed.scenes().get(0).walkable[healed.actor().y][healed.actor().x]).isTrue();
        WorldSnapshot again = inTx(() -> service.reconcile(1));
        assertThat(again.actor().x).isEqualTo(healed.actor().x);
        assertThat(again.actor().y).isEqualTo(healed.actor().y);
    }
    /** 24×16 HOME：地板从 y=10 开始，GARDEN 出口在右边缘 (23,11)。 */
    private static WorldState.Scene home24x16() {
        WorldState.Scene s = WorldLayouts.homeFallback();
        s.width = 24; s.height = 16;
        s.walkable = new boolean[16][24];
        for (int y = 10; y < 16; y++) for (int x = 0; x < 24; x++) s.walkable[y][x] = true;
        s.entry = new WorldState.Cell(22, 11);
        s.portals.clear();
        s.portals.add(new WorldState.Portal("GARDEN", 23, 11));
        return s;
    }
    @Test void snapshotCarriesDeterministicEnvironmentAndEnvironmentEndpointMatches() {
        WorldSnapshot snapshot = init(1);
        WorldEnvironment env = snapshot.environment();
        assertThat(env).isNotNull();
        assertThat(env.serverTime()).isEqualTo(snapshot.serverTime());
        assertThat(env.phase()).isIn(WeatherProvider.PHASES);
        assertThat(env.weather()).isIn(WeatherProvider.WEATHERS);
        assertThat(env.weather()).isNotEqualTo("METEOR");
        assertThat(env.weatherUntil()).isGreaterThan(env.serverTime());
        assertThat(env.seed()).isGreaterThanOrEqualTo(0L);
        // 同一时刻：世界快照内嵌 environment、GET /api/world、独立 environment() 三者一致
        assertThat(service.get(1).environment()).isEqualTo(env);
        assertThat(service.environment(1)).isEqualTo(env);
        // 时间推进后字段仍然稳定有效
        clock.plus(5 * 3_600_000L);
        WorldEnvironment later = service.environment(1);
        assertThat(later.serverTime()).isGreaterThan(env.serverTime());
        assertThat(later.phase()).isIn(WeatherProvider.PHASES);
        assertThat(later.weather()).isIn(WeatherProvider.WEATHERS);
        assertThat(later.weatherUntil()).isGreaterThan(later.serverTime());
    }
    HomeLayoutProvider mockHome(){var h=mock(HomeLayoutProvider.class);when(h.load(anyLong())).thenAnswer(a->WorldLayouts.homeFallback());return h;}
    static class MutableClock extends Clock {
        Instant instant; MutableClock(Instant i){instant=i;} void plus(long ms){instant=instant.plusMillis(ms);} void set(Instant i){instant=i;}
        public ZoneId getZone(){return ZoneId.of("Asia/Shanghai");} public Clock withZone(ZoneId z){return this;} public Instant instant(){return instant;}
    }
    @Test void environmentAutoAndOldJsonStayCompatible() throws Exception {
        init(1);
        var tree=new ObjectMapper().readTree(jdbc.queryForObject("SELECT state_json FROM private_world WHERE user_id=1",String.class));
        ((com.fasterxml.jackson.databind.node.ObjectNode)tree).remove(List.of("weatherOverride","phaseOverride"));
        jdbc.update("UPDATE private_world SET state_json=? WHERE user_id=1",tree.toString());
        long version=service.get(1).version();
        assertThat(service.environment(1)).isEqualTo(WeatherProvider.environment(1,clock.millis()));
        assertThat(service.get(1).version()).isEqualTo(version);
    }
    @Test void manualWeatherSurvivesRepositoryReloadAndTime() {
        init(1);inTx(()->service.setEnvironment(1,"RAIN","AUTO",false));clock.plus(2*86400000L);
        var restarted=new WorldService(new WorldRepository(jdbc,new ObjectMapper()),home,life,clock,LifeBridge.INERT);
        assertThat(restarted.environment(1).weather()).isEqualTo("RAIN");
        assertThat(restarted.environment(1).manual()).isTrue();
        assertThat(restarted.environment(1).phase()).isEqualTo(WeatherProvider.environment(1,clock.millis()).phase());
    }
    @Test void manualPhaseAndSnapshotEndpointAgree() {
        init(1);var changed=inTx(()->service.setEnvironment(1,"AUTO","DAWN",false));
        assertThat(changed.environment().phase()).isEqualTo("DAWN");
        assertThat(service.get(1).environment()).isEqualTo(service.environment(1));
        assertThat(changed.environment().weather()).isEqualTo(WeatherProvider.environment(1,clock.millis()).weather());
    }
    @Test void resetRestoresBothAutomaticSelections() {
        init(1);inTx(()->service.setEnvironment(1,"SNOW","NIGHT",false));
        var reset=inTx(()->service.setEnvironment(1,null,null,true));
        assertThat(reset.environment()).isEqualTo(WeatherProvider.environment(1,clock.millis()));
        assertThat(reset.environment().manual()).isFalse();
    }
    @Test void invalidEnvironmentDoesNotWriteState() {
        init(1);long version=service.get(1).version();
        for(String value:List.of("rain","INVALID","","<script>"))
            assertThatThrownBy(()->inTx(()->service.setEnvironment(1,value,"AUTO",false))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->inTx(()->service.setEnvironment(1,"AUTO","MIDNIGHT",false))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->inTx(()->service.setEnvironment(1,null,null,false))).isInstanceOf(ApiException.class);
        assertThat(service.get(1).version()).isEqualTo(version);
    }
    @Test void meteorSelectsNightAndCallsAreIdempotentAndUserScoped() {
        init(1);init(2);var changed=inTx(()->service.setEnvironment(1,"METEOR","DAY",false));
        assertThat(changed.environment().weather()).isEqualTo("METEOR");
        assertThat(changed.environment().phaseOverride()).isEqualTo("NIGHT");
        assertThat(inTx(()->service.setEnvironment(1,"METEOR","AUTO",false)).version()).isEqualTo(changed.version());
        assertThat(service.environment(2)).isEqualTo(WeatherProvider.environment(2,clock.millis()));
    }
    @Test void environmentEditNeverSettlesActivityOrChangesItsClock() throws Exception {
        init(1);inTx(()->service.activity(1,"READ"));
        var before=repository.find(1,false);clock.plus(120000);
        inTx(()->service.setEnvironment(1,"RAIN","NIGHT",false));
        var after=repository.find(1,false);var json=new ObjectMapper();
        assertThat(json.writeValueAsString(after.actor)).isEqualTo(json.writeValueAsString(before.actor));
        assertThat(after.sequence).isEqualTo(before.sequence);
        assertThat(after.lastReconciledAt).isEqualTo(before.lastReconciledAt);
        assertThat(after.readEvidence).isEqualTo(before.readEvidence);
    }
    @Test void firstEnvironmentEditCanInitializeWithoutAdvancingLife() {
        assertThat(service.environment(10).manual()).isFalse();
        assertThat(repository.find(10,false)).isNull();
        var result=inTx(()->service.setEnvironment(10,"CLOUDY","DAY",false));
        assertThat(result.actor().state).isEqualTo("IDLE");
        assertThat(result.environment().weather()).isEqualTo("CLOUDY");
        assertThat(repository.find(10,false).weatherOverride).isEqualTo("CLOUDY");
    }

}


