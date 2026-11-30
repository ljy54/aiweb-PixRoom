package com.pixroom.world;
import com.pixroom.room.entity.*;
import com.pixroom.room.mapper.*;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class HomeLayoutProviderTest {
    @Test void emptyRoomHasHonestFloorActivitiesButNoImaginaryBooks() {
        var rooms=mock(RoomMapper.class);var placements=mock(RoomPlacementMapper.class);var components=mock(PixelComponentMapper.class);
        when(rooms.selectOne(any())).thenReturn(room());when(placements.selectList(any())).thenReturn(List.of());
        var scene=new HomeLayoutProvider(rooms,placements,components).load(7);
        assertThat(scene.hotspots).noneMatch(h->h.type().equals("READ"));
        assertThat(scene.hotspots).anyMatch(h->h.type().equals("REST")&&h.name().equals("小屋地板"));
    }
    @Test void persistedFurnitureTagsAndRotationProduceReachableAdjacentRealTargets() {
        var rooms=mock(RoomMapper.class);var placements=mock(RoomPlacementMapper.class);var components=mock(PixelComponentMapper.class);
        when(rooms.selectOne(any())).thenReturn(room());var p=placement(5,8);p.setRotation(90);
        when(placements.selectList(any())).thenReturn(List.of(p));var c=book();when(components.selectById(42L)).thenReturn(c);
        var scene=new HomeLayoutProvider(rooms,placements,components).load(7);
        assertThat(scene.walkable[8][5]).isFalse();assertThat(scene.walkable[10][5]).isFalse();
        var target=scene.hotspots.stream().filter(h->h.type().equals("READ")).findFirst().orElseThrow();
        assertThat(target.componentId()).isEqualTo(42L);assertThat(target.name()).isEqualTo("我的蓝色柜子");
        assertThat(WorldLayouts.path(scene,new WorldState.Cell(10,11),new WorldState.Cell(target.x(),target.y()))).isNotNull();
    }
    @Test void objectsOnInaccessibleWallDoNotBecomeActivityTargets() {
        var rooms=mock(RoomMapper.class);var placements=mock(RoomPlacementMapper.class);var components=mock(PixelComponentMapper.class);
        when(rooms.selectOne(any())).thenReturn(room());when(placements.selectList(any())).thenReturn(List.of(placement(0,0)));when(components.selectById(42L)).thenReturn(book());
        assertThat(new HomeLayoutProvider(rooms,placements,components).load(7).hotspots).noneMatch(h->h.type().equals("READ"));
    }
    @Test void wallArtBecomesLookUpTargetFromReachableFloor() {
        var rooms=mock(RoomMapper.class);var placements=mock(RoomPlacementMapper.class);var components=mock(PixelComponentMapper.class);
        when(rooms.selectOne(any())).thenReturn(room());when(placements.selectList(any())).thenReturn(List.of(placement(3,3)));
        when(components.selectById(42L)).thenReturn(wallArt());
        var scene=new HomeLayoutProvider(rooms,placements,components).load(7);
        var spot=scene.hotspots.stream().filter(h->h.type().equals("LOOK_UP")).findFirst().orElseThrow();
        assertThat(spot.componentId()).isEqualTo(42L);
        assertThat(spot.name()).isEqualTo("蓝色挂画");
        assertThat(scene.walkable[spot.y()][spot.x()]).isTrue();
        assertThat(WorldLayouts.path(scene,new WorldState.Cell(10,11),new WorldState.Cell(spot.x(),spot.y()))).isNotNull();
    }
    @Test void fallbackLayoutStays20x14ForOutdoorAndLegacyPaths() {
        var fallback=WorldLayouts.homeFallback();
        assertThat(fallback.width).isEqualTo(20);
        assertThat(fallback.height).isEqualTo(14);
        assertThat(fallback.entry.x).isEqualTo(18);
        assertThat(fallback.portals).anyMatch(p->p.target().equals("GARDEN")&&p.x()==19);
    }
    @Test void homeRoom24x16PutsFloorFromRow10AndGardenPortalOnRightEdge() {
        var rooms=mock(RoomMapper.class);var placements=mock(RoomPlacementMapper.class);var components=mock(PixelComponentMapper.class);
        when(rooms.selectOne(any())).thenReturn(room());when(placements.selectList(any())).thenReturn(List.of());
        var scene=new HomeLayoutProvider(rooms,placements,components).load(7);
        assertThat(scene.width).isEqualTo(24);
        assertThat(scene.height).isEqualTo(16);
        assertThat(scene.walkable[9][0]).isFalse();
        assertThat(scene.walkable[10][0]).isTrue();
        var garden=scene.portals.stream().filter(p->p.target().equals("GARDEN")).findFirst().orElseThrow();
        assertThat(garden.x()).isEqualTo(23);
        assertThat(garden.y()).isEqualTo(11);
        assertThat(scene.walkable[garden.y()][garden.x()]).isTrue();
        assertThat(scene.entry.x).isEqualTo(22);
        assertThat(scene.entry.y).isEqualTo(11);
        assertThat(WorldLayouts.walkable(scene,scene.entry)).isTrue();
    }
    private static Room room(){var r=new Room();r.setId(8L);r.setUserId(7L);r.setWidth(24);r.setHeight(16);r.setVersion(4);return r;}
    private static RoomPlacement placement(int x,int y){var p=new RoomPlacement();p.setComponentId(42L);p.setX(x);p.setY(y);p.setRotation(0);return p;}
    private static PixelComponent book(){var c=new PixelComponent();c.setId(42L);c.setName("我的蓝色柜子");c.setTagsJson("[\"阅读\",\"书本\"]");c.setLayer(3);c.setFootprintW(3);c.setFootprintH(2);return c;}
    private static PixelComponent wallArt(){var c=new PixelComponent();c.setId(42L);c.setName("蓝色挂画");c.setCategory("WALL");c.setTagsJson("[]");c.setLayer(2);c.setFootprintW(3);c.setFootprintH(2);return c;}
}
