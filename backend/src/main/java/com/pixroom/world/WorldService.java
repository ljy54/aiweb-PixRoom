package com.pixroom.world;

import com.pixroom.common.exception.ApiException;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetStateCalculator;
import com.pixroom.pet.vo.PetLifeEventVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;
import static com.pixroom.world.WorldState.*;

/** All mutations hold one user's database row lock; no model calls occur here. */
@Service
public class WorldService {
    /** Caller holds a transaction; keep the same world -> runtime lock order as user world mutations. */
    public void lockForPlan(long userId) { repository.find(userId, true); }

    /** 未初始化世界的用户也可以暂停/取消：此时没有可停止的物理动作。 */
    public boolean initialized(long userId) { return repository.find(userId, false) != null; }
    /** Read owner overrides without advancing activities or invoking the planner. */
    @Transactional(readOnly=true)
    public WorldEnvironment environment(long userId) { return environment(userId,repository.find(userId,false),clock.millis()); }
    private WorldEnvironment environment(long userId,WorldState state,long now) {
        WorldEnvironment base=WeatherProvider.environment(userId,now);
        return state==null?base:base.withOverrides(state.weatherOverride,state.phaseOverride);
    }
    @Transactional
    public WorldSnapshot setEnvironment(long userId,String weather,String phase,boolean reset) {
        if(!reset&&weather==null&&phase==null)throw ApiException.badRequest("请选择天气或时段");
        if(!reset&&((weather!=null&&!WorldEnvironment.WEATHERS.contains(weather))||(phase!=null&&!WorldEnvironment.PHASES.contains(phase))))
            throw ApiException.badRequest("无效的天气或时段");
        long now=clock.millis();
        WorldState state=repository.find(userId,true);
        if(state==null){
            state=new WorldState();Cell start=WorldLayouts.nearest(home.load(userId),new Cell(10,11));
            if(start==null)throw ApiException.conflict("小屋没有可站立的位置");
            state.actor.x=start.x;state.actor.y=start.y;state.actor.startedAt=now;state.actor.nextDecisionAt=now+30000;state.lastReconciledAt=now;
            repository.initialize(userId,state);state=repository.find(userId,true);
        }
        String w=reset?"AUTO":weather==null?state.weatherOverride:weather;
        String p=reset?"AUTO":phase==null?state.phaseOverride:phase;
        WorldEnvironment resolved=WeatherProvider.environment(userId,now).withOverrides(w,p);
        if(!Objects.equals(state.weatherOverride,resolved.weatherOverride())||!Objects.equals(state.phaseOverride,resolved.phaseOverride())){
            state.weatherOverride=resolved.weatherOverride();state.phaseOverride=resolved.phaseOverride();save(userId,state);
        }
        return snapshot(userId,state,null);
    }
    public static List<String> creationOptions(WorldState s, long now) {
        if (s == null) return List.of();
        List<String> options = new ArrayList<>();
        if (s.decorationsEnabled && s.dailyDecorations.getOrDefault(day(now), 0) < 2
                && s.placements.stream().filter(p -> p.active && "PET".equals(p.source) && !p.takenOver).count() < 6) {
            if (s.collection.contains("shell") && !s.decoratedEvidence.contains("COLLECTION:shell")) options.add("shell");
            if (s.readEvidence.stream().anyMatch(e -> !s.decoratedEvidence.contains(e))) options.add("pebbles");
        }
        if (s.dailyProposals.getOrDefault(day(now), 0) < 1 && s.proposals.stream().noneMatch(p -> Set.of("PENDING", "DEFERRED").contains(p.status))) {
            for (String template : List.of("reading_pavilion", "stargazing_deck")) {
                boolean evidence = template.equals("reading_pavilion") ? s.readEvidence.size() >= 3 : s.starNights.size() >= 3;
                if (evidence && s.cooldowns.getOrDefault(template, 0L) <= now
                        && s.placements.stream().noneMatch(p -> p.active && template.equals(p.template))) options.add(template);
            }
        }
        return options;
    }

    @Transactional
    public Long planCreation(long userId, String type, String template, String reason, long stepId) {
        final Long[] result = {null};
        changeQuiet(userId, s -> {
            requireAvailable(s);
            if (!"GARDEN".equals(s.actor.scene)) throw ApiException.conflict("需要先来到花园");
            long now = clock.millis();
            String key = "PLAN_STEP:" + stepId;
            if (s.decoratedEvidence.contains(key)) return;
            if (!creationOptions(s, now).contains(template)) throw ApiException.conflict("装饰或建筑的真实条件已变化");
            if ("PROPOSE_BUILDING".equals(type) && Set.of("reading_pavilion", "stargazing_deck").contains(template)) {
                createProposal(s, template, now, false);
                s.proposals.get(s.proposals.size() - 1).reason = reason;
                PetLifeEventVO e = event(userId, "GARDEN", "BUILD_PROPOSED", "小鲸有个建造想法", reason, key);
                result[0] = e == null ? null : e.id();
            } else if ("DECORATE".equals(type) && Set.of("shell", "pebbles").contains(template)) {
                Cell site = null;
                for (int y = 3; y <= 7 && site == null; y++) for (int x = 2; x <= 17; x++) {
                    try { validatePlacement(s, x, y, 1, 1, null, false); site = new Cell(x, y); break; }
                    catch (ApiException occupied) { /* try next free cell */ }
                }
                if (site == null) throw ApiException.conflict("花园没有合适的空地");
                Placement p = placement(template, site.x, site.y, 1, 1, "DECORATION", "PET", now);
                if (template.equals("shell")) { s.decoratedEvidence.add("COLLECTION:shell"); p.sourceEventId = s.collectionEventIds.get("shell"); }
                else s.readEvidence.stream().sorted().filter(e -> !s.decoratedEvidence.contains(e)).findFirst().ifPresent(s.decoratedEvidence::add);
                s.placements.add(p); s.gardenVersion++; increment(s.dailyDecorations, day(now));
                PetLifeEventVO e = event(userId, "GARDEN", "AUTO_DECORATE", "小鲸摆好了" + p.name, "小鲸在花园的空地摆好了" + p.name + "。", key);
                result[0] = e == null ? null : e.id();
            } else throw ApiException.badRequest("未知创作能力");
            s.decoratedEvidence.add(key);
        });
        return result[0];
    }
    private static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
    /** 单格步行耗时与跨场景穿越时长：更短的移动反馈，避免点一下就走几秒。 */
    private static final long DAY=86_400_000L,STEP=100L,CROSS_SCENE_MS=1_500L;
    private static final Map<String,String> DECOR=Map.of("shell","小贝壳","flowers","小花束","pebbles","鹅卵石","flag","小旗");
    private static final Map<String,String> LABELS=ActivityType.labels();
    private final WorldRepository repository; private final HomeLayoutProvider home; private final PetLifeService life;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private com.pixroom.pet.mapper.PetMapper pets;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private InteractionService interactions;
    private final Clock clock; private final LifeBridge lifeBridge;
    public WorldService(WorldRepository repository,HomeLayoutProvider home,PetLifeService life,Clock clock,
                        LifeBridge lifeBridge){this.repository=repository;this.home=home;this.life=life;this.clock=clock;this.lifeBridge=lifeBridge;}

    @Transactional(readOnly=true)
    public WorldSnapshot get(long userId){WorldState s=repository.find(userId,false);if(s==null)throw ApiException.notFound("世界尚未初始化，请先协调世界");return snapshot(userId,s,null);}

    @Transactional
    public WorldSnapshot reconcile(long userId){return tick(userId).snapshot();}

    /**
     * 真实世界推进：只结算已经发生的时间和动作，并返回完成/受阻结果供生活引擎回写步骤。
     * AI 接管的宠物由服务端规划器决定下一刻，旧规则选择器不得同时调度。
     */
    @Transactional
    public WorldTick tick(long userId){
        long now=clock.millis(); WorldState s=repository.find(userId,false);
        if(s==null){
            Scene room=home.load(userId);s=new WorldState();Cell start=WorldLayouts.nearest(room,new Cell(10,11));
            if(start==null)throw ApiException.conflict("小屋没有可站立的位置，请先调整家具");
            s.actor.x=start.x;s.actor.y=start.y;s.actor.startedAt=now;s.actor.nextDecisionAt=now+30_000;s.lastReconciledAt=now;
            repository.initialize(userId,s);
        }
        s=repository.find(userId,true);
        if(lifeBridge.sharedActivityRunning(userId)){
            // 活动期间暂停规则世界推进，但仍推进 reconciliation 时间：
            // 否则共同活动超过 5 分钟后会被误判为离线，并写入「离线小记」。
            s.lastReconciledAt=now;repository.save(userId,s);
            return new WorldTick(snapshot(userId,s,null),List.of());
        }
        long gap=now-s.lastReconciledAt;boolean offline=gap>300_000;
        String note=null;List<WorldOutcome> outcomes=new ArrayList<>();
        boolean finished=advance(userId,s,now,offline,outcomes);
        if(offline&&finished&&gap<=DAY&&s.dailyOffline.getOrDefault(day(now),0)<3){
            note="离线小记：小鲸完成了先前开始的活动，正在自己的世界里等你。";
            increment(s.dailyOffline,day(now));
            event(userId,s.actor.scene,"OFFLINE_NOTE","离线小记",note,"OFFLINE:"+s.lastReconciledAt);
        }
        settleSleep(s,now);
        if("IDLE".equals(s.actor.state)&&s.actor.nextDecisionAt<=now){
            if(lifeBridge.aiManaged(userId)){
                // 规划器接管：空闲不等于必须立刻行动，避免规则随机活动冒充自主生活。
                s.actor.nextDecisionAt=now+60_000;
            }else{
                chooseAutonomous(userId,s,now);
            }
        }
        s.lastReconciledAt=now;save(userId,s);return new WorldTick(snapshot(userId,s,note),outcomes);
    }

    /** 计划专用旅行：不触发用户操作 revision，由生活引擎的租约与步骤状态负责一致性。 */
    @Transactional
    public WorldSnapshot planTravel(long userId,String scene){return changeQuiet(userId,s->{
        validateScene(scene);requireAvailable(s);if(s.actor.scene.equals(scene))return;
        List<String> route=new ArrayList<>();String current=s.actor.scene;
        if((current.equals("HOME")&&scene.equals("BEACH"))||(current.equals("BEACH")&&scene.equals("HOME")))route.add("GARDEN");
        route.add(scene);startTravel(userId,s,route,clock.millis());
    });}

    /** 计划专用活动：可指定 HOME 的真实家具或其他场景的真实建筑；房间版本变化时拒绝盲用旧 ID。 */
    @Transactional
    public WorldSnapshot planActivity(long userId,String type,String targetRef,String expectedScene,int expectedRoomVersion){
        return changeQuiet(userId,s->{
            requireAvailable(s);
            if(type==null||!LABELS.containsKey(type)||type.equals("MOVE"))throw ApiException.badRequest("未知活动");
            if(expectedScene!=null&&!expectedScene.equals(s.actor.scene))
                throw ApiException.conflict("当前场景与计划不一致，需要重新规划");
            if(type.equals("STARGAZE")&&!night(clock.millis()))throw ApiException.conflict("现在不是真实夜晚，不能看星星");
            long now=clock.millis();
            if(targetRef!=null&&targetRef.startsWith("room:")){
                Scene scene=home.load(userId);
                if(expectedRoomVersion>0&&scene.version!=expectedRoomVersion)
                    throw new ApiException(40911,409,"房间布局已更新，需要重新规划");
                long placementId;
                try{placementId=Long.parseLong(targetRef.substring("room:".length()));}
                catch(NumberFormatException e){throw ApiException.badRequest("目标家具编号无效");}
                HomeLayoutProvider.ExploreTarget target=home.activityTarget(userId,placementId,type);
                if(target==null)throw ApiException.conflict("目标家具已被收起、调整或不支持该活动，需要重新规划");
                Cell from=position(s);
                if(!WorldLayouts.walkable(scene,from)){Cell safe=WorldLayouts.nearest(scene,from);if(safe==null)throw ApiException.conflict("当前没有可站立的位置");s.actor.x=safe.x;s.actor.y=safe.y;from=safe;}
                List<Cell> path=WorldLayouts.path(scene,from,target.cell());
                if(path==null)throw ApiException.conflict("目标家具现在不可达");
                Hotspot configured=scene.hotspots.stream().filter(h->h.type().equals(type)&&Objects.equals(h.componentId(),target.componentId())).findFirst().orElseThrow(()->ApiException.badRequest("交互点不存在"));
                InteractionService.validate(configured.interaction(),scene.code);
                beginActivity(s,type,path,now,configured.interaction().durationMs()+path.size()*STEP);
                s.actor.interaction=configured.interaction();
                s.actor.targetComponentId=target.componentId();s.actor.targetName=target.name();s.actor.targetTagsJson=target.tagsJson();
                return;
            }
            if(targetRef!=null&&targetRef.startsWith("world:")){
                String placementId=targetRef.substring("world:".length());
                Placement placement=s.placements.stream().filter(p->p.active&&p.id.equals(placementId)).findFirst()
                        .orElseThrow(()->ApiException.conflict("目标建筑已被收起，需要重新规划"));
                Scene scene=scene(userId,s,s.actor.scene);
                Hotspot target=scene.hotspots.stream().filter(h->h.type().equals(type)&&h.name().equals(placement.name)).findFirst().orElse(null);
                if(target==null)throw ApiException.conflict("目标建筑暂时不能互动，需要重新规划");
                Cell from=position(s);
                if(!WorldLayouts.walkable(scene,from)){Cell safe=WorldLayouts.nearest(scene,from);if(safe==null)throw ApiException.conflict("当前没有可站立的位置");s.actor.x=safe.x;s.actor.y=safe.y;from=safe;}
                List<Cell> path=WorldLayouts.path(scene,from,new Cell(target.x(),target.y()));
                if(path==null)throw ApiException.conflict("目标建筑现在不可达");
                InteractionService.validate(target.interaction(),scene.code);
                beginActivity(s,type,path,now,target.interaction().durationMs()+path.size()*STEP);
                s.actor.interaction=target.interaction();
                s.actor.targetComponentId=target.componentId();s.actor.targetName=target.name();s.actor.targetTagsJson=target.tagsJson();
                return;
            }
            startActivity(userId,s,type,now);
        });
    }

    /** 用户要求停下：在安全点停止当前物理动作，不伪造完成事件。 */
    @Transactional
    public WorldSnapshot stop(long userId){return changeQuiet(userId,s->{
        Actor a=s.actor;
        if(!a.state.equals("TRAVELING")&&!a.state.equals("ACTING"))return;
        Scene scene=scene(userId,s,a.scene);
        if(!WorldLayouts.walkable(scene,position(s))){Cell safe=WorldLayouts.nearest(scene,position(s));if(safe!=null){a.x=safe.x;a.y=safe.y;}}
        idle(s,clock.millis());a.bubble="好，我停在这里。";
    });}
    @Transactional public WorldSnapshot travel(long userId,String scene){return change(userId,s->{
        validateScene(scene);requireAvailable(s);if(s.actor.scene.equals(scene))return;
        List<String> route=new ArrayList<>();String current=s.actor.scene;
        if((current.equals("HOME")&&scene.equals("BEACH"))||(current.equals("BEACH")&&scene.equals("HOME")))route.add("GARDEN");
        route.add(scene);startTravel(userId,s,route,clock.millis());
    });}
    @Transactional public WorldSnapshot move(long userId,int x,int y){return change(userId,s->{
        requireAvailable(s);Scene scene=scene(userId,s,s.actor.scene);List<Cell> path=WorldLayouts.path(scene,position(s),new Cell(x,y));
        if(path==null)throw ApiException.badRequest("那里无法到达，请选一块连通的地面");
        beginActivity(s,"MOVE",path,clock.millis(),Math.max(STEP,path.size()*STEP));
    });}
    @Transactional public WorldSnapshot poke(long userId){return change(userId,s->{
        if(s.actor.state.equals("TRAVELING"))throw ApiException.conflict("小鲸正在路上，等她到达再逗她吧");
        idle(s,clock.millis());s.awakeUntil=clock.millis()+120_000;s.actor.bubble="嗯？我在这里呀。";
    });}
    @Transactional public WorldSnapshot activity(long userId,String type){return change(userId,s->{requireAvailable(s);startActivity(userId,s,type,clock.millis());});}
    @Transactional public WorldSnapshot activity(long userId,String type,Long targetComponentId){return change(userId,s->{requireAvailable(s);startActivity(userId,s,type,clock.millis(),targetComponentId);});}
    @Transactional public WorldSnapshot settings(long userId,boolean enabled){return change(userId,s->s.decorationsEnabled=enabled);}

    @Transactional public WorldSnapshot addPlacement(long userId,String template,int x,int y,long version){return change(userId,s->{
        layoutVersion(s,version);if(!DECOR.containsKey(template))throw ApiException.badRequest("只能摆放允许的小装饰模板");
        if(s.placements.stream().filter(p->p.active&&p.kind.equals("DECORATION")&&(p.source.equals("USER")||p.takenOver)).count()>=60)throw ApiException.conflict("用户装饰最多60件");
        validatePlacement(s,x,y,1,1,null,false);
        Placement p=placement(template,x,y,1,1,"DECORATION","USER",clock.millis());s.placements.add(p);s.gardenVersion++;
        event(userId,"GARDEN","DECORATE","花园添了小装饰","你在花园摆放了"+p.name,"PLACE:"+p.id);
    });}
    @Transactional public WorldSnapshot movePlacement(long userId,String id,int x,int y,long version){return change(userId,s->{
        layoutVersion(s,version);Placement p=requirePlacement(s,id);if(!p.active)throw ApiException.conflict("这个摆设已被移除");
        validatePlacement(s,x,y,p.width,p.height,id,p.kind.equals("BUILDING"));
        p.x=x;p.y=y;p.takenOver=true;s.gardenVersion++;life.invalidateWorldObjectMemory(userId,p.id);
        event(userId,"GARDEN","OBJECT_MOVE","调整了花园摆设",p.name+"换了一个位置","MOVE:"+p.id+":"+s.gardenVersion);
    });}
    @Transactional public WorldSnapshot removePlacement(long userId,String id,long version){return change(userId,s->{
        layoutVersion(s,version);Placement p=requirePlacement(s,id);if(!p.active)return;
        p.active=false;p.takenOver=true;s.gardenVersion++;
        if(p.kind.equals("BUILDING"))s.cooldowns.put(p.template,clock.millis()+7*DAY);
        life.invalidateWorldObjectMemory(userId,p.id);
        event(userId,"GARDEN","OBJECT_REMOVE","收起了花园摆设","你收起了"+p.name,"REMOVE:"+p.id);
    });}
    @Transactional public WorldSnapshot decoration(long userId,String id,boolean restore){return change(userId,s->{
        Placement p=requirePlacement(s,id);if(!p.source.equals("PET")||!p.kind.equals("DECORATION"))throw ApiException.badRequest("只可撤销或恢复小鲸的自主装饰");
        if(p.takenOver)throw ApiException.conflict("你已接管这个摆设，请使用布置操作");
        if(p.active==restore)return;
        if(restore){
            if(s.placements.stream().filter(a->a.active&&a.source.equals("PET")&&!a.takenOver).count()>=6)throw ApiException.conflict("花园自主装饰已达6件");
            validatePlacement(s,p.x,p.y,p.width,p.height,p.id,false);
        }
        p.active=restore;s.gardenVersion++;life.invalidateWorldObjectMemory(userId,p.id);
        event(userId,"GARDEN",restore?"DECOR_RESTORE":"DECOR_UNDO",restore?"恢复了小装饰":"撤销了小装饰",p.name+(restore?"重新摆回花园。":"已收起，其余摆设保持原样。"),
                (restore?"RESTORE:":"UNDO:")+p.id+":"+s.gardenVersion);
    });}
    @Transactional public WorldSnapshot propose(long userId,String template){return change(userId,s->{createProposal(s,template,clock.millis(),true);});}
    @Transactional public WorldSnapshot relocate(long userId,String id,int x,int y,int revision){return change(userId,s->{
        Proposal p=requireProposal(s,id);checkRevision(p,revision);requirePending(p);validatePlacement(s,x,y,p.width,p.height,null,true);
        p.x=x;p.y=y;p.revision++;p.status="PENDING";p.availableAt=clock.millis();
    });}
    @Transactional public WorldSnapshot respond(long userId,String id,String decision,int revision){return change(userId,s->{
        if(!Set.of("ACCEPT","DEFER","REJECT","CANCEL").contains(decision))throw ApiException.badRequest("不支持的提案回应");
        Proposal p=requireProposal(s,id);checkRevision(p,revision);
        if(p.status.equals("COMPLETED")&&decision.equals("ACCEPT"))return;
        if(p.status.equals("REJECTED")&&decision.equals("REJECT")||p.status.equals("CANCELLED")&&decision.equals("CANCEL"))return;
        requirePending(p);long now=clock.millis();
        if(p.status.equals("DEFERRED")&&p.availableAt>now&&!decision.equals("CANCEL"))throw ApiException.conflict("已暂缓一天，请到时候再商量");
        switch(decision){
            case "ACCEPT" -> {
                validatePlacement(s,p.x,p.y,p.width,p.height,null,true);
                if(s.placements.stream().anyMatch(a->a.active&&a.template.equals(p.template)))throw ApiException.conflict("这座建筑已经存在");
                Placement building=placement(p.template,p.x,p.y,p.width,p.height,"BUILDING","USER",now);
                s.placements.add(building);s.gardenVersion++;p.status="COMPLETED";p.completedPlacementId=building.id;
                PetLifeEventVO e=event(userId,"GARDEN","BUILD_COMPLETE","一起建好了"+p.name,"你同意了第"+p.revision+"版方案，"+p.name+"已经建在花园。","BUILD:"+building.id);
                building.sourceEventId=e==null?null:e.id();
            }
            case "DEFER" -> {p.status="DEFERRED";p.availableAt=now+DAY;}
            case "REJECT" -> {p.status="REJECTED";s.cooldowns.put(p.template,now+7*DAY);}
            case "CANCEL" -> p.status="CANCELLED";
        }
    });}

    private WorldSnapshot change(long userId,Consumer<WorldState> operation){
        return change(userId,operation,true);
    }
    private WorldSnapshot changeQuiet(long userId,Consumer<WorldState> operation){
        return change(userId,operation,false);
    }
    private WorldSnapshot change(long userId,Consumer<WorldState> operation,boolean notify){
        WorldState s=repository.find(userId,true);if(s==null)throw ApiException.notFound("世界尚未初始化，请先协调世界");
        long now=clock.millis();advance(userId,s,now,now-s.lastReconciledAt>300_000,new ArrayList<>());settleSleep(s,now);
        operation.accept(s);s.lastReconciledAt=now;save(userId,s);
        if(notify)lifeBridge.userChanged(userId,"world");
        return snapshot(userId,s,null);
    }
    private void save(long userId,WorldState s){s.version++;repository.save(userId,s);}
    private WorldSnapshot snapshot(long userId,WorldState s,String note){
        List<PetLifeEventVO> events=life.recent(userId,30);if(events==null)events=List.of();
        long now=clock.millis();
        WorldActor actor = WorldActor.from(s.actor);
        if (pets != null) {
            var pet = pets.selectOne(com.baomidou.mybatisplus.core.toolkit.Wrappers.<com.pixroom.pet.entity.Pet>lambdaQuery().eq(com.pixroom.pet.entity.Pet::getUserId,userId));
            if (pet != null && "HUMANOID".equals(pet.getForm())) actor.form = "HUMANOID";
        }
        return new WorldSnapshot(now,s.version,actor,List.of(scene(userId,s,"HOME"),scene(userId,s,"GARDEN"),scene(userId,s,"BEACH")),s.proposals,s.decorationsEnabled,events,note,s.collection.stream().sorted().toList(),environment(userId,s,now));
    }
    private Scene scene(long userId,WorldState s,String code){
        Scene result=code.equals("HOME")?home.load(userId):WorldLayouts.outdoor(code,s);
        if(interactions!=null&&!code.equals("HOME"))result.hotspots=result.hotspots.stream().map(h->new Hotspot(h.type(),h.name(),h.x(),h.y(),h.componentId(),h.tagsJson(),interactions.resolve(h.componentId(),null,code,h.type()))).toList();
        return result;
    }
    private static Cell position(WorldState s){return new Cell(s.actor.x,s.actor.y);}
    /** 网格迁移或布局调整后，actor 可能停在不可走格；落到最近可走格（无解时保持原状）。 */
    private void ensureActorOnWalkableCell(long userId,WorldState s){
        Cell current=position(s);Scene scene=scene(userId,s,s.actor.scene);
        if(WorldLayouts.walkable(scene,current))return;
        Cell safe=WorldLayouts.nearest(scene,current);
        if(safe==null)return;
        s.actor.x=safe.x;s.actor.y=safe.y;
    }
    private static String day(long time){return Instant.ofEpochMilli(time).atZone(ZONE).toLocalDate().toString();}
    private static boolean night(long time){int h=Instant.ofEpochMilli(time).atZone(ZONE).getHour();return h>=18||h<6;}
    private static boolean sleeping(long time){return PetStateCalculator.isSleepHour(Instant.ofEpochMilli(time).atZone(ZONE).getHour());}
    private static String nightDate(long time){ZonedDateTime t=Instant.ofEpochMilli(time).atZone(ZONE);return (t.getHour()<6?t.toLocalDate().minusDays(1):t.toLocalDate()).toString();}

    @Transactional
    public void recordSharedStargazingNight(long userId, long startedAt) {
        long now = clock.millis();
        if (!night(startedAt) || !night(now) || !nightDate(startedAt).equals(nightDate(now))) return;
        var state = repository.find(userId, true);
        if (state != null && state.starNights.add(nightDate(now))) save(userId, state);
    }
    private static void increment(Map<String,Integer> counts,String key){counts.put(key,counts.getOrDefault(key,0)+1);}
    private static void validateScene(String code){if(code==null||!Set.of("HOME","GARDEN","BEACH").contains(code))throw ApiException.badRequest("未知的私人场景");}
    private static void requireAvailable(WorldState s){
        if(s.actor.state.equals("SLEEPING"))throw ApiException.conflict("小鲸正在睡觉，可以明确逗她一下再邀请");
        if(!s.actor.state.equals("IDLE"))throw ApiException.conflict("小鲸正在"+s.actor.activityLabel+"，请等她完成");
    }
    private static void idle(WorldState s,long now){Actor a=s.actor;a.interaction=null;a.state="IDLE";a.activity="REST";a.activityLabel=LABELS.get("REST");a.startedAt=now;a.endsAt=null;a.pathEndsAt=null;a.path=new ArrayList<>();a.travelPhase=null;a.targetScene=null;a.travelRoute.clear();a.nextDecisionAt=now+30_000;}
    private static void settleSleep(WorldState s,long now){
        if(sleeping(now)&&s.awakeUntil<=now&&!s.actor.state.equals("TRAVELING")){
            if(s.actor.state.equals("IDLE")){s.actor.state="SLEEPING";s.actor.activity="SLEEP";s.actor.activityLabel="安静睡觉";s.actor.startedAt=now;s.actor.endsAt=null;}
        }else if(s.actor.state.equals("SLEEPING"))idle(s,now);
    }
    private void startActivity(long userId,WorldState s,String type,long now){
        startActivity(userId,s,type,now,null);
    }

    /** targetComponentId 非空时用于“点墙上物品抬头看”这类精确互动；只接受真实存在的互动点。 */
    private void startActivity(long userId,WorldState s,String type,long now,Long targetComponentId){
        if(type==null||!LABELS.containsKey(type)||type.equals("MOVE"))throw ApiException.badRequest("未知活动");
        if(type.equals("STARGAZE")&&!night(now))throw ApiException.badRequest("真实夜晚才能看星星，白天先做点别的吧");
        Scene scene=scene(userId,s,s.actor.scene);
        List<Hotspot> targets=scene.hotspots.stream()
                .filter(h->h.type().equals(type))
                .filter(h->targetComponentId==null||targetComponentId.equals(h.componentId()))
                .toList();
        if(targets.isEmpty())throw ApiException.badRequest("这个场景没有可用的"+LABELS.get(type)+"活动点，请先放置对应家具或去花园看看");
        Cell from=position(s);if(!WorldLayouts.walkable(scene,from)){Cell safe=WorldLayouts.nearest(scene,from);if(safe==null)throw ApiException.conflict("当前场景没有可站立的位置");s.actor.x=safe.x;s.actor.y=safe.y;from=safe;}
        List<Cell> path=null;Hotspot selected=null;
        for(int i=0;i<targets.size();i++){Hotspot candidate=targets.get((int)((s.sequence+i)%targets.size()));path=WorldLayouts.path(scene,from,new Cell(candidate.x(),candidate.y()));if(path!=null){selected=candidate;break;}}
        if(path==null||selected==null)throw ApiException.conflict("活动点不可达，请先调整挡路的摆设");
        InteractionService.validate(selected.interaction(),scene.code);
        String cooldownKey="INTERACTION:"+type+":"+selected.componentId();
        if(s.cooldowns.getOrDefault(cooldownKey,0L)>now)throw ApiException.conflict("交互还在冷却中");
        s.cooldowns.put(cooldownKey,now+1500);
        beginActivity(s,type,path,now,selected.interaction().durationMs()+path.size()*STEP);
        s.actor.interaction=selected.interaction();
        s.actor.targetComponentId=selected.componentId();s.actor.targetName=selected.name();s.actor.targetTagsJson=selected.tagsJson();
    }

    /** 抬头看墙上物品是短互动，不占用一个完整的 45 秒活动。 */
    private static long activityDuration(String type,int pathSize){
        long base=ActivityType.valueOf(type).durationMs;
        return base+pathSize*STEP;
    }
    private static void beginActivity(WorldState s,String type,List<Cell> path,long now,long duration){
        Actor a=s.actor;a.interaction=null;a.state="ACTING";a.activity=type;a.activityLabel=LABELS.get(type);a.bubble=type.equals("READ")?"再翻一页吧。":null;
        a.path=new ArrayList<>(path);a.path.add(0,position(s));a.pathEndsAt=now+path.size()*STEP;a.targetComponentId=null;a.targetName=null;a.targetTagsJson=null;
        a.startedAt=now;a.endsAt=now+duration;a.nextDecisionAt=a.endsAt+30_000;a.activitySequence=++s.sequence;
        a.nightQualified=type.equals("STARGAZE")&&night(now)&&night(a.endsAt)&&nightDate(now).equals(nightDate(a.endsAt));
    }
    private boolean advance(long userId,WorldState s,long now,boolean offline,List<WorldOutcome> outcomes){
        Actor a=s.actor;
        if(a.state.equals("TRAVELING")){return advanceTravel(userId,s,now,outcomes);}
        // 网格迁移/布局调整后旧坐标可能已不可走：先落到最近可走格，避免卡死与后续路径计算失败
        ensureActorOnWalkableCell(userId,s);
        if(!a.state.equals("ACTING")||a.endsAt==null||a.endsAt>now)return false;
        String type=a.activity;String sceneCode=a.scene;Long componentId=a.targetComponentId;
        long completedAt=a.endsAt;String evidence="ACTIVITY:"+a.activitySequence;
        Scene scene=scene(userId,s,a.scene);Cell goal=a.path.isEmpty()?position(s):a.path.get(a.path.size()-1);
        if(a.targetComponentId!=null&&scene.hotspots.stream().noneMatch(h->a.targetComponentId.equals(h.componentId())&&h.type().equals(type)&&h.x()==goal.x&&h.y()==goal.y)){
            outcomes.add(WorldOutcome.blocked("ACTIVITY",sceneCode,type,"目标家具已调整"));
            idle(s,now);a.bubble="刚才的家具已调整，我先看看新的布置。";return false;
        }
        List<Cell> actual=WorldLayouts.path(scene,position(s),goal);
        if(actual==null){
            Cell safe=WorldLayouts.nearest(scene,position(s));if(safe!=null){a.x=safe.x;a.y=safe.y;}
            outcomes.add(WorldOutcome.blocked("ACTIVITY",sceneCode,type,"路被挡住了"));
            idle(s,now);a.bubble="路被挡住了，我先在这里等你。";return false;
        }
        a.x=goal.x;a.y=goal.y;
        Long eventId=null;
        if(!type.equals("MOVE")){
            PetLifeEventVO source=event(userId,a.scene,type,"小鲸"+LABELS.get(type),"小鲸在"+scene.name+(a.targetName==null?"":"的「"+a.targetName+"」旁")+"完成了"+LABELS.get(type)+"。",evidence);
            eventId=source==null?null:source.id();
            if(type.equals("READ"))s.readEvidence.add(evidence);
            if(type.equals("STARGAZE")&&a.nightQualified)s.starNights.add(nightDate(completedAt));
            if(type.equals("COLLECT_SHELL")){s.collection.add("shell");if(eventId!=null)s.collectionEventIds.putIfAbsent("shell",eventId);}
            if(!lifeBridge.aiManaged(userId)){
                if(!offline&&Set.of("LOOK_PLANTS","READ","COLLECT_SHELL").contains(type))autoDecorate(userId,s,type,evidence,source,now);
                if(!offline)maybePropose(s,now);
            }
        }
        outcomes.add(WorldOutcome.ok(type.equals("MOVE")?"MOVE":"ACTIVITY",sceneCode,type,componentId,eventId,
                "小鲸在"+scene.name+(a.targetName==null?"":"的「"+a.targetName+"」旁")+"完成了"+LABELS.get(type)+"。"));
        idle(s,now);return true;
    }
    private void chooseAutonomous(long userId,WorldState s,long now){
        if(sleeping(now)&&s.awakeUntil<=now)return;
        // Occasionally visit the neighbouring scene, retaining exactly the same validated travel state.
        if(s.sequence>0 && s.sequence%7==0){
            String destination=s.actor.scene.equals("GARDEN")?"BEACH":"GARDEN";
            try{startTravel(userId,s,List.of(destination),now);s.sequence++;return;}catch(ApiException blocked){s.actor.travelRoute.clear();s.actor.targetScene=null;}
        }
        // Rule-only choices are deterministic and operate on actual reachable hotspots.
        String[] candidates=s.actor.scene.equals("HOME")?new String[]{"EXPLORE","READ","REST"}:
                s.actor.scene.equals("GARDEN")?(night(now)?new String[]{"STARGAZE","LOOK_PLANTS","READ","REST"}:new String[]{"LOOK_PLANTS","READ","REST"}):new String[]{"WATCH_WAVES","COLLECT_SHELL","REST"};
        for(int i=0;i<candidates.length;i++){
            String type=candidates[(int)((s.sequence+i)%candidates.length)];
            try{startActivity(userId,s,type,now);return;}catch(ApiException ignored){/* another reachable candidate may exist */}
        }
        s.actor.bubble="暂时没有可到达的活动点，我在这里等你。";s.actor.nextDecisionAt=now+60_000;
    }
    private void startTravel(long userId,WorldState s,List<String> route,long now){
        s.actor.travelRoute=new ArrayList<>(route);s.actor.targetScene=route.get(route.size()-1);beginTravelLeg(userId,s,now);
    }
    private void beginTravelLeg(long userId,WorldState s,long start){
        Actor a=s.actor;String next=a.travelRoute.get(0);Scene scene=scene(userId,s,a.scene);
        Portal exit=scene.portals.stream().filter(p->p.target().equals(next)).findFirst().orElseThrow(()->ApiException.badRequest("场景没有连通出口"));
        List<Cell> path=WorldLayouts.path(scene,position(s),new Cell(exit.x(),exit.y()));
        if(path==null)throw ApiException.conflict("出口被挡住了，请先调整布局");
        path=new ArrayList<>(path);path.add(0,position(s));a.savedTravelPath=new ArrayList<>(path);
        a.state="TRAVELING";a.activity="TRAVEL";a.activityLabel="前往"+scene(userId,s,a.targetScene).name;a.path=new ArrayList<>(path);
        a.startedAt=start;a.approachEndsAt=start+Math.max(STEP,(path.size()-1)*STEP);a.pathEndsAt=a.approachEndsAt;a.crossEndsAt=a.approachEndsAt+CROSS_SCENE_MS;
        a.endsAt=a.crossEndsAt;a.travelPhase="APPROACH_EXIT";a.nextDecisionAt=a.crossEndsAt+30_000;a.bubble="一起出发吧。";
    }
    private boolean advanceTravel(long userId,WorldState s,long now,List<WorldOutcome> outcomes){
        Actor a=s.actor;
        for(int guard=0;guard<3&&a.state.equals("TRAVELING");guard++){
            if(now<a.approachEndsAt)return false;
            Scene origin=scene(userId,s,a.scene);
            boolean clear=!a.travelPhase.equals("APPROACH_EXIT")||a.savedTravelPath.stream().allMatch(c->WorldLayouts.walkable(origin,c));
            if(!clear){outcomes.add(WorldOutcome.blocked("TRAVEL",a.scene,"TRAVEL","出口的路被挡住了"));travelFailed(s,origin,now,"出口的路被挡住了，我先留在这里。");return true;}
            if(a.travelPhase.equals("APPROACH_EXIT")){
                if(!a.path.isEmpty()){Cell exit=a.path.get(a.path.size()-1);a.x=exit.x;a.y=exit.y;}
                a.travelPhase="CROSS_SCENE";a.path=new ArrayList<>();a.pathEndsAt=null;a.startedAt=a.approachEndsAt;
            }
            if(now<a.crossEndsAt)return false;
            String next=a.travelRoute.get(0);Scene target=scene(userId,s,next);
            Cell arrival=WorldLayouts.nearest(target,target.entry);
            if(arrival==null){outcomes.add(WorldOutcome.blocked("TRAVEL",a.scene,"TRAVEL","目的地暂时没有落脚处"));travelFailed(s,origin,now,"目的地暂时没有落脚处，我回到出发地等你。");return true;}
            a.scene=next;a.x=arrival.x;a.y=arrival.y;a.travelRoute.remove(0);long arrivalTime=a.crossEndsAt;
            if(a.travelRoute.isEmpty()){
                PetLifeEventVO source=event(userId,next,"TRAVEL","小鲸来到了"+target.name,"小鲸沿着小路到达了"+target.name+"。","TRAVEL:"+(++s.sequence));
                outcomes.add(WorldOutcome.ok("TRAVEL",next,"TRAVEL",null,source==null?null:source.id(),
                        "小鲸沿着小路到达了"+target.name+"。"));
                idle(s,now);return true;
            }
            try{beginTravelLeg(userId,s,arrivalTime);}catch(ApiException blocked){outcomes.add(WorldOutcome.blocked("TRAVEL",next,"TRAVEL","下一段路被挡住了"));travelFailed(s,target,now,"下一段路被挡住了，我先在这里等你。");return true;}
        }return false;
    }
    private static void travelFailed(WorldState s,Scene scene,long now,String message){Cell safe=WorldLayouts.nearest(scene,position(s));if(safe!=null){s.actor.x=safe.x;s.actor.y=safe.y;}idle(s,now);s.actor.bubble=message;}

    private void autoDecorate(long userId,WorldState s,String type,String evidence,PetLifeEventVO source,long now){
        if(!s.decorationsEnabled||s.decoratedEvidence.contains(evidence)||s.dailyDecorations.getOrDefault(day(now),0)>=2||
                s.placements.stream().filter(p->p.active&&p.source.equals("PET")&&!p.takenOver).count()>=6)return;
        // Only actual outdoor discoveries/plant care and garden reading may decorate the reserved garden cells.
        if(!s.actor.scene.equals("GARDEN"))return;
        boolean collectedShell=s.collection.contains("shell")&&!s.decoratedEvidence.contains("COLLECTION:shell");
        String template=collectedShell?"shell":type.equals("READ")?"pebbles":"flowers";
        for(int y=3;y<=7;y++)for(int x=2;x<=17;x++){
            try{validatePlacement(s,x,y,1,1,null,false);}catch(ApiException occupied){continue;}
            Placement p=placement(template,x,y,1,1,"DECORATION","PET",now);p.sourceEventId=collectedShell?s.collectionEventIds.get("shell"):(source==null?null:source.id());
            s.placements.add(p);s.decoratedEvidence.add(evidence);if(collectedShell)s.decoratedEvidence.add("COLLECTION:shell");increment(s.dailyDecorations,day(now));s.gardenVersion++;
            event(userId,"GARDEN","AUTO_DECORATE","小鲸给花园添了"+p.name,"完成"+LABELS.get(type)+"后，小鲸把"+p.name+"摆在了花园。","AUTO:"+p.id);return;
        }
    }
    private void maybePropose(WorldState s,long now){
        for(String template:List.of("reading_pavilion","stargazing_deck")){
            try{createProposal(s,template,now,false);return;}catch(ApiException unavailable){/* not enough evidence or capacity */}
        }
    }
    private void createProposal(WorldState s,String template,long now,boolean explicit){
        boolean reading="reading_pavilion".equals(template);if(!reading&&!"stargazing_deck".equals(template))throw ApiException.badRequest("未知的建筑模板");
        if(reading&&s.readEvidence.size()<3)throw ApiException.badRequest("完成3次真实阅读后，小鲸才会提出阅读亭的想法");
        if(!reading&&s.starNights.size()<3)throw ApiException.badRequest("在3个不同的真实夜晚看过星星后，再商量观星平台吧");
        if(s.cooldowns.getOrDefault(template,0L)>now)throw ApiException.conflict("这个建筑还在7天冷却期内");
        if(s.placements.stream().anyMatch(p->p.active&&p.template.equals(template)))throw ApiException.conflict("花园里已经有这座建筑了");
        if(s.proposals.stream().anyMatch(p->p.status.equals("PENDING")||p.status.equals("DEFERRED")))throw ApiException.conflict("先处理花园里已有的建造想法吧");
        if(s.dailyProposals.getOrDefault(day(now),0)>=1)throw ApiException.conflict("今天已经提出过一个新想法了，明天再商量吧");
        int h=reading?3:2;Cell site=null;
        for(int y=2;y<=6&&site==null;y++)for(int x=2;x<=15;x++)try{validatePlacement(s,x,y,3,h,null,true);site=new Cell(x,y);break;}catch(ApiException occupied){/* next reserved plot */}
        if(site==null)throw ApiException.conflict("花园暂时没有合适空地，小鲸不会挪动你的作品");
        Proposal p=new Proposal();p.id=UUID.randomUUID().toString();p.template=template;p.name=reading?"阅读亭":"观星平台";p.x=site.x;p.y=site.y;p.width=3;p.height=h;p.createdAt=now;p.availableAt=now;
        p.reason=reading?"我们已经完成了三次阅读，我想在花园搭个安静的阅读亭。":"我们在三个不同的夜晚看过星星，我想有一个小小的观星平台。";
        p.benefit=reading?"可以在亭旁读书、休息和拍照；免费，不消耗物品。":"可以在平台旁看星星、休息和拍照；免费，不消耗物品。";
        s.proposals.add(p);increment(s.dailyProposals,day(now));
    }
    private static Placement placement(String template,int x,int y,int w,int h,String kind,String source,long now){Placement p=new Placement();p.id=UUID.randomUUID().toString();p.template=template;p.name=DECOR.getOrDefault(template,template.equals("reading_pavilion")?"阅读亭":"观星平台");p.x=x;p.y=y;p.width=w;p.height=h;p.kind=kind;p.source=source;p.createdAt=now;return p;}
    private void validatePlacement(WorldState s,int x,int y,int w,int h,String ignored,boolean building){
        if(x<1||y<1||x>18||y>9||x+w>19||y+h>10)throw ApiException.badRequest("请在花园预留区域内布置，并保留小径");
        Scene garden=WorldLayouts.outdoor("GARDEN",s);
        if(ignored!=null)for(Placement owned:s.placements)if(owned.id.equals(ignored))garden.hotspots.removeIf(hot->hot.name().equals(owned.name));
        for(int yy=y;yy<y+h;yy++)for(int xx=x;xx<x+w;xx++){
            final int cx=xx,cy=yy;
            if(!garden.walkable[yy][xx]&&!s.placements.stream().anyMatch(p->p.id.equals(ignored)&&p.active&&cx>=p.x&&cx<p.x+p.width&&cy>=p.y&&cy<p.y+p.height))throw ApiException.badRequest("这块地不是可布置的空地");
            for(Placement p:s.placements)if(p.active&&!p.id.equals(ignored)&&xx>=p.x&&xx<p.x+p.width&&yy>=p.y&&yy<p.y+p.height)throw ApiException.conflict("这个位置已有摆设");
            for(Hotspot hot:garden.hotspots)if(hot.x()==xx&&hot.y()==yy)throw ApiException.conflict("请保留活动点");
            if(s.actor.scene.equals("GARDEN")&&s.actor.x==xx&&s.actor.y==yy&&building)throw ApiException.conflict("小鲸正在这里，请换一个位置");
        }
        if(building){
            boolean[][] previous=garden.walkable;
            boolean[][] copy=Arrays.stream(previous).map(boolean[]::clone).toArray(boolean[][]::new);garden.walkable=copy;
            if(ignored!=null)for(Placement p:s.placements)if(p.id.equals(ignored)&&p.kind.equals("BUILDING"))for(int yy=p.y;yy<p.y+p.height;yy++)for(int xx=p.x;xx<p.x+p.width;xx++)copy[yy][xx]=true;
            for(int yy=y;yy<y+h;yy++)for(int xx=x;xx<x+w;xx++)copy[yy][xx]=false;
            Cell start=new Cell(0,10);
            for(Hotspot hot:garden.hotspots)if(WorldLayouts.path(garden,start,new Cell(hot.x(),hot.y()))==null)throw ApiException.conflict("建筑会阻断活动点的通路，请换位置");
            if(WorldLayouts.path(garden,start,new Cell(19,10))==null||WorldLayouts.path(garden,start,new Cell(x,y+h))==null)throw ApiException.conflict("建筑旁没有可到达的互动位置");
        }
    }
    private static void layoutVersion(WorldState s,long version){if(s.gardenVersion!=version)throw new ApiException(40901,409,"花园已更新，请刷新后再布置",Map.of("currentVersion",s.gardenVersion));}
    private static Placement requirePlacement(WorldState s,String id){return s.placements.stream().filter(p->p.id.equals(id)).findFirst().orElseThrow(()->ApiException.notFound("摆设不存在或不属于你"));}
    private static Proposal requireProposal(WorldState s,String id){return s.proposals.stream().filter(p->p.id.equals(id)).findFirst().orElseThrow(()->ApiException.notFound("提案不存在或不属于你"));}
    private static void checkRevision(Proposal p,int revision){if(p.revision!=revision)throw new ApiException(40901,409,"提案已修改，请重新查看预览并确认",Map.of("currentRevision",p.revision));}
    private static void requirePending(Proposal p){if(!p.status.equals("PENDING")&&!p.status.equals("DEFERRED"))throw ApiException.conflict("这个提案已经处理过了");}
    private PetLifeEventVO event(long userId,String scene,String type,String title,String detail,String key){return life.recordWorldEvent(userId,scene,type,title,detail,"WORLD:"+key);}
}









