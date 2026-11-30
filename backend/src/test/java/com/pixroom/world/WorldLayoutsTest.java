package com.pixroom.world;

import org.junit.jupiter.api.Test;

import java.util.*;

import static com.pixroom.world.WorldState.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class WorldLayoutsTest {

    private static final int[][] DIRECTIONS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    // ---------- 尺寸与基础不变量 ----------

    @Test
    void outdoorScenesUseConfirmed24x16Grid() {
        for (Scene scene : List.of(garden(), beach())) {
            assertThat(scene.width).isEqualTo(WorldLayouts.OUTDOOR_WIDTH).isEqualTo(24);
            assertThat(scene.height).isEqualTo(WorldLayouts.OUTDOOR_HEIGHT).isEqualTo(16);
            assertThat(scene.walkable.length).isEqualTo(16);
            assertThat(Arrays.stream(scene.walkable).allMatch(row -> row.length == 24)).isTrue();
            assertThat(scene.entry).isNotNull();
            assertThat(WorldLayouts.walkable(scene, scene.entry)).as(scene.code + " entry").isTrue();
        }
        // HOME fallback 保留旧 20×14（HOME 由 HomeLayoutProvider 提供，本次不迁移）
        Scene home = WorldLayouts.homeFallback();
        assertThat(home.width).isEqualTo(20);
        assertThat(home.height).isEqualTo(14);
        assertThat(home.walkable.length).isEqualTo(14);
        assertThat(home.entry.x).isEqualTo(18);
        assertThat(home.entry.y).isEqualTo(11);
    }

    @Test
    void walkableRejectsOutOfBoundsAndBlockedCells() {
        Scene s = garden();
        assertThat(WorldLayouts.walkable(s, new Cell(-1, 10))).isFalse();
        assertThat(WorldLayouts.walkable(s, new Cell(0, -1))).isFalse();
        assertThat(WorldLayouts.walkable(s, new Cell(24, 10))).isFalse();
        assertThat(WorldLayouts.walkable(s, new Cell(0, 16))).isFalse();
        assertThat(WorldLayouts.walkable(s, new Cell(1, 10))).isTrue();
    }

    // ---------- GARDEN ----------

    @Test
    void gardenBlocksExactlyTheDirectionSheetTerrain() {
        Scene s = garden();
        Set<String> expected = new LinkedHashSet<>();
        rect(expected, 3, 8, 8, 10);     // 池塘
        rect(expected, 18, 8, 20, 9);    // 大树/秋千
        rect(expected, 9, 5, 15, 7);     // 花圃
        rect(expected, 17, 12, 21, 12);  // 右下花畦
        rect(expected, 3, 13, 3, 13);    // 小树/灌木 ×4
        rect(expected, 7, 13, 7, 13);
        rect(expected, 13, 14, 13, 14);
        rect(expected, 20, 14, 20, 14);

        assertThat(blockedCells(s)).containsExactlyInAnyOrderElementsOf(expected);
        // 障碍边界外必须保持可走
        for (Cell cell : List.of(new Cell(2, 8), new Cell(9, 8), new Cell(3, 7), new Cell(3, 11),
                new Cell(17, 8), new Cell(21, 8), new Cell(18, 7), new Cell(18, 10),
                new Cell(8, 5), new Cell(16, 5), new Cell(9, 4), new Cell(9, 8),
                new Cell(16, 12), new Cell(22, 12), new Cell(17, 11), new Cell(17, 13),
                new Cell(2, 13), new Cell(4, 13), new Cell(3, 12), new Cell(3, 14))) {
            assertThat(WorldLayouts.walkable(s, cell)).as("walkable " + cell.x + "," + cell.y).isTrue();
        }
    }

    @Test
    void gardenHotspotsPortalsAndEntryMatchDirectionSheet() {
        Scene s = garden();
        assertThat(s.entry).isEqualTo(new Cell(1, 10));
        assertThat(s.portals)
                .extracting(Portal::target, Portal::x, Portal::y)
                .containsExactlyInAnyOrder(tuple("HOME", 0, 10), tuple("BEACH", 23, 10));
        assertThat(s.hotspots)
                .extracting(Hotspot::type, Hotspot::name, Hotspot::x, Hotspot::y)
                .containsExactlyInAnyOrder(
                        tuple("LOOK_PLANTS", "花圃", 12, 8),
                        tuple("READ", "树荫下读书", 17, 9),
                        tuple("STARGAZE", "抬头看星星", 15, 12),
                        tuple("REST", "花园长椅", 16, 9),
                tuple("SIT_SWING", "花园秋千", 19, 10),tuple("SEAT", "花园长椅·坐下", 15, 8),tuple("WATCH", "池边看风景", 8, 11));
        for (Portal p : s.portals) {
            assertThat(WorldLayouts.walkable(s, new Cell(p.x(), p.y()))).as("portal " + p.target()).isTrue();
        }
        for (Hotspot h : s.hotspots) {
            assertThat(WorldLayouts.walkable(s, new Cell(h.x(), h.y()))).as("hotspot " + h.type()).isTrue();
        }
    }

    @Test
    void gardenIsFullyConnectedFromEntry() {
        assertFullyConnected(garden());
    }

    // ---------- BEACH ----------

    @Test
    void beachBlocksExactlyTheDirectionSheetTerrain() {
        Scene s = beach();
        Set<String> expected = new LinkedHashSet<>();
        rect(expected, 0, 0, 23, 5);   // 海面 rows 0..5
        rect(expected, 19, 6, 20, 9);  // 栈桥
        rect(expected, 0, 12, 2, 14);  // 左礁石

        assertThat(blockedCells(s)).containsExactlyInAnyOrderElementsOf(expected);
        for (Cell cell : List.of(new Cell(10, 6), new Cell(18, 6), new Cell(21, 6),
                new Cell(10, 7), new Cell(18, 10), new Cell(21, 10),
                new Cell(3, 12), new Cell(3, 14), new Cell(0, 11), new Cell(0, 15),
                new Cell(2, 11), new Cell(2, 15))) {
            assertThat(WorldLayouts.walkable(s, cell)).as("walkable " + cell.x + "," + cell.y).isTrue();
        }
        // 海面最下沿 / 栈桥 / 礁石内部仍不可走
        for (Cell cell : List.of(new Cell(10, 5), new Cell(10, 4), new Cell(19, 6), new Cell(20, 9),
                new Cell(0, 12), new Cell(2, 14))) {
            assertThat(WorldLayouts.walkable(s, cell)).as("blocked " + cell.x + "," + cell.y).isFalse();
        }
    }

    @Test
    void beachHotspotsPortalsAndEntryMatchDirectionSheet() {
        Scene s = beach();
        assertThat(s.entry).isEqualTo(new Cell(1, 10));
        assertThat(s.portals)
                .extracting(Portal::target, Portal::x, Portal::y)
                .containsExactlyInAnyOrder(tuple("GARDEN", 0, 10));
        assertThat(s.hotspots)
                .extracting(Hotspot::type, Hotspot::name, Hotspot::x, Hotspot::y)
                .containsExactlyInAnyOrder(
                        tuple("TOUCH_WATER", "岸边摸海水", 12, 6),tuple("WATCH_WAVES", "看浪处", 10, 6),
                        tuple("COLLECT_SHELL", "贝壳滩", 15, 10),
                        tuple("REST", "海边歇脚处", 9, 12));
        for (Portal p : s.portals) {
            assertThat(WorldLayouts.walkable(s, new Cell(p.x(), p.y()))).as("portal " + p.target()).isTrue();
        }
        for (Hotspot h : s.hotspots) {
            assertThat(WorldLayouts.walkable(s, new Cell(h.x(), h.y()))).as("hotspot " + h.type()).isTrue();
        }
    }

    @Test
    void beachIsFullyConnectedFromEntry() {
        assertFullyConnected(beach());
    }

    // ---------- 建筑占地 / 热点迁移 / 版本 ----------

    @Test
    void activeReadingPavilionBlocksFootprintAndMovesReadHotspotBesideIt() {
        WorldState state = new WorldState();
        Placement pavilion = placement("reading_pavilion", "阅读亭", 2, 2, 3, 3, "BUILDING", true);
        state.placements.add(pavilion);

        Scene s = WorldLayouts.outdoor("GARDEN", state);
        for (int y = 2; y < 5; y++) for (int x = 2; x < 5; x++) {
            assertThat(s.walkable[y][x]).as("footprint " + x + "," + y).isFalse();
        }
        assertThat(s.walkable[2][1]).isTrue();
        assertThat(s.walkable[5][2]).isTrue();
        // 原 READ 热点 (17,9) 移除，改到建筑下方 (x, y+height)
        assertThat(s.hotspots).noneMatch(h -> h.type().equals("READ") && h.x() == 17 && h.y() == 9);
        assertThat(s.hotspots).anyMatch(h -> h.type().equals("READ") && h.name().equals("阅读亭")
                && h.x() == 2 && h.y() == 5);
        assertThat(s.placements).containsExactly(pavilion);
    }

    @Test
    void activeStargazingDeckMovesStargazeHotspotBesideIt() {
        WorldState state = new WorldState();
        state.placements.add(placement("stargazing_deck", "观星平台", 6, 1, 3, 2, "BUILDING", true));

        Scene s = WorldLayouts.outdoor("GARDEN", state);
        for (int y = 1; y < 3; y++) for (int x = 6; x < 9; x++) {
            assertThat(s.walkable[y][x]).as("footprint " + x + "," + y).isFalse();
        }
        assertThat(s.hotspots).noneMatch(h -> h.type().equals("STARGAZE") && h.x() == 15 && h.y() == 12);
        assertThat(s.hotspots).anyMatch(h -> h.type().equals("STARGAZE") && h.name().equals("观星平台")
                && h.x() == 6 && h.y() == 3);
    }

    @Test
    void inactiveBuildingAndDecorationsNeverBlockOrMoveHotspots() {
        WorldState state = new WorldState();
        state.placements.add(placement("reading_pavilion", "阅读亭", 2, 2, 3, 3, "BUILDING", false));
        state.placements.add(placement("shell", "小贝壳", 6, 2, 1, 1, "DECORATION", true));

        Scene s = WorldLayouts.outdoor("GARDEN", state);
        for (int y = 2; y < 5; y++) for (int x = 2; x < 5; x++) {
            assertThat(s.walkable[y][x]).as("inactive building " + x + "," + y).isTrue();
        }
        assertThat(WorldLayouts.walkable(s, new Cell(6, 2))).isTrue();
        assertThat(s.hotspots).anyMatch(h -> h.type().equals("READ") && h.x() == 17 && h.y() == 9);
        assertThat(s.hotspots).noneMatch(h -> h.type().equals("READ") && h.x() == 2 && h.y() == 5);
    }

    @Test
    void sceneVersionsComeFromWorldState() {
        WorldState state = new WorldState();
        state.gardenVersion = 7;
        state.beachVersion = 9;
        assertThat(WorldLayouts.outdoor("GARDEN", state).version).isEqualTo(7);
        assertThat(WorldLayouts.outdoor("BEACH", state).version).isEqualTo(9);
    }

    // ---------- helpers ----------

    private static Scene garden() {
        return WorldLayouts.outdoor("GARDEN", new WorldState());
    }

    private static Scene beach() {
        return WorldLayouts.outdoor("BEACH", new WorldState());
    }

    private static Placement placement(String template, String name, int x, int y,
                                       int width, int height, String kind, boolean active) {
        Placement p = new Placement();
        p.id = UUID.randomUUID().toString();
        p.template = template;
        p.name = name;
        p.x = x;
        p.y = y;
        p.width = width;
        p.height = height;
        p.kind = kind;
        p.active = active;
        p.source = "USER";
        return p;
    }

    private static Set<String> blockedCells(Scene s) {
        Set<String> cells = new LinkedHashSet<>();
        for (int y = 0; y < s.height; y++) for (int x = 0; x < s.width; x++) {
            if (!s.walkable[y][x]) cells.add(x + "," + y);
        }
        return cells;
    }

    private static void rect(Set<String> cells, int x1, int y1, int x2, int y2) {
        for (int y = y1; y <= y2; y++) for (int x = x1; x <= x2; x++) cells.add(x + "," + y);
    }

    /** 任务要求：BFS 从 entry 断言能到达全部 hotspot 邻格与 portal。 */
    private static void assertFullyConnected(Scene s) {
        Set<Cell> reachable = reachableFrom(s, s.entry);
        assertThat(reachable).as(s.code + " entry reachable set").isNotEmpty();

        for (int y = 0; y < s.height; y++) for (int x = 0; x < s.width; x++) {
            if (s.walkable[y][x]) {
                assertThat(reachable).as(s.code + " walkable " + x + "," + y).contains(new Cell(x, y));
            }
        }
        for (Portal p : s.portals) {
            assertThat(reachable).as(s.code + " portal " + p.target()).contains(new Cell(p.x(), p.y()));
        }
        for (Hotspot h : s.hotspots) {
            assertThat(reachable).as(s.code + " hotspot cell " + h.type()).contains(new Cell(h.x(), h.y()));
            boolean adjacentReachable = Arrays.stream(DIRECTIONS)
                    .map(d -> new Cell(h.x() + d[0], h.y() + d[1]))
                    .anyMatch(c -> WorldLayouts.walkable(s, c) && reachable.contains(c));
            assertThat(adjacentReachable).as(s.code + " hotspot neighbour " + h.type()).isTrue();
        }
    }

    private static Set<Cell> reachableFrom(Scene s, Cell from) {
        Set<Cell> seen = new LinkedHashSet<>();
        if (!WorldLayouts.walkable(s, from)) return seen;
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        seen.add(from);
        queue.add(from);
        while (!queue.isEmpty()) {
            Cell c = queue.remove();
            for (int[] d : DIRECTIONS) {
                Cell next = new Cell(c.x + d[0], c.y + d[1]);
                if (WorldLayouts.walkable(s, next) && seen.add(next)) queue.add(next);
            }
        }
        return seen;
    }
}
