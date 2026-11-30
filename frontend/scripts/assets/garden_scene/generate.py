"""M2 花园（GARDEN）正式像素素材生成器（384×256 vpx，S=1）。

一次运行从零产出：

  1. frontend/public/scene/garden/*.png   分层素材（背景/视差/水体/可动件/前景）
  2. frontend/public/scene/garden/layers.json  图层契约 v2（相机/视差/水体/灯光/逻辑）
  3. docs/assets/2026-11-06-m2-final/garden-{day,dusk,night,rain}.png
     四时合成预览（4x nearest，1536×1024 + 标题条）

构图按已确认方向稿（docs/archive/scene-engine/2026-11-06-m2-outdoor-directions.md）：
顶部木栅栏 + 远景树冠带（视差）；左中池塘（WATER 3 帧 + 高光）；中部两畦花圃；
右侧大树 + 秋千；下方长椅 + 蜿蜒土路；左右两个门户（→HOME / →BEACH）。

运行（仓库根目录，可重复运行，输出逐字节一致）：
  python frontend/scripts/assets/garden_scene/generate.py
"""

from __future__ import annotations

import math
import os
import random
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import outdoor_common as oc  # noqa: E402
from outdoor_common import (  # noqa: E402
    P,
    Canvas,
    MODES,
    PREVIEW_DIR,
    PREVIEW_SCALE,
    PREVIEW_TIME_MS,
    SCENE_H,
    SCENE_W,
    bench,
    big_tree,
    bush,
    canopy,
    cloud_shadow,
    contact_sheet,
    dither_rect,
    fence_row,
    flower_cluster,
    grass_field,
    lantern_post,
    mix,
    new_layer,
    path_ribbon,
    planter_bed,
    pond_glint,
    pond_water,
    reeds,
    shade,
    sky_gradient,
    speckle,
    star_field,
    moon_disc,
    sun_disc,
    cloud_puff,
    save_preview,
    butterfly_sprite,
)

SCENE_DIR = os.path.join("frontend", "public", "scene", "garden")
SCENE_CODE = "GARDEN"
SEEDS = {
    "sky": 2026110601,
    "treeline": 2026110602,
    "fence": 2026110603,
    "ground": 2026110604,
    "pond": 2026110605,
    "beds": 2026110606,
    "tree": 2026110607,
    "props": 2026110608,
    "lights": 2026110609,
    "effects": 2026110610,
}

# 关键构图坐标（与后端 WorldLayouts 对齐，逻辑格 × 16 换算）
POND = {"cx": 96, "cy": 152, "rx": 52, "ry": 31}  # 池塘 x3..8 y8..10
GROUND_TOP = 86  # 草地起点（栅栏底部）
TREE = {"cx": 312, "base_y": 162}  # 大树 x18..20 y8..9
SWING_SEAT_Y = 148
BENCH = {"x": 218, "y": 158, "w": 46}  # 长椅（REST 热点 16,9 附近）
MAIN_PATH = [(0, 170), (64, 176), (132, 186), (200, 182), (300, 174), (384, 166)]
BRANCH_PATH = [(132, 186), (150, 214), (170, 238), (200, 252)]
FLOWER_BEDS = (
    ((144, 76, 112, 22), ["coral", "gold", "cream", "rose"]),
    ((148, 100, 104, 22), ["rose", "cream", "blue", "coral"]),
    ((268, 188, 72, 22), ["blue", "cream", "rose", "gold"]),
)


def flower_palette(keys) -> list[str]:
    return [
        {"coral": P["coral"], "gold": P["gold"], "cream": P["cream_hi"], "rose": P["rose"],
         "blue": P["blue"], "purple": P["purple"]}[key]
        for key in keys
    ]


# --------------------------------------------------------------------------- 天空（四时）


def build_sky(mode: str) -> Canvas:
    cv = Canvas(SCENE_W, 120)
    seed = SEEDS["sky"] + MODES.index(mode) * 31
    rng = random.Random(seed)
    if mode == "day":
        sky_gradient(
            cv,
            SCENE_W,
            120,
            (("#dfe9d6", 0.0), ("#cfe2c8", 0.20), ("#b7d0ad", 0.48), ("#9cbb94", 0.78), ("#8cae87", 1.0)),
            seed,
        )
        sun_disc(cv, 66, 16, 8)
        cloud_puff(cv, 150, 22, 0.75, seed + 1)
        cloud_puff(cv, 268, 14, 0.55, seed + 2)
        # 远处树影压边（让天空与树冠带衔接，不出现透明缝）
        cv.ohline(0, 96, SCENE_W, P["leaf_mid"], 30)
    elif mode == "dusk":
        sky_gradient(
            cv,
            SCENE_W,
            120,
            (("#6e5f7e", 0.0), ("#a9777f", 0.16), ("#dd9670", 0.38), ("#f2b070", 0.62), ("#c98a54", 1.0)),
            seed,
        )
        sun_disc(cv, 292, 44, 10, core=P["gold_hi"], halo=P["coral"])
        # 晚霞横带
        for i in range(3):
            y = 26 + i * 9
            cv.ohline(40 + i * 12, y, 300 - i * 40, P["gold_hi"], 34 - i * 8)
        for _ in range(26):
            cv.opx(rng.randrange(SCENE_W), rng.randrange(8, 52), P["cream"], 70)
    elif mode == "night":
        sky_gradient(
            cv,
            SCENE_W,
            120,
            (("#080f20", 0.0), ("#101a34", 0.28), ("#17253f", 0.58), ("#20334f", 1.0)),
            seed,
        )
        star_field(cv, 0, 0, SCENE_W, 66, seed + 3, 46)
        moon_disc(cv, 302, 22, 12)
        cv.ohline(0, 92, SCENE_W, P["night_mid"], 90)
    else:  # rain
        sky_gradient(
            cv,
            SCENE_W,
            120,
            (("#667b7c", 0.0), ("#7b8f8d", 0.26), ("#8fa29d", 0.56), ("#9fafa6", 1.0)),
            seed,
        )
        for i, (cx, cy, scale) in enumerate(((82, 22, 1.1), (206, 14, 0.9), (318, 28, 1.2))):
            for blob in range(4):
                bx = cx + int((blob - 1.5) * 22 * scale)
                by = cy + int((blob % 2) * 4 * scale)
                rr = int((11 + blob) * scale)
                cv.ellipse(bx - rr, by - rr // 2, rr * 2, rr, mix(P["sky_rain"], P["night_mid"], 0.18))
            cv.ohline(cx - 36, cy + 8, 72, P["cream_dim"], 26)
        # 雨幕
        for _ in range(90):
            x = rng.randrange(SCENE_W)
            y = rng.randrange(10, 92)
            cv.opx(x, y, P["water_foam"], 70)
    return cv


# --------------------------------------------------------------------------- 远景树冠带（视差）


def build_far_treeline() -> Canvas:
    """顶部远景：雾霭 -> 远树冠 -> 中景树冠 -> 连续树篱带；上方透明留给天空。"""
    box = (-48, -32, 480, 120)
    cv = new_layer(box)
    rng = random.Random(SEEDS["treeline"])
    pale = mix(P["sky_day"], P["leaf_mid"], 0.62)
    # 雾霭（越靠下越实）
    for y in range(8, 40):
        t = (y - 8) / 32
        cv.ohline(-48, y, 480, mix(P["sky_day"], pale, t), int(120 * t))
    # 远树冠：低饱和、无 ink 轮廓（空气透视）
    for index, cx in enumerate(range(-52, 452, 30)):
        cy = 24 + rng.randint(-5, 5)
        rx = rng.randint(13, 20)
        ry = rng.randint(9, 13)
        canopy(
            cv,
            cx,
            cy,
            rx,
            ry,
            SEEDS["treeline"] + index,
            deep=mix(pale, P["leaf_deep"], 0.18),
            mid=mix(pale, P["leaf"], 0.25),
            light=mix(pale, P["leaf_light"], 0.3),
            hi=mix(pale, P["leaf_hi"], 0.35),
            outline=mix(pale, P["leaf_deep"], 0.3),
        )
    # 中景树冠：更饱和、轮廓开始出现
    for index, cx in enumerate(range(-44, 440, 52)):
        cy = 46 + rng.randint(-7, 6)
        rx = rng.randint(20, 29)
        ry = rng.randint(12, 17)
        canopy(
            cv,
            cx,
            cy,
            rx,
            ry,
            SEEDS["treeline"] + 100 + index,
            deep=mix(P["leaf_deep"], P["sky_day"], 0.12),
            mid=P["leaf"],
            light=P["leaf_light"],
            hi=P["leaf_hi"],
            outline=P["ink_soft"],
        )
    # 连续树篱带（底部不透明，保证草地接缝）
    for x in range(-48, 432):
        top = 58 + int(6 * math.sin(x * 0.045 + 1.3)) + int(3 * math.sin(x * 0.11 + 0.4))
        for y in range(top, 88):
            t = (y - top) / max(1, 88 - top)
            if t < 0.25:
                color = P["leaf_dark"]
            elif t < 0.6:
                color = P["leaf"]
            else:
                color = P["leaf_deep"]
            if rng.random() < 0.10:
                color = rng.choice((P["leaf"], P["leaf_light"], P["leaf_deep"]))
            cv.px(x, y, color)
    # 树篱上的叶簇起伏 + 亮边
    for _ in range(80):
        cx = rng.randrange(-48, 432)
        top = 58 + int(6 * math.sin(cx * 0.045 + 1.3)) + int(3 * math.sin(cx * 0.11 + 0.4))
        cy = top + rng.randint(-8, 2)
        r = rng.randint(4, 9)
        cv.ellipse(cx - r, cy - r // 2, r * 2, r, rng.choice((P["leaf"], P["leaf_dark"])))
        if rng.random() < 0.6:
            cv.hline(cx - r + 2, cy - r // 2, max(2, r), P["leaf_light"])
    # 高树剪影（高出树篱，成为视差层里的“远树”）
    for i, (cx, top, size) in enumerate(
        ((-20, 24, 26), (58, 30, 22), (150, 18, 30), (238, 26, 24), (330, 22, 28), (420, 30, 22))
    ):
        canopy(cv, cx, top, size, int(size * 0.62), SEEDS["treeline"] + 200 + i, outline=P["ink_soft"])
        cv.rect(cx - 2, top + int(size * 0.5), 4, 20, P["wood_dark"])
        cv.rect(cx - 2, top + int(size * 0.5), 1, 20, P["wood"])
    # 地形底部暗边（地面层会从 y=86 开始覆盖）
    for x in range(-48, 432):
        if rng.random() < 0.55:
            cv.px(x, 87, P["leaf_deep"])
    return cv


# --------------------------------------------------------------------------- 栅栏（视差近景）


def build_fence() -> Canvas:
    box = (-24, 50, 432, 38)
    cv = new_layer(box)
    fence_row(cv, -24, 408, base_y=86, seed=SEEDS["fence"], step=26)
    return cv


# --------------------------------------------------------------------------- 地面（草地 + 土路 + 池塘让位）


def build_ground() -> Canvas:
    box = (0, GROUND_TOP, SCENE_W, SCENE_H - GROUND_TOP)
    cv = new_layer(box)
    grass_field(cv, 0, GROUND_TOP, SCENE_W, SCENE_H - GROUND_TOP, SEEDS["ground"])
    rng = random.Random(SEEDS["ground"] + 1)
    # 靠近栅栏的一小段草更亮（远处受光），靠近底部更暗
    for y in range(GROUND_TOP, GROUND_TOP + 10):
        cv.ohline(0, y, SCENE_W, P["grass_hi"], 26)
    for y in range(SCENE_H - 26, SCENE_H):
        cv.ohline(0, y, SCENE_W, P["grass_deep"], 34)
    # 土路主干 + 支路
    path_ribbon(cv, MAIN_PATH, 16, SEEDS["ground"] + 2)
    path_ribbon(cv, BRANCH_PATH, 10, SEEDS["ground"] + 3)
    # 路口小碎石广场（左右门户前）
    for cx, cy, rw, rh in ((6, 172, 30, 20), (374, 166, 26, 18)):
        cv.ellipse(cx - rw // 2, cy - rh // 2, rw, rh, P["dirt"])
        cv.ellipse(cx - rw // 2 + 2, cy - rh // 2 + 2, rw - 4, rh - 4, P["dirt_light"])
        speckle(cv, cx - rw // 2, cy - rh // 2, rw, rh, (P["dirt_hi"], P["dirt_dark"]), SEEDS["ground"] + 4, 0.2)
    # 池塘让位：外圈湿泥 + 深色岸线 + 椭圆挖空（WATER 层从下面透出）
    cv.ellipse(POND["cx"] - POND["rx"] - 5, POND["cy"] - POND["ry"] - 4, POND["rx"] * 2 + 10, POND["ry"] * 2 + 8, P["grass_deep"])
    cv.ellipse(POND["cx"] - POND["rx"] - 3, POND["cy"] - POND["ry"] - 2, POND["rx"] * 2 + 6, POND["ry"] * 2 + 4, P["dirt_dark"])
    cv.ellipse(POND["cx"] - POND["rx"] - 1, POND["cy"] - POND["ry"] - 1, POND["rx"] * 2 + 2, POND["ry"] * 2 + 2, P["water_deep"])
    cv.punch_ellipse(
        POND["cx"] - POND["rx"] + 3,
        POND["cy"] - POND["ry"] + 3,
        POND["rx"] * 2 - 6,
        POND["ry"] * 2 - 6,
    )
    # 池岸再补一圈 1px 轮廓（挖空之后画，落在水面上形成岸线）
    for i in range(3):
        cv.oellipse(
            POND["cx"] - POND["rx"] + 3 - i,
            POND["cy"] - POND["ry"] + 3 - i,
            POND["rx"] * 2 - 6 + i * 2,
            POND["ry"] * 2 - 6 + i * 2,
            P["water_deep"],
            70 - i * 20,
        )
    # 花圃下方的草色阴影（让木边框“坐”在草地上）
    for (bx, by, bw, bh), _ in FLOWER_BEDS:
        cv.oellipse(bx + 2, by + bh - 4, bw - 4, 10, P["grass_deep"], 90)
    # 树与长椅下的草色暗部（阴影层单独画，这里只压一点环境）
    cv.oellipse(TREE["cx"] - 62, TREE["base_y"] - 8, 124, 28, P["grass_deep"], 70)
    # 路边小石子/杂草
    for _ in range(40):
        x = rng.randrange(6, SCENE_W - 6)
        y = rng.randrange(GROUND_TOP + 6, SCENE_H - 4)
        cv.px(x, y, P["stone_light"] if rng.random() < 0.4 else P["grass_light"])
    return cv


def build_shadow_tree() -> Canvas:
    box = (252, 140, 108, 30)
    cv = new_layer(box)
    rng = random.Random(SEEDS["ground"] + 9)
    # 树冠落影（椭圆 + 抖动边缘，避免像贴片）
    cx, cy = TREE["cx"] - 6, TREE["base_y"] - 1
    for i in range(5):
        rx = 56 - i * 5
        ry = 11 - i * 1
        cv.oellipse(cx - rx, cy - ry, rx * 2, ry * 2, P["leaf_deep"], 34)
    for _ in range(60):
        x = cx + rng.randint(-58, 58)
        y = cy + rng.randint(-9, 9)
        cv.opx(x, y, P["leaf_deep"], 30)
    # 秋千落影
    cv.oellipse(276 - 16, SWING_SEAT_Y + 8, 34, 7, P["ink"], 40)
    return cv


# --------------------------------------------------------------------------- 池塘 / 可动件


def build_pond_water(frame: int) -> Canvas:
    cv = new_layer((0, 0, SCENE_W, SCENE_H))
    pond_water(cv, POND["cx"], POND["cy"], POND["rx"], POND["ry"], frame, SEEDS["pond"])
    return cv


def build_pond_glint() -> Canvas:
    cv = new_layer((0, 0, SCENE_W, SCENE_H))
    pond_glint(cv, POND["cx"], POND["cy"], POND["rx"], POND["ry"], SEEDS["pond"] + 5)
    return cv


def build_pond_bank() -> Canvas:
    """池岸装饰：湿土、石头、芦苇、苔藓（叠在 WATER 之上，压住水岸接缝）。"""
    box = (26, 104, 142, 100)
    cv = new_layer(box)
    rng = random.Random(SEEDS["pond"] + 11)
    cx, cy, rx, ry = POND["cx"], POND["cy"], POND["rx"], POND["ry"]
    # 岸边水痕（内侧暗带，压在水面边缘）
    for i in range(4):
        cv.oellipse(cx - rx + 6 + i, cy - ry + 5 + i, rx * 2 - 12 - i * 2, ry * 2 - 10 - i * 2, P["water_deep"], 30)
    # 湿泥
    for _ in range(52):
        ang = rng.random() * math.tau
        px = int(cx + math.cos(ang) * (rx + rng.uniform(1, 6)))
        py = int(cy + math.sin(ang) * (ry + rng.uniform(1, 6)))
        cv.px(px, py, rng.choice((P["dirt_dark"], P["wet_sand"], P["grass_deep"])))
    # 岸边石头
    for _ in range(7):
        ang = rng.random() * math.tau
        px = int(cx + math.cos(ang) * (rx + rng.uniform(2, 7)))
        py = int(cy + math.sin(ang) * (ry + rng.uniform(2, 7)))
        w = rng.randint(5, 9)
        h = rng.randint(3, 5)
        cv.ellipse(px - w // 2, py - h // 2, w, h, P["stone_dark"])
        cv.ellipse(px - w // 2 + 1, py - h // 2, w - 2, h - 1, P["stone"])
        cv.hline(px - w // 2 + 2, py - h // 2, w - 4, P["stone_light"])
    # 芦苇丛（左上 / 右下）
    reeds(cv, 54, 128, 4, SEEDS["pond"] + 12, height=16)
    reeds(cv, 138, 180, 5, SEEDS["pond"] + 13, height=14)
    reeds(cv, 66, 182, 3, SEEDS["pond"] + 14, height=11)
    # 岸上小花
    for cx2, cy2 in ((38, 168), (152, 130), (120, 190), (60, 118)):
        flower_cluster(cv, cx2, cy2, SEEDS["pond"] + cx2, [P["cream_hi"], P["rose"], P["gold"]], scale=1, stem_h=3)
    # 苔藓/草叶压边
    for _ in range(40):
        ang = rng.random() * math.tau
        px = int(cx + math.cos(ang) * (rx + rng.uniform(-1, 3)))
        py = int(cy + math.sin(ang) * (ry + rng.uniform(-1, 3)))
        cv.px(px, py, rng.choice((P["moss"], P["grass_light"], P["leaf_light"])))
    return cv


# --------------------------------------------------------------------------- 花圃


def build_flowerbed(index: int) -> Canvas:
    (x, y, w, h), palette_keys = FLOWER_BEDS[index]
    cv = new_layer((x - 4, y - 4, w + 8, h + 8))
    # 落影
    cv.oellipse(x - 2, y + h - 4, w + 4, 10, P["leaf_deep"], 90)
    planter_bed(
        cv,
        x,
        y,
        w,
        h,
        SEEDS["beds"] + index * 17,
        flower_palette(palette_keys),
        flowers_per_row=max(6, w // 11),
    )
    return cv


# --------------------------------------------------------------------------- 门户


def _gate_posts(cv: Canvas, x0: int, x1: int, top: int, bottom: int):
    """木门/拱门框：两根立柱 + 顶梁 + 1px 轮廓。"""
    for px in (x0, x1 - 6):
        cv.rect(px, top, 6, bottom - top, P["ink"])
        cv.rect(px + 1, top + 1, 4, bottom - top - 1, P["wood"])
        cv.rect(px + 1, top + 1, 1, bottom - top - 1, P["wood_light"])
        cv.rect(px + 4, top + 1, 1, bottom - top - 1, P["wood_dark"])
    cv.rect(x0 - 4, top - 8, x1 - x0 + 8, 9, P["ink"])
    cv.rect(x0 - 3, top - 7, x1 - x0 + 6, 7, P["wood_warm"])
    cv.hline(x0 - 2, top - 7, x1 - x0 + 4, P["wood_hi"])
    cv.hline(x0 - 2, top - 2, x1 - x0 + 4, P["wood_deep"])
    # 顶梁两端小斜撑
    cv.px(x0 - 4, top - 1, P["wood_dark"])
    cv.px(x1 + 3, top - 1, P["wood_dark"])
    cv.px(x0 - 4, top - 2, P["wood_light"])
    cv.px(x1 + 3, top - 2, P["wood_light"])


def build_gate_home() -> Canvas:
    """左侧木门 → HOME：门洞里是暖灯小屋。"""
    box = (-6, 124, 48, 80)
    cv = new_layer(box)
    rng = random.Random(SEEDS["props"] + 1)
    x0, x1 = 0, 30
    top, bottom = 136, 198
    _gate_posts(cv, x0, x1, top, bottom)
    # 门洞内的暖屋（内嵌远景）
    ox, oy, ow, oh = x0 + 7, top + 4, x1 - x0 - 14, bottom - top - 6
    cv.rect(ox, oy, ow, oh, "#2b1e16")
    # 墙面木板
    for y in range(oy, oy + oh):
        t = (y - oy) / oh
        cv.hline(ox, y, ow, mix("#4a3122", "#6b4a30", t))
    for x in range(ox + 2, ox + ow - 1, 5):
        cv.vline(x, oy, oh, "#3a2a1e")
    # 暖窗
    wx, wy, ww, wh = ox + 3, oy + 8, 9, 9
    cv.rect(wx - 1, wy - 1, ww + 2, wh + 2, P["wood_deep"])
    cv.rect(wx, wy, ww, wh, "#ffe6a3")
    cv.rect(wx, wy, ww, 2, "#fff3d0")
    cv.vline(wx + ww // 2, wy, wh, P["wood_deep"])
    cv.hline(wx, wy + wh // 2, ww, P["wood_deep"])
    cv.opx(wx + 2, wy + 2, "#fffaf0", 220)
    # 门口地面 + 一小片暖光
    cv.hline(ox, oy + oh - 5, ow, P["dirt_dark"])
    cv.hline(ox, oy + oh - 4, ow, P["dirt"])
    cv.oellipse(ox - 1, oy + oh - 8, ow + 2, 7, P["gold"], 60)
    # 门框内阴影
    cv.ovline(ox, oy, oh, "#241a15", 140)
    cv.ovline(ox + ow - 1, oy, oh, "#241a15", 140)
    cv.ohline(ox, oy + oh - 1, ow, "#241a15", 140)
    # 藤蔓/玫瑰
    for i in range(5):
        yy = top + 8 + i * 9
        cv.px(x1 - 1, yy, P["leaf"])
        cv.px(x1 - 2, yy + 1, P["leaf_light"])
        if i % 2 == 0:
            cv.px(x1, yy + 2, P["rose"])
    cv.px(x0 + 2, top + 12, P["rose"])
    cv.px(x0 + 3, top + 13, P["leaf_dark"])
    # 门前石阶
    cv.hline(-2, bottom - 2, 36, P["stone"])
    cv.hline(-2, bottom - 1, 36, P["stone_dark"])
    return cv


def build_gate_beach() -> Canvas:
    """右侧栅栏缺口 → BEACH：门洞里看到海。"""
    box = (340, 120, 48, 82)
    cv = new_layer(box)
    x0, x1 = 352, 382
    top, bottom = 132, 196
    _gate_posts(cv, x0, x1, top, bottom)
    ox, oy, ow, oh = x0 + 7, top + 4, x1 - x0 - 14, bottom - top - 6
    # 门洞里的海边小景：天空 -> 海 -> 沙
    cv.rect(ox, oy, ow, oh, P["sky_day"])
    sky_h = int(oh * 0.34)
    for y in range(sky_h):
        cv.hline(ox, oy + y, ow, mix("#cfe4de", "#9fb4d8", y / max(1, sky_h)))
    for y in range(sky_h, int(oh * 0.62)):
        cv.hline(ox, oy + y, ow, mix(P["sea_light"], P["sea"], (y - sky_h) / max(1, int(oh * 0.62) - sky_h)))
    for i in range(3):
        cv.hline(ox + 1, oy + sky_h + i * 3, ow - 2, P["water_foam"])
    for y in range(int(oh * 0.62), oh):
        t = (y - int(oh * 0.62)) / max(1, oh - int(oh * 0.62))
        cv.hline(ox, oy + y, ow, mix(P["sand_light"], P["sand"], t))
    cv.hline(ox, oy + int(oh * 0.62), ow, P["cream_hi"])
    # 远处小帆船
    cv.poly([(ox + 8, oy + sky_h - 2), (ox + 8, oy + sky_h - 8), (ox + 12, oy + sky_h - 2)], P["cream_hi"])
    cv.hline(ox + 6, oy + sky_h - 1, 8, P["wood_dark"])
    # 门洞阴影 + 藤蔓
    cv.ovline(ox, oy, oh, "#241a15", 130)
    cv.ovline(ox + ow - 1, oy, oh, "#241a15", 130)
    cv.ohline(ox, oy, ow, "#241a15", 120)
    for i in range(4):
        yy = top + 10 + i * 10
        cv.px(x0 + 2, yy, P["leaf"])
        cv.px(x0 + 3, yy + 1, P["mint"])
        if i % 2 == 1:
            cv.px(x0 + 1, yy + 2, P["cream_hi"])
    return cv


# --------------------------------------------------------------------------- 可动件


def build_big_tree() -> Canvas:
    box = (248, 22, 128, 148)
    cv = new_layer(box)
    big_tree(
        cv,
        TREE["cx"],
        TREE["base_y"],
        trunk_h=44,
        crown_rx=54,
        crown_ry=42,
        seed=SEEDS["tree"],
        trunk_w=10,
    )
    return cv


def build_swing() -> Canvas:
    box = (258, 94, 60, 68)
    cv = new_layer(box)
    rng = random.Random(SEEDS["tree"] + 5)
    seat_x, seat_y, seat_w = 272, SWING_SEAT_Y, 32
    # 横枝（秋千挂在树上，单独出图方便 SWAY）
    cv.hline(seat_x - 4, 100, seat_w + 8, P["ink"], 3)
    cv.hline(seat_x - 4, 99, seat_w + 8, P["wood_light"])
    cv.hline(seat_x - 3, 100, seat_w + 6, P["wood"])
    cv.hline(seat_x - 3, 101, seat_w + 6, P["wood_dark"])
    for kx in (seat_x + 2, seat_x + seat_w - 3):
        cv.px(kx, 103, P["wood_deep"])
    # 吊绳（浅米色，带 1px 轮廓间隔）
    for rx in (seat_x + 1, seat_x + seat_w - 2):
        top = 102
        cv.rect(rx, top, 1, seat_y - top, P["cream_dim"])
        cv.rect(rx + 1, top, 1, seat_y - top, P["ink_soft"])
        for _ in range(4):
            cv.px(rx, top + rng.randint(6, seat_y - top - 2), P["cream"])
    # 木座
    cv.rect(seat_x - 3, seat_y, seat_w + 6, 6, P["ink"])
    cv.rect(seat_x - 2, seat_y + 1, seat_w + 4, 4, P["wood_light"])
    cv.hline(seat_x - 2, seat_y + 1, seat_w + 4, P["wood_hi"])
    cv.hline(seat_x - 2, seat_y + 3, seat_w + 4, P["wood"])
    cv.rect(seat_x - 2, seat_y + 4, seat_w + 4, 1, P["wood_dark"])
    cv.px(seat_x + 3, seat_y + 2, P["wood_deep"])
    cv.px(seat_x + seat_w - 4, seat_y + 2, P["wood_deep"])
    # 座下小挂件/落影由 FLOOR 层负责
    return cv


def build_lantern(index: int) -> Canvas:
    if index == 0:
        x, base_y = 30, 204
    else:
        x, base_y = 186, 196
    box = (x - 10, base_y - 48, 22, 52)
    cv = new_layer(box)
    lantern_post(cv, x, base_y, SEEDS["lights"] + index, height=30, lit=True)
    # 灯柱下的小草（压住柱脚）
    rng = random.Random(SEEDS["lights"] + 20 + index)
    for _ in range(5):
        gx = x + rng.randint(-6, 6)
        cv.px(gx, base_y - 2, P["grass_light"])
        cv.px(gx, base_y - 3, P["grass_hi"])
    return cv


def string_light_points(count: int = 12):
    """串灯灯泡坐标（绘图、lighting 共用；与 layers.json 保持一致）。"""
    points = []
    x0, y0 = 18, 66
    x1, y1 = 296, 60
    sag = 14
    for i in range(count):
        t = i / (count - 1)
        x = x0 + (x1 - x0) * t
        y = y0 + (y1 - y0) * t + sag * math.sin(math.pi * t)
        points.append((round(x), round(y)))
    return points


def build_string_lights() -> Canvas:
    box = (6, 46, 310, 34)
    cv = new_layer(box)
    points = string_light_points()
    # 电线
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        cv.line([(x0, y0), (x1, y1)], P["ink"])
    # 灯泡：乳白玻璃 + 暖芯（点亮靠 lighting.stringLights 的加色光斑）
    for i, (x, y) in enumerate(points):
        cv.px(x, y + 1, P["wood_dark"])
        cv.rect(x - 1, y + 2, 2, 2, P["cream"])
        cv.px(x, y + 3, P["gold_hi"])
        if i % 4 == 2:
            cv.px(x - 1, y + 2, P["mint"])
        cv.px(x, y + 4, P["gold"] if i % 3 else P["gold_deep"])
    return cv


# --------------------------------------------------------------------------- 前景 / 天气层 / 蝴蝶


def build_foreground() -> Canvas:
    """前景遮挡：底部草叶剪影 + 左右下角灌木，只压边缘，中央保持通透。"""
    cv = new_layer((0, 0, SCENE_W, SCENE_H))
    rng = random.Random(SEEDS["effects"] + 3)
    # 底部草带
    for x in range(SCENE_W):
        top = SCENE_H - 10 - int(5 * math.sin(x * 0.05 + 0.7)) - int(3 * math.sin(x * 0.17))
        for y in range(top, SCENE_H):
            t = (y - top) / max(1, SCENE_H - top)
            cv.px(x, y, mix(P["leaf_dark"], P["leaf_deep"], t))
        # 草尖
        for _ in range(2):
            blade_h = rng.randint(4, 12)
            bx = x
            lean = rng.choice((-1, 0, 1))
            for i in range(blade_h):
                cv.px(bx + (lean if i > blade_h * 0.55 else 0), top - i, P["leaf_dark"])
            cv.px(bx + lean, top - blade_h, P["leaf_light"])
    # 底角灌木剪影
    for cx, cy, rx, ry in ((14, SCENE_H - 8, 34, 20), (SCENE_W - 12, SCENE_H - 6, 30, 18)):
        cv.ellipse(cx - rx, cy - ry, rx * 2, ry * 2, P["leaf_deep"])
        cv.ellipse(cx - rx + 4, cy - ry + 2, rx * 2 - 8, ry * 2 - 6, P["leaf_dark"])
        for _ in range(7):
            cv.px(cx + rng.randint(-rx + 4, rx - 4), cy - ry + rng.randint(1, ry), P["leaf_light"])
    # 底部零星小花
    for x, kind in ((96, P["rose"]), (150, P["gold"]), (262, P["cream_hi"]), (330, P["coral"])):
        cv.px(x, SCENE_H - 12, kind)
        cv.px(x + 1, SCENE_H - 11, shade(kind, 0.8))
        cv.px(x, SCENE_H - 11, P["leaf_dark"])
    return cv


def build_cloud_shadow() -> Canvas:
    cv = new_layer((0, 0, SCENE_W, SCENE_H))
    cloud_shadow(cv, SEEDS["effects"] + 7)
    return cv


def build_butterfly(variant: int) -> Canvas:
    return butterfly_sprite(variant)


# --------------------------------------------------------------------------- layers.json


def build_manifest() -> dict:
    bulbs = []
    for i, (x, y) in enumerate(string_light_points()):
        bulbs.append(
            {
                "index": i,
                "x": x,
                "y": y + 3,
                "color": P["mint"] if i % 4 == 2 else P["gold_hi"],
                "radius": 20,
                "intensity": {"day": 0.0, "dusk": 0.42, "night": 0.82, "rain": 0.58},
                "flicker": {
                    "type": "twinkle",
                    "periodMs": 2400 + (i % 3) * 260,
                    "amplitude": 0.22,
                    "phase": round((i * 0.37) % 1.0, 2),
                },
            }
        )
    manifest = oc.base_manifest(
        SCENE_CODE,
        "暖木花园 · 苔绿晨光 + 夜灯",
        "frontend/scripts/assets/garden_scene/generate.py",
        SEEDS,
    )
    manifest["layerOrder"] = [
        {"name": "SKY_GRADIENT", "z": -10, "note": "户外无天空图；整屏环境色由 lighting.ambient 罩色，顶层天空图（sky 层）只在顶部露头"},
        {"name": "PARALLAX_FAR", "z": -5, "note": "远景树冠带，随相机 0.35 倍位移"},
        {"name": "PARALLAX_NEAR", "z": 5, "note": "顶部木栅栏，随相机 0.7 倍位移（仅横向）"},
        {"name": "WATER", "z": 18, "note": "池塘水体帧动画（地面层挖空透出）"},
        {"name": "FLOOR", "z": 20, "note": "草地 + 土路；池塘处 alpha=0"},
        {"name": "WATER_GLINT", "z": 22, "note": "池面反光（WAVE 上下轻摆）"},
        {"name": "STATIC_FURNITURE", "z": 50, "note": "花圃/长椅/灌木/门户；同层按 z 排序"},
        {"name": "DYNAMIC_FURNITURE", "z": 70, "note": "大树/秋千/灯笼/串灯等可动件"},
        {"name": "ACTOR", "z": 80, "note": "宠物（由渲染器绘制，本文件只占位）"},
        {"name": "EFFECTS", "z": 85, "note": "云影 DRIFT + 蝴蝶 BIRD；天气粒子另由粒子层负责"},
        {"name": "FOREGROUND", "z": 90, "note": "底部草叶/灌木前景遮挡"},
        {"name": "LIGHTING", "z": 100, "note": "非图片层：环境色 + 加色灯光，见 lighting"},
        {"name": "DOM_OVERLAY", "z": 110, "note": "Vue 覆盖层：HUD/热点/气泡"},
    ]
    manifest["layers"] = [
        {
            "id": "sky",
            "layer": "SKY_GRADIENT",
            "z": -10,
            "src": "sky-day.png",
            "x": 0,
            "y": 0,
            "width": SCENE_W,
            "height": 120,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "顶部天空图（四时按 sky.resolve 选图）；树冠带以上露出，其余被远景/地面覆盖",
        },
        {
            "id": "far-treeline",
            "layer": "PARALLAX_FAR",
            "z": -5,
            "src": "far-treeline.png",
            "x": -48,
            "y": -32,
            "width": 480,
            "height": 120,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "PARALLAX",
                "factorX": 1.0,
                "factorY": 1.0,
                "note": "左右各扩 48px、上方扩 32px，视差位移时不露空",
            },
            "description": "远景树冠带（空气透视 + 树篱），相机横移时轻微反向",
        },
        {
            "id": "fence",
            "layer": "PARALLAX_NEAR",
            "z": 5,
            "src": "fence.png",
            "x": -24,
            "y": 50,
            "width": 432,
            "height": 38,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "PARALLAX",
                "factorX": 1.0,
                "factorY": 1.0,
                "note": "只做横向视差，避免栅栏与草地接缝错位",
            },
            "description": "顶部木栅栏（场景上边界），左右各扩 24px",
        },
        {
            "id": "pond-water",
            "layer": "WATER",
            "z": 18,
            "src": "water-pond-1.png",
            "x": 0,
            "y": 0,
            "width": SCENE_W,
            "height": SCENE_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "WATER",
                "frames": 3,
                "periodMs": 1400,
                "assetPattern": "water-pond-{n}.png",
                "note": "涟漪/高光逐帧错位；睡莲固定",
            },
            "description": "池塘水面 3 帧（洞口只在池内，池外透明）",
        },
        {
            "id": "ground",
            "layer": "FLOOR",
            "z": 20,
            "src": "ground.png",
            "x": 0,
            "y": GROUND_TOP,
            "width": SCENE_W,
            "height": SCENE_H - GROUND_TOP,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "草地 + 蜿蜒土路 + 路口碎石；池塘处 alpha=0 让 WATER 透出",
        },
        {
            "id": "shadow-tree",
            "layer": "FLOOR",
            "z": 21,
            "src": "shadow-tree.png",
            "x": 252,
            "y": 140,
            "width": 108,
            "height": 30,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "大树/秋千落影（静态，压在草地上、道具之下）",
        },
        {
            "id": "pond-glint",
            "layer": "WATER_GLINT",
            "z": 22,
            "src": "pond-glint.png",
            "x": 0,
            "y": 0,
            "width": SCENE_W,
            "height": SCENE_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "WAVE",
                "axis": "y",
                "amplitudePx": 1,
                "periodMs": 2800,
                "phase": 0.2,
                "regions": {
                    "band-0": {"x": 40, "y": 128, "width": 112, "height": 10},
                    "band-1": {"x": 40, "y": 144, "width": 112, "height": 10},
                    "band-2": {"x": 40, "y": 160, "width": 112, "height": 10},
                },
                "note": "池面反光带轻微上下摆；区域仅用于局部幅度（整层 ±1px 也可接受）",
            },
            "description": "池塘反光层（水面高光 + 波光）",
        },
        {
            "id": "flowerbed-a",
            "layer": "STATIC_FURNITURE",
            "z": 501,
            "src": "flowerbed-a.png",
            "x": 140,
            "y": 72,
            "width": 120,
            "height": 30,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "花圃 A（上半畦）：木边花坛 + 珊瑚/金/米白花",
        },
        {
            "id": "flowerbed-b",
            "layer": "STATIC_FURNITURE",
            "z": 502,
            "src": "flowerbed-b.png",
            "x": 144,
            "y": 96,
            "width": 112,
            "height": 30,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "花圃 B（下半畦）：玫瑰/米白/蓝花",
        },
        {
            "id": "flowerbed-c",
            "layer": "STATIC_FURNITURE",
            "z": 503,
            "src": "flowerbed-c.png",
            "x": 264,
            "y": 184,
            "width": 80,
            "height": 30,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "右下花畦（x17..21 y12）：蓝/米白/玫瑰",
        },
        {
            "id": "pond-bank",
            "layer": "STATIC_FURNITURE",
            "z": 504,
            "src": "pond-bank.png",
            "x": 26,
            "y": 104,
            "width": 142,
            "height": 100,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "池岸石头/芦苇/苔藓，压住水岸接缝（可动件之下、地面之上）",
        },
        {
            "id": "bench",
            "layer": "STATIC_FURNITURE",
            "z": 505,
            "src": "bench.png",
            "x": 212,
            "y": 142,
            "width": 60,
            "height": 38,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "树前长椅（REST 花园长椅热点 16,9 附近）",
        },
        {
            "id": "bush-near",
            "layer": "STATIC_FURNITURE",
            "z": 506,
            "src": "bush-near.png",
            "x": 100,
            "y": 200,
            "width": 40,
            "height": 28,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "灌木（障碍 7,13）",
        },
        {
            "id": "bush-mid",
            "layer": "STATIC_FURNITURE",
            "z": 507,
            "src": "bush-mid.png",
            "x": 196,
            "y": 216,
            "width": 40,
            "height": 26,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "灌木（障碍 13,14）",
        },
        {
            "id": "bush-right",
            "layer": "STATIC_FURNITURE",
            "z": 508,
            "src": "bush-right.png",
            "x": 310,
            "y": 214,
            "width": 42,
            "height": 26,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "灌木 + 小花（障碍 20,14）",
        },
        {
            "id": "tree-small",
            "layer": "STATIC_FURNITURE",
            "z": 509,
            "src": "tree-small.png",
            "x": 32,
            "y": 178,
            "width": 50,
            "height": 52,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "左下小树（障碍 3,13）",
        },
        {
            "id": "gate-home",
            "layer": "STATIC_FURNITURE",
            "z": 510,
            "src": "gate-home.png",
            "x": -6,
            "y": 124,
            "width": 48,
            "height": 80,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "左侧木门 → HOME（门户 0,10）；门洞内是暖灯小屋",
        },
        {
            "id": "gate-beach",
            "layer": "STATIC_FURNITURE",
            "z": 511,
            "src": "gate-beach.png",
            "x": 340,
            "y": 120,
            "width": 48,
            "height": 82,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "右侧栅栏缺口 → BEACH（门户 23,10）；门洞内看到海",
        },
        {
            "id": "tree",
            "layer": "DYNAMIC_FURNITURE",
            "z": 701,
            "src": "tree.png",
            "x": 248,
            "y": 22,
            "width": 128,
            "height": 148,
            "anchor": "bottom-center",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "SWAY",
                "axis": "x",
                "amplitudePx": 1,
                "periodMs": 4800,
                "phase": 0.12,
                "regions": {
                    "canopy": {"x": 0, "y": 0, "width": 128, "height": 104},
                    "trunk": {"x": 46, "y": 104, "width": 36, "height": 44},
                },
                "note": "树冠主导摆动；树干区域幅度按 0.3 衰减（渲染器若不支持区域，整层 ±1px 也可）",
            },
            "description": "右侧大树（障碍 18..20 × 8..9）；树干+分层树冠；SWAY 树摇",
        },
        {
            "id": "swing",
            "layer": "DYNAMIC_FURNITURE",
            "z": 702,
            "src": "swing.png",
            "x": 258,
            "y": 94,
            "width": 60,
            "height": 68,
            "anchor": "top-center",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "SWAY",
                "axis": "x",
                "amplitudePx": 3,
                "periodMs": 3000,
                "phase": 0.35,
                "regions": {"seat": {"x": 0, "y": 20, "width": 60, "height": 48}},
                "note": "秋千座在树枝下摆动；M3 再挂交互点",
            },
            "description": "大树下的秋千（用户点名装置）；挂枝+绳+木座单独出图",
        },
        {
            "id": "lantern-a",
            "layer": "DYNAMIC_FURNITURE",
            "z": 703,
            "src": "lantern-a.png",
            "x": 20,
            "y": 156,
            "width": 22,
            "height": 52,
            "anchor": "bottom-center",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "FLOAT",
                "axis": "y",
                "amplitudePx": 1,
                "periodMs": 2600,
                "phase": 0.0,
                "note": "灯头轻微呼吸浮动；暖光由 lighting 灯笼 A 加色",
            },
            "description": "左侧灯笼（家门口，靠近池塘）",
        },
        {
            "id": "lantern-b",
            "layer": "DYNAMIC_FURNITURE",
            "z": 704,
            "src": "lantern-b.png",
            "x": 176,
            "y": 148,
            "width": 22,
            "height": 52,
            "anchor": "bottom-center",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "FLOAT",
                "axis": "y",
                "amplitudePx": 1,
                "periodMs": 2900,
                "phase": 0.4,
                "note": "与 A 错开相位，避免同步呼吸",
            },
            "description": "花圃前灯笼",
        },
        {
            "id": "string-lights",
            "layer": "DYNAMIC_FURNITURE",
            "z": 705,
            "src": "string-lights.png",
            "x": 6,
            "y": 46,
            "width": 310,
            "height": 34,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "opacityByMode": {"day": 0.55, "dusk": 0.85, "night": 1.0, "rain": 1.0},
            "animation": {
                "type": "TWINKLE",
                "periodMs": 2400,
                "amplitude": 0.22,
                "phase": 0.0,
                "note": "灯泡本体乳白，点亮靠 lighting.stringLights 的加色光斑",
            },
            "description": "树冠-门柱之间的花园串灯（12 颗，含薄荷冷暖交替）",
        },
        {
            "id": "cloud-shadow",
            "layer": "EFFECTS",
            "z": 84,
            "src": "cloud-shadow.png",
            "x": 0,
            "y": 0,
            "width": SCENE_W,
            "height": SCENE_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "DRIFT",
                "axis": "x",
                "speedPxPerSec": 6,
                "spanPx": 460,
                "note": "云影横移循环；spanPx 处回卷",
            },
            "description": "云影（半透明暗斑），晴/多云时缓慢横移",
        },
        {
            "id": "butterflies",
            "layer": "EFFECTS",
            "z": 86,
            "src": "butterfly-1.png",
            "x": 40,
            "y": 40,
            "width": 9,
            "height": 7,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "BIRD",
                "bounds": {"x": 44, "y": 46, "width": 300, "height": 104},
                "periodMs": 24000,
                "count": 2,
                "seed": 5,
                "assetPattern": "butterfly-{n}.png",
                "note": "白天蝴蝶；路径确定性（core/animations.birdPath），两端出入场",
            },
            "description": "花园蝴蝶 ×2（拍翅帧 2 张）",
        },
        {
            "id": "foreground",
            "layer": "FOREGROUND",
            "z": 90,
            "src": "foreground.png",
            "x": 0,
            "y": 0,
            "width": SCENE_W,
            "height": SCENE_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "底部草叶 + 下角灌木剪影（只压边缘）",
        },
    ]
    manifest["sky"] = {
        "assets": {
            "day": {
                "src": "sky-day.png",
                "phase": ["DAWN", "DAY"],
                "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                "description": "暖白天空 + 淡云 + 太阳光晕",
            },
            "dusk": {
                "src": "sky-dusk.png",
                "phase": ["DUSK"],
                "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                "description": "紫橙晚霞 + 低日 + 暖云带",
            },
            "night": {
                "src": "sky-night.png",
                "phase": ["NIGHT"],
                "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                "description": "深蓝夜空 + 月亮 + 星点",
            },
            "rain": {
                "src": "sky-rain.png",
                "phase": ["DAWN", "DAY", "DUSK", "NIGHT"],
                "weather": ["RAIN", "SNOW", "METEOR"],
                "description": "阴雨云层 + 雨幕；METEOR 由 EFFECTS 流星粒子叠加",
            },
        },
        "resolve": [
            {
                "id": "rain",
                "when": {"weather": ["RAIN", "SNOW", "METEOR"], "phases": ["DAWN", "DAY", "DUSK", "NIGHT"]},
                "asset": "sky-rain.png",
                "priority": 100,
                "note": "雨雪共用阴雨天空；METEOR 优先夜晚星空还是阴雨？户外流星按方向稿只在晴夜，由粒子层决定，天空图先按阴雨兜底",
            },
            {
                "id": "night",
                "when": {"weather": ["CLEAR", "CLOUDY", "WIND", "FOG"], "phases": ["NIGHT"]},
                "asset": "sky-night.png",
                "priority": 60,
            },
            {
                "id": "dusk",
                "when": {"weather": ["CLEAR", "CLOUDY", "WIND", "FOG"], "phases": ["DUSK"]},
                "asset": "sky-dusk.png",
                "priority": 40,
            },
            {
                "id": "day",
                "when": {"weather": ["CLEAR", "CLOUDY", "WIND", "FOG"], "phases": ["DAWN", "DAY"]},
                "asset": "sky-day.png",
                "priority": 10,
                "note": "默认兜底；DAWN 复用 day 图由 ambient 暖化",
            },
        ],
        "fallback": "sky-night.png",
        "byMode": {"day": "sky-day.png", "dusk": "sky-dusk.png", "night": "sky-night.png", "rain": "sky-rain.png"},
        "note": "sky 层是顶部天空图（四时换图不重建图层）；户外天空由 lighting.ambient 做整屏环境色",
    }
    manifest["parallax"] = {
        "reference": "camera",
        "layers": [
            {"id": "far-treeline", "factorX": 1.0, "factorY": 1.0},
            {"id": "fence", "factorX": 1.0, "factorY": 1.0},
        ],
        "stillFactor": 0,
        "note": "prefers-reduced-motion 时 stillFactor=0（不位移）",
    }
    manifest["water"] = {
        "frames": 3,
        "periodMs": 1400,
        "glint": {"periodMs": 2600, "amplitude": 0.25, "phase": 0.2},
        "shore": {
            "x": POND["cx"] - POND["rx"],
            "y": POND["cy"] - POND["ry"],
            "width": POND["rx"] * 2,
            "height": POND["ry"] * 2,
        },
        "note": "M2 只做视觉水波/反光；鱼/荷叶交互 M3",
    }
    manifest["lighting"] = {
        "model": "additive",
        "composite": "ambient 先整屏罩色(over)，灯光用加色(add)叠在 LIGHTING 层",
        "previewTimeMs": PREVIEW_TIME_MS,
        "ambient": {
            "day": {"color": "#ffe3b8", "alpha": 0.07, "note": "午后暖光"},
            "dusk": {"color": "#ff9a66", "alpha": 0.16, "note": "黄昏橙金，压低冷色"},
            "night": {"color": "#14203a", "alpha": 0.46, "note": "夜蓝罩色，靠灯笼/月光提亮"},
            "rain": {"color": "#7d97ab", "alpha": 0.24, "note": "雨天冷灰，降低饱和"},
        },
        "vignette": {
            "day": {"color": "#2a211b", "alpha": 0.07},
            "dusk": {"color": "#2a1c26", "alpha": 0.15},
            "night": {"color": "#0b1220", "alpha": 0.3},
            "rain": {"color": "#1d2a33", "alpha": 0.2},
        },
        "lights": [
            {
                "id": "lantern-a",
                "kind": "POINT",
                "x": 30,
                "y": 174,
                "radius": 86,
                "color": {"day": "#f2c14e", "dusk": "#f2c14e", "night": "#ffd27a", "rain": "#ffd27a"},
                "intensity": {"day": 0.05, "dusk": 0.62, "night": 1.0, "rain": 0.8},
                "flicker": {"type": "breath", "periodMs": 3200, "amplitude": 0.06, "phase": 0.0},
                "note": "左灯笼（家门口），17:00 后开灯",
            },
            {
                "id": "lantern-b",
                "kind": "POINT",
                "x": 186,
                "y": 166,
                "radius": 82,
                "color": {"day": "#f2c14e", "dusk": "#f2c14e", "night": "#ffd27a", "rain": "#ffd27a"},
                "intensity": {"day": 0.04, "dusk": 0.58, "night": 0.95, "rain": 0.76},
                "flicker": {"type": "breath", "periodMs": 2900, "amplitude": 0.07, "phase": 0.35},
                "note": "花圃前灯笼，与 A 错开相位",
            },
            {
                "id": "moonbath",
                "kind": "AREA",
                "x": 0,
                "y": 0,
                "width": SCENE_W,
                "height": 120,
                "radius": 220,
                "color": {"day": "#9fb4d8", "dusk": "#9fb4d8", "night": "#9fb4d8", "rain": "#9fb4d8"},
                "intensity": {"day": 0.0, "dusk": 0.03, "night": 0.16, "rain": 0.0},
                "flicker": None,
                "note": "夜间顶部月光/环境提亮，避免上半屏死黑",
            },
        ],
        "stringLights": {
            "asset": "string-lights.png",
            "layer": "DYNAMIC_FURNITURE",
            "wireColor": "#2a211b",
            "curve": "sine",
            "bulbs": bulbs,
            "flickerCurve": "1 + amplitude * sin(2π * (t / periodMs + phase))",
            "note": "灯泡不单独出图：加色光斑 + PNG 里的乳白灯珠合成为“点亮”",
        },
        "contactShadow": {
            "color": "#1a120e",
            "alpha": 0.26,
            "heightRatio": 0.22,
            "widthScale": 1.0,
            "offsetY": -2,
            "note": "户外道具落影；大树/长椅等静态影子已烘焙进 shadow-tree/道具图",
        },
    }
    manifest["logic"] = {
        "entry": {"x": 1, "y": 10},
        "portals": [
            {
                "scene": "HOME",
                "x": 0,
                "y": 10,
                "gate": "gate-home",
                "label": "回小屋",
                "note": "左侧木门；与 WorldLayouts GARDEN portal HOME(0,10) 对齐",
            },
            {
                "scene": "BEACH",
                "x": 23,
                "y": 10,
                "gate": "gate-beach",
                "label": "去海边",
                "note": "右侧栅栏缺口；与 WorldLayouts GARDEN portal BEACH(23,10) 对齐",
            },
        ],
        "hotspots": [
            {"type": "LOOK_PLANTS", "name": "花圃", "x": 12, "y": 8},
            {"type": "READ", "name": "树荫下读书", "x": 17, "y": 9},
            {"type": "STARGAZE", "name": "抬头看星星", "x": 15, "y": 12},
            {"type": "REST", "name": "花园长椅", "x": 16, "y": 9},
        ],
        "obstacles": [
            {"kind": "pond", "x": 3, "y": 8, "width": 6, "height": 3},
            {"kind": "tree", "x": 18, "y": 8, "width": 3, "height": 2},
            {"kind": "flowerbed", "x": 9, "y": 5, "width": 7, "height": 3},
            {"kind": "flowerbed", "x": 17, "y": 12, "width": 5, "height": 1},
            {"kind": "bush", "x": 3, "y": 13, "width": 1, "height": 1},
            {"kind": "bush", "x": 7, "y": 13, "width": 1, "height": 1},
            {"kind": "bush", "x": 13, "y": 14, "width": 1, "height": 1},
            {"kind": "bush", "x": 20, "y": 14, "width": 1, "height": 1},
        ],
        "note": "逻辑格由服务端 WorldLayouts 权威；本段只做视觉提示与 e2e 锚点（坐标 = 逻辑格左上）",
    }
    manifest["preview"] = {
        "weatherPreview": "fireflies",
        "timeMs": PREVIEW_TIME_MS,
        "dir": PREVIEW_DIR.replace("\\", "/"),
        "scale": PREVIEW_SCALE,
        "files": [f"garden-{mode}.png" for mode in MODES],
        "note": "预览 = layers.json 合成 + 灯光 + 天气近似粒子；游戏内粒子由 sceneFx 渲染",
    }
    return manifest


# --------------------------------------------------------------------------- 构建 / 主流程


def build_images() -> dict[str, Image.Image]:
    images: dict[str, Image.Image] = {}
    for mode in MODES:
        images[f"sky-{mode}.png"] = build_sky(mode).flatten()
    images["far-treeline.png"] = build_far_treeline().flatten()
    images["fence.png"] = build_fence().flatten()
    for frame in range(1, 4):
        images[f"water-pond-{frame}.png"] = build_pond_water(frame - 1).flatten()
    images["ground.png"] = build_ground().flatten()
    images["shadow-tree.png"] = build_shadow_tree().flatten()
    images["pond-glint.png"] = build_pond_glint().flatten()
    images["pond-bank.png"] = build_pond_bank().flatten()
    for index in range(3):
        images[f"flowerbed-{'abc'[index]}.png"] = build_flowerbed(index).flatten()
    images["bench.png"] = _build_bench()
    images["bush-near.png"] = _build_bush("near")
    images["bush-mid.png"] = _build_bush("mid")
    images["bush-right.png"] = _build_bush("right")
    images["tree-small.png"] = _build_small_tree()
    images["gate-home.png"] = build_gate_home().flatten()
    images["gate-beach.png"] = build_gate_beach().flatten()
    images["tree.png"] = build_big_tree().flatten()
    images["swing.png"] = build_swing().flatten()
    images["lantern-a.png"] = build_lantern(0).flatten()
    images["lantern-b.png"] = build_lantern(1).flatten()
    images["string-lights.png"] = build_string_lights().flatten()
    images["cloud-shadow.png"] = build_cloud_shadow().flatten()
    for variant in range(1, 3):
        images[f"butterfly-{variant}.png"] = build_butterfly(variant - 1).flatten()
    images["foreground.png"] = build_foreground().flatten()
    return images


def _build_bench() -> Image.Image:
    cv = new_layer((212, 142, 60, 38))
    bench(cv, BENCH["x"], BENCH["y"], BENCH["w"], SEEDS["props"] + 3)
    return cv.flatten()


def _build_bush(which: str) -> Image.Image:
    if which == "near":
        box, cx, cy, rx, ry = (100, 200, 40, 28), 120, 220, 17, 12
        berry = P["rose"]
    elif which == "mid":
        box, cx, cy, rx, ry = (196, 216, 40, 26), 216, 234, 16, 11
        berry = None
    else:
        box, cx, cy, rx, ry = (310, 214, 42, 26), 331, 232, 17, 11
        berry = P["cream_hi"]
    cv = new_layer(box)
    rng = random.Random(SEEDS["props"] + 10 + len(which))
    # 落影
    cv.oellipse(cx - rx - 2, cy + ry - 5, rx * 2 + 4, 7, P["leaf_deep"], 100)
    bush(cv, cx, cy, rx, ry, SEEDS["props"] + 20 + len(which), berry=berry)
    # 底部几株小花
    for _ in range(3):
        flower_cluster(
            cv,
            cx + rng.randint(-rx + 3, rx - 3),
            cy + ry + 1,
            rng.randrange(9999),
            [P["cream_hi"], P["rose"], P["gold"]],
            scale=1,
            stem_h=2,
        )
    return cv.flatten()


def _build_small_tree() -> Image.Image:
    box = (32, 178, 50, 52)
    cv = new_layer(box)
    rng = random.Random(SEEDS["props"] + 31)
    cx, base_y = 56, 224
    cv.oellipse(cx - 20, base_y - 4, 40, 9, P["leaf_deep"], 110)
    # 树干
    cv.rect(cx - 3, base_y - 18, 6, 18, P["ink"])
    cv.rect(cx - 2, base_y - 18, 4, 18, P["wood"])
    cv.rect(cx - 2, base_y - 18, 1, 18, P["wood_light"])
    cv.rect(cx + 1, base_y - 18, 1, 18, P["wood_dark"])
    # 树干基部
    cv.hline(cx - 4, base_y - 1, 8, P["wood_deep"])
    # 树冠
    canopy(cv, cx, base_y - 30, 20, 15, SEEDS["props"] + 32)
    for _ in range(4):
        flower_cluster(cv, cx + rng.randint(-16, 16), base_y - 2, rng.randrange(9999), [P["coral"], P["gold"]], 1, 2)
    return cv.flatten()


def build_previews(manifest: dict) -> list[tuple[Image.Image, str, str]]:
    os.makedirs(os.path.join(oc.ROOT, PREVIEW_DIR), exist_ok=True)
    entries = []
    titles = {
        "day": ("GARDEN · 晴日", "暖光 / 树影 / 远山树冠带视差"),
        "dusk": ("GARDEN · 黄昏", "橙金罩色 / 灯笼提前亮 / 池塘波光"),
        "night": ("GARDEN · 夜晚", "月亮+星 / 串灯 / 灯笼暖光 / 萤火"),
        "rain": ("GARDEN · 雨天", "冷灰罩色 / 雨丝 / 湿地反光 / 灯笼更亮"),
    }
    for mode in MODES:
        scene = oc.compose_scene(SCENE_DIR, manifest, mode, PREVIEW_TIME_MS)
        path = oc.out_path(PREVIEW_DIR, f"garden-{mode}.png")
        title, subtitle = titles[mode]
        save_preview(scene, path, f"{title}  ·  24×16 / 384×256 vpx", subtitle)
        entries.append((scene, title, subtitle))
        print(f"  garden-{mode}.png  {PREVIEW_SCALE * SCENE_W}x{PREVIEW_SCALE * SCENE_H + 62}")
    return entries


def main() -> None:
    print("== GARDEN 图层 ==")
    images = build_images()
    sizes = oc.save_all(SCENE_DIR, images)
    for name, (w, h) in sorted(sizes.items()):
        print(f"  {name:24s} {w:>3}x{h:<3}")
    manifest = build_manifest()
    oc.write_json(oc.out_path(SCENE_DIR, "layers.json"), manifest)
    print(f"  layers.json            {len(manifest['layers'])} 个图片图层 / {len(manifest['lighting']['lights'])} 盏灯")

    problems = oc.check_scene(SCENE_DIR, manifest, sizes)
    if problems:
        print("== 校验失败 ==")
        for item in problems:
            print("  !", item)
        raise SystemExit(1)
    print("== 校验通过 ==")

    print("== 四时预览 ==")
    build_previews(manifest)
    print("== 输出 hash（重复运行应完全一致）==")
    oc.print_hashes(SCENE_DIR)
    print("完成：", os.path.join(oc.ROOT, SCENE_DIR))


if __name__ == "__main__":
    main()
