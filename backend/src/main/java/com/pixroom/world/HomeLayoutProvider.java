package com.pixroom.world;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.common.exception.ApiException;
import com.pixroom.room.entity.*;
import com.pixroom.room.mapper.*;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import org.springframework.stereotype.Component;
import java.util.*;
import static com.pixroom.world.WorldState.*;

/** Reads only the persisted HOME layout; editor drafts never enter world decisions. */
@Component
public class HomeLayoutProvider {
    private final RoomMapper rooms; private final RoomPlacementMapper placements; private final PixelComponentMapper components;
    public HomeLayoutProvider(RoomMapper rooms,RoomPlacementMapper placements,PixelComponentMapper components){this.rooms=rooms;this.placements=placements;this.components=components;}
    @org.springframework.beans.factory.annotation.Autowired(required=false) private InteractionService interactions;
    private record Furniture(RoomPlacement placement,PixelComponent component,int width,int height){}
    /** 计划指定真实家具时解析出的可到达互动点；不属于该用户或物件已移除时返回 null。 */
    public record ExploreTarget(Cell cell, long componentId, String name, String tagsJson) {}

    public ExploreTarget exploreTarget(long userId, long placementId) {
        return activityTarget(userId, placementId, "EXPLORE");
    }

    /** 指定真实家具 + 指定活动类型解析互动点；家具已移除/不支持该活动时返回 null。 */
    public ExploreTarget activityTarget(long userId, long placementId, String activityType) {
        Room room = rooms.selectOne(Wrappers.<Room>lambdaQuery().eq(Room::getUserId, userId));
        if (room == null) return null;
        RoomPlacement placement = placements.selectById(placementId);
        if (placement == null || !placement.getRoomId().equals(room.getId())) return null;
        PixelComponent component = components.selectById(placement.getComponentId());
        if (component == null) return null;
        Scene scene = load(userId);
        Hotspot target = scene.hotspots.stream()
                .filter(h -> activityType.equals(h.type()) && component.getId().equals(h.componentId()))
                .findFirst().orElse(null);
        if (target == null) return null;
        return new ExploreTarget(new Cell(target.x(), target.y()), component.getId(),
                component.getName(), component.getTagsJson());
    }

    public Scene load(long userId){
        Room room=rooms.selectOne(Wrappers.<Room>lambdaQuery().eq(Room::getUserId,userId));
        if(room==null)throw ApiException.notFound("房间不存在");
        Scene s=WorldLayouts.homeFallback();s.width=room.getWidth();s.height=room.getHeight();s.version=room.getVersion();
        s.hotspots.clear();s.walkable=new boolean[s.height][s.width];
        int floor=(int)Math.ceil(s.height*.57);
        // 入口/出口跟随房间尺寸（HOME fallback 的固定坐标只适用于 20×14）：
        // 地板右侧、floor+1 行保证可走，GARDEN 出口贴右边缘。
        int exitY=Math.min(Math.max(0,s.height-1),floor+1);
        s.entry=new Cell(Math.max(0,s.width-2),exitY);
        s.portals.clear();
        s.portals.add(new Portal("GARDEN",Math.max(0,s.width-1),exitY));
        for(int y=floor;y<s.height;y++)for(int x=0;x<s.width;x++)s.walkable[y][x]=true;
        List<Furniture> furniture=new ArrayList<>();
        for(RoomPlacement p:placements.selectList(Wrappers.<RoomPlacement>lambdaQuery().eq(RoomPlacement::getRoomId,room.getId()))){
            PixelComponent c=components.selectById(p.getComponentId());if(c==null)continue;
            boolean rotated=p.getRotation()!=null&&(p.getRotation()==90||p.getRotation()==270);
            int w=Math.max(1,rotated?c.getFootprintH():c.getFootprintW()),h=Math.max(1,rotated?c.getFootprintW():c.getFootprintH());
            furniture.add(new Furniture(p,c,w,h));
            if(c.getLayer()<2)continue;
            for(int y=p.getY();y<p.getY()+h;y++)for(int x=p.getX();x<p.getX()+w;x++)if(x>=0&&y>=0&&x<s.width&&y<s.height)s.walkable[y][x]=false;
        }
        Cell anchor=WorldLayouts.nearest(s,new Cell(10,11));
        for(Furniture f:furniture){
            PixelComponent c=f.component();
            // 墙上物品没有“旁边”可站，改为站到它正下方最近的可走地面，然后抬头看。
            if("WALL".equalsIgnoreCase(c.getCategory())){
                Cell stand=standPoint(s,f);
                if(stand!=null&&WorldLayouts.path(s,anchor,stand)!=null) s.hotspots.add(hotspot("LOOK_UP",c,stand));
                continue;
            }
            Cell adjacent=adjacent(s,f,anchor);if(adjacent==null)continue;
            String text=(c.getName()+" "+c.getTagsJson()).toLowerCase(Locale.ROOT);
            s.hotspots.add(hotspot("EXPLORE",c,adjacent));
            if(contains(text,"书","阅读","book","read"))s.hotspots.add(hotspot("READ",c,adjacent));
            if(contains(text,"床","沙发","椅","bed","sofa","chair"))s.hotspots.add(hotspot("SEAT",c,adjacent));
            if(contains(text,"床","bed"))s.hotspots.add(hotspot("SLEEP",c,adjacent));
            if(contains(text,"台灯","落地灯","lamp"))s.hotspots.add(hotspot("TOGGLE_LAMP",c,adjacent));
            if(interactions!=null)for(var point:interactions.points(c.getId())){
                if(s.hotspots.stream().noneMatch(h->c.getId().equals(h.componentId())&&point.getType().equals(h.type())))s.hotspots.add(hotspot(point.getType(),c,adjacent));
            }
            if(contains(text,"床","卧室","沙发","椅","bed","sofa","chair"))s.hotspots.add(hotspot("REST",c,adjacent));
        }
        // Resting on an actual empty floor is always honest; reading requires a real book-related object.
        if(anchor!=null){
            s.hotspots.add(new Hotspot("REST","小屋地板",anchor.x,anchor.y));
            if(s.hotspots.stream().noneMatch(h->h.type().equals("EXPLORE")))s.hotspots.add(new Hotspot("EXPLORE","小屋地板",anchor.x,anchor.y));
        }
        if(interactions!=null)s.hotspots=s.hotspots.stream().map(h->new Hotspot(h.type(),h.name(),h.x(),h.y(),h.componentId(),h.tagsJson(),interactions.resolve(h.componentId(),null,"HOME",h.type()))).toList();
        return s;
    }
    private static boolean contains(String text,String... words){return Arrays.stream(words).anyMatch(text::contains);}
    private static Hotspot hotspot(String type,PixelComponent c,Cell adjacent){return new Hotspot(type,c.getName(),adjacent.x,adjacent.y,c.getId(),c.getTagsJson());}
    private static Cell adjacent(Scene s,Furniture f,Cell anchor){
        if(anchor==null)return null;RoomPlacement p=f.placement();
        List<Cell> candidates=new ArrayList<>();
        for(int x=p.getX();x<p.getX()+f.width();x++){candidates.add(new Cell(x,p.getY()+f.height()));candidates.add(new Cell(x,p.getY()-1));}
        for(int y=p.getY();y<p.getY()+f.height();y++){candidates.add(new Cell(p.getX()-1,y));candidates.add(new Cell(p.getX()+f.width(),y));}
        return candidates.stream().filter(c->WorldLayouts.path(s,anchor,c)!=null)
                .min(Comparator.comparingInt(c->Math.abs(c.x-anchor.x)+Math.abs(c.y-anchor.y))).orElse(null);
    }

    /** 墙上物品的观察点：优先它正下方的可走地板，否则退到最近的可走格。 */
    private static Cell standPoint(Scene s,Furniture f){
        RoomPlacement p=f.placement();
        int column=Math.min(s.width-1,Math.max(0,p.getX()+f.width()/2));
        int fromY=Math.min(s.height-1,p.getY()+f.height());
        for(int y=fromY;y<s.height;y++)if(s.walkable[y][column])return new Cell(column,y);
        return WorldLayouts.nearest(s,new Cell(column,fromY));
    }
}
