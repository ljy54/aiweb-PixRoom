package com.pixroom.world;

import java.util.*;
import static com.pixroom.world.WorldState.*;

/** Outdoor terrain deliberately uses the full grid, independently of the indoor floor ratio. */
public final class WorldLayouts {
    /** M2 方向稿确认的户外网格：24 列 × 16 行（坐标 = 逻辑格左上）。 */
    public static final int OUTDOOR_WIDTH = 24, OUTDOOR_HEIGHT = 16;

    private WorldLayouts(){}
    public static Scene homeFallback(){
        // HOME 由 HomeLayoutProvider 提供；fallback 保留旧 20×14 仅供未迁移/测试路径使用。
        Scene s=base("HOME","我的小屋",20,14); s.entry=new Cell(18,11);
        for(int y=0;y<s.height;y++)for(int x=0;x<s.width;x++)s.walkable[y][x]=y>=8;
        s.portals.add(new Portal("GARDEN",19,11));
        s.hotspots.add(new Hotspot("READ","读书角",7,11));
        s.hotspots.add(new Hotspot("EXPLORE","房间漫步",3,10));
        s.hotspots.add(new Hotspot("REST","休息角",10,12)); return s;
    }
    public static Scene outdoor(String code,WorldState state){
        return "GARDEN".equals(code)?garden(state):beach(state);
    }
    /** GARDEN 24×16：池塘/花圃/大树/右下花畦 + 4 个活动点（M2 方向稿）。 */
    static Scene garden(WorldState state){
        Scene s=base("GARDEN","小花园"); s.entry=new Cell(1,10); s.version=state.gardenVersion;
        fill(s,true);
        block(s,3,8,8,10);      // 池塘
        block(s,18,8,20,9);     // 大树/秋千
        block(s,9,5,15,7);      // 花圃
        block(s,17,12,21,12);   // 右下花畦
        block(s,3,13,3,13); block(s,7,13,7,13); block(s,13,14,13,14); block(s,20,14,20,14); // 小树/灌木
        s.portals.add(new Portal("HOME",0,10)); s.portals.add(new Portal("BEACH",23,10));
        s.hotspots.add(new Hotspot("LOOK_PLANTS","花圃",12,8));
        s.hotspots.add(new Hotspot("READ","树荫下读书",17,9));
        s.hotspots.add(new Hotspot("STARGAZE","抬头看星星",15,12));
        s.hotspots.add(new Hotspot("REST","花园长椅",16,9));
        s.hotspots.add(new Hotspot("SIT_SWING","花园秋千",19,10));
        s.hotspots.add(new Hotspot("SEAT","花园长椅·坐下",15,8));
        s.hotspots.add(new Hotspot("WATCH","池边看风景",8,11));
        s.placements=state.placements;
        for(Placement p:state.placements)if(p.active && p.kind.equals("BUILDING")) {
            for(int y=p.y;y<p.y+p.height;y++)for(int x=p.x;x<p.x+p.width;x++)s.walkable[y][x]=false;
            // Interactions happen beside the facility, never inside its blocking footprint.
            String activity=p.template.equals("reading_pavilion")?"READ":"STARGAZE";
            s.hotspots.removeIf(h->h.type().equals(activity));
            s.hotspots.add(new Hotspot(activity,p.name,p.x, p.y+p.height));
        }
        return s;
    }
    /** BEACH 24×16：海面 rows 0..5 / 栈桥 / 左礁石 + 3 个活动点（M2 方向稿）。 */
    static Scene beach(WorldState state){
        Scene s=base("BEACH","海边"); s.entry=new Cell(1,10); s.version=state.beachVersion;
        fill(s,true);
        block(s,0,0,OUTDOOR_WIDTH-1,5); // 海面（rows 0..5）
        block(s,19,6,20,9);             // 栈桥
        block(s,0,12,2,14);             // 左礁石
        s.portals.add(new Portal("GARDEN",0,10));
        s.hotspots.add(new Hotspot("TOUCH_WATER","岸边摸海水",12,6));
        s.hotspots.add(new Hotspot("WATCH_WAVES","看浪处",10,6));
        s.hotspots.add(new Hotspot("COLLECT_SHELL","贝壳滩",15,10));
        s.hotspots.add(new Hotspot("REST","海边歇脚处",9,12));
        return s;
    }
    /** 户外场景基座：16 行 × 24 列；walkable 与 width/height 必须同步（快照按两者共同序列化）。 */
    static Scene base(String code,String name){return base(code,name,OUTDOOR_WIDTH,OUTDOOR_HEIGHT);}
    static Scene base(String code,String name,int width,int height){
        Scene s=new Scene();s.code=code;s.name=name;s.width=width;s.height=height;s.walkable=new boolean[height][width];return s;
    }
    private static void fill(Scene s,boolean value){for(boolean[] row:s.walkable)Arrays.fill(row,value);}
    /** 障碍矩形 [x1..x2] × [y1..y2]（闭区间）；坐标写错会直接越界失败，避免静默错位。 */
    private static void block(Scene s,int x1,int y1,int x2,int y2){
        for(int y=y1;y<=y2;y++)for(int x=x1;x<=x2;x++)s.walkable[y][x]=false;
    }
    public static boolean walkable(Scene s,Cell c){return c.x>=0&&c.y>=0&&c.x<s.width&&c.y<s.height&&s.walkable[c.y][c.x];}
    public static List<Cell> path(Scene s,Cell from,Cell to){
        if(!walkable(s,from)||!walkable(s,to))return null;
        Map<Cell,Cell> previous=new HashMap<>();ArrayDeque<Cell> queue=new ArrayDeque<>();
        queue.add(from);previous.put(from,null);
        while(!queue.isEmpty()){
            Cell c=queue.remove();if(c.equals(to)){
                List<Cell> result=new ArrayList<>();while(!c.equals(from)){result.add(c);c=previous.get(c);}Collections.reverse(result);return result;
            }
            for(int[] d:new int[][]{{0,-1},{1,0},{0,1},{-1,0}}){Cell n=new Cell(c.x+d[0],c.y+d[1]);if(walkable(s,n)&&!previous.containsKey(n)){previous.put(n,c);queue.add(n);}}
        }return null;
    }
    public static Cell nearest(Scene s,Cell desired){
        Cell best=null;int distance=Integer.MAX_VALUE;
        for(int y=0;y<s.height;y++)for(int x=0;x<s.width;x++)if(s.walkable[y][x]){
            int d=Math.abs(x-desired.x)+Math.abs(y-desired.y);if(d<distance){distance=d;best=new Cell(x,y);}
        } return best;
    }
}
