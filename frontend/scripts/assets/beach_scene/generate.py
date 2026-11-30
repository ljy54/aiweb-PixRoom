"""M2 海边（BEACH）正式像素素材生成器（384×256 vpx，S=1）。

一次运行从零产出：

  1. frontend/public/scene/beach/*.png   分层素材（天空/远海视差/帆船/水体/浪线/湿沙/干沙/栈桥/礁石/贝壳/长椅/门户/海鸥/前景）
  2. frontend/public/scene/beach/layers.json  图层契约 v2（相机/视差/水体/灯光/逻辑）
  3. docs/assets/2026-11-06-m2-final/beach-{day,dusk,night,rain}.png
     四时合成预览（4x nearest，1536×1024 + 标题条）

构图按已确认方向稿（docs/archive/scene-engine/2026-11-06-m2-outdoor-directions.md）：
顶部海平线 + 远海（视差）；近海 3 帧水体 + 浪线；湿沙反光带；干沙 + 沙丘波纹；
右侧木栈桥伸进海里（栈桥灯夜里亮）；左侧礁石群 + 归途木门（→ GARDEN）；
中下漂木长椅、贝壳/海星/螃蟹、沙滩草；海鸥 2 只低空盘旋。

后端权威坐标（24×16 逻辑格，视觉 = 格 × 16 vpx）：
  entry (1,10)；portal GARDEN (0,10)；海面不可走 rows 0..5（0..96px）；
  栈桥 x19..20 × y6..9（视觉 x≈304..336, y≈22..160）；左礁石 x0..2 × y12..14（x0..48, y192..240）。
  热点：WATCH_WAVES (10,6) / COLLECT_SHELL (15,10) / REST (9,12)。

运行（仓库根目录，可重复运行，输出逐字节一致）：
  python frontend/scripts/assets/beach_scene/generate.py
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
    MODES,
    P,
    PREVIEW_DIR,
    PREVIEW_SCALE,
    PREVIEW_TIME_MS,
    SCENE_H,
    SCENE_W,
    Canvas,
    cloud_puff,
    cloud_shadow,
    dither_rect,
    driftwood_bench,
    mix,
    moon_disc,
    new_layer,
    path_ribbon,
    rocks_cluster,
    sand_field,
    save_preview,
    shade,
    shell_scatter,
    sky_gradient,
    speckle,
    star_field,
    sun_disc,
)

SCENE_DIR = os.path.join("frontend", "public", "scene", "beach")
SCENE_CODE = "BEACH"
SEEDS = {
    "sky": 2026110621,
    "far_sea": 2026110622,
    "sailboat": 2026110623,
    "sea": 2026110624,
    "foam": 2026110625,
    "wet": 2026110626,
    "ground": 2026110627,
    "pier": 2026110628,
    "rocks": 2026110629,
    "shells": 2026110630,
    "props": 2026110631,
    "gate": 2026110632,
    "grass": 2026110633,
    "lights": 2026110634,
    "effects": 2026110635,
    "gull": 2026110636,
}

# --------------------------------------------------------------------------- 构图常量
# 视觉分层（世界 vpx）：0..22 天空带 / 22..42 远海视差带 / 42..96 近海水体 /
# 88..128 湿沙 / 112..256 干沙 / 184..256 前景草
SKY_H = 22
HORIZON_Y = 22
FAR_SEA_BOX = (-48, 14, 480, 32)  # 上方透明留给天空，左右各扩 48 供横向视差
SAIL_BOX = (188, 16, 50, 30)  # PARALLAX_NEAR：帆船 + 近处白浪
SEA_BOX = (0, 42, 384, 54)
FOAM_BOX = (0, 78, 384, 34)
WET_BOX = (0, 86, 384, 42)
GROUND_BOX = (0, 112, 384, 144)
PIER_BOX = (296, 16, 52, 152)
LAMP_BOX = (324, 114, 26, 54)
ROCKS_BOX = (0, 180, 58, 68)
SHELLS_BOX = (108, 120, 224, 96)
STARFISH_BOX = (210, 136, 28, 24)
CRAB_BOX = (252, 146, 28, 22)
BENCH_BOX = (114, 192, 68, 36)
GATE_BOX = (-6, 136, 54, 64)

WATERLINE = 92  # 水线基准（后端 rows 0..5 不可走 = 0..96px）
GULL_W, GULL_H = 15, 10

# 淡色沙路：从左侧归途门 → 沙滩中部 → 右侧栈桥桥台
PALE_PATH = ((0, 172), (60, 180), (140, 186), (232, 180), (300, 166), (340, 160))

# 栈桥护栏/桥面用到的几个固定桩位
PIER_CX = 320
PIER_TOP = 22
PIER_BOTTOM = 160


def waterline_y(x: int) -> int:
    """岸线曲线：多次正弦叠加，宽度方向轻微起伏（避免平直接缝）。"""
    return WATERLINE + int(
        round(
            2.4 * math.sin(x * 0.024 + 0.6)
            + 1.5 * math.sin(x * 0.083 + 2.2)
            + 0.7 * math.sin(x * 0.18 + 0.9)
        )
    )


# --------------------------------------------------------------------------- 天空（四时，整屏环境基底）
def build_sky(mode: str) -> Canvas:
    """整屏天空/环境基底：顶部 SKY_H 行是真正的天空，下面为兜底环境渐变（会被海/沙覆盖）。"""
    cv = Canvas(SCENE_W, SCENE_H)
    seed = SEEDS["sky"] + MODES.index(mode) * 31
    rng = random.Random(seed)
    stops = {
        "day": (("#bcd9d4", 0.0), ("#d5e7d6", 0.42), ("#edf0d6", 0.74), ("#f7e9c4", 1.0)),
        "dusk": (
            ("#6e5f7e", 0.0),
            ("#a9777f", 0.28),
            ("#dd9670", 0.58),
            ("#f6bd82", 0.86),
            ("#ffd9a0", 1.0),
        ),
        "night": (("#080f20", 0.0), ("#101a34", 0.45), ("#1c2b45", 0.8), ("#2b3d5a", 1.0)),
        "rain": (("#5b6d70", 0.0), ("#6b7f80", 0.4), ("#7e918f", 0.74), ("#8ea19b", 1.0)),
    }[mode]
    sky_gradient(cv, SCENE_W, SKY_H, stops, seed)

    # 地平线以下：低对比环境基底（正常被远海/近海/湿沙/干沙逐层盖住，只做兜底与过渡）
    horizon = {"day": "#e2ead3", "dusk": "#ffcf9a", "night": "#22314f", "rain": "#8b9c9a"}[mode]
    sea_tone = {"day": "#4f8a8c", "dusk": "#6a5a72", "night": "#101c33", "rain": "#5d7476"}[mode]
    sand_tone = {"day": "#c3a97a", "dusk": "#b08b66", "night": "#2a2c3c", "rain": "#8c8474"}[mode]
    for y in range(SKY_H, SCENE_H):
        t = (y - SKY_H) / (SCENE_H - SKY_H)
        if t < 0.18:
            col = mix(horizon, sea_tone, t / 0.18)
        elif t < 0.34:
            col = mix(sea_tone, mix(sea_tone, sand_tone, 0.5), (t - 0.18) / 0.16)
        else:
            col = mix(mix(sea_tone, sand_tone, 0.5), sand_tone, (t - 0.34) / 0.66)
        cv.hline(0, y, SCENE_W, col)

    # -- 天空细节（只画在 0..SKY_H）----------------------------------------
    if mode == "day":
        sun_disc(cv, 92, 11, 5)
        cloud_puff(cv, 236, 8, 0.34, seed + 1)
        cloud_puff(cv, 322, 14, 0.24, seed + 2)
        cloud_puff(cv, 152, 16, 0.18, seed + 3)
        # 海面反光（阳光柱）：在天带下缘铺一层暖光
        for i in range(4):
            cv.ohline(60 - i * 8, SKY_H - 4 + i, 120 + i * 16, P["gold_hi"], 26)
    elif mode == "dusk":
        sun_disc(cv, 248, 18, 6, core=P["gold_hi"], halo=P["coral"], alpha=84)
        cloud_puff(
            cv,
            152,
            12,
            0.32,
            seed + 1,
            color=mix(P["coral"], P["gold_hi"], 0.55),
            shadow=mix(P["coral_deep"], P["purple"], 0.35),
        )
        cloud_puff(
            cv,
            318,
            9,
            0.26,
            seed + 2,
            color=mix(P["coral"], P["cream"], 0.45),
            shadow=mix(P["purple"], P["coral_deep"], 0.5),
        )
        # 晚霞横带
        for i in range(3):
            cv.ohline(20 + i * 14, 10 + i * 3, 330 - i * 60, P["gold_hi"], 34 - i * 8)
    elif mode == "night":
        star_field(cv, 0, 0, SCENE_W, SKY_H - 2, seed + 3, 32)
        moon_disc(cv, 192, 10, 5)
        for _ in range(5):
            cx = rng.randrange(10, SCENE_W - 10)
            cy = rng.randrange(14, SKY_H - 1)
            cv.oellipse(cx - 24, cy - 3, 52, 7, P["night_mid"], 80)
    else:  # rain
        for i in range(9):
            cx = rng.randrange(-20, SCENE_W + 20)
            cy = rng.randrange(3, SKY_H - 2)
            rw = rng.randint(38, 92)
            rh = rng.randint(9, 16)
            cv.oellipse(
                cx - rw // 2,
                cy - rh // 2,
                rw,
                rh,
                mix(P["sky_rain"], P["night_mid"], rng.uniform(0.15, 0.45)),
                170,
            )
        for i in range(4):
            cv.ohline(0, SKY_H - 4 + i, SCENE_W, mix(P["sky_rain"], P["night"], 0.5), 80 - i * 14)
        for _ in range(24):
            x = rng.randrange(0, SCENE_W)
            y = rng.randrange(0, SKY_H - 2)
            cv.ovline(x, y, rng.randint(3, 6), P["water_foam"], 70)

    # 海平线余晖（压在天空细节上，与远海雾带衔接）
    glow = {"day": "#fff2cf", "dusk": "#ffd9a0", "night": "#9fb4d8", "rain": "#c2cfc9"}[mode]
    for i in range(4):
        cv.ohline(0, HORIZON_Y - 5 + i, SCENE_W, glow, 34 + i * 14)
    return cv


# --------------------------------------------------------------------------- 远海（视差 0.35）
def build_far_sea() -> Canvas:
    """远海：雾带 -> 海平线亮带 -> 远海渐变 + 远浪细纹 + 远处小帆船剪影。"""
    x0, y0, w, h = FAR_SEA_BOX
    cv = new_layer(FAR_SEA_BOX)
    rng = random.Random(SEEDS["far_sea"])
    pale = mix(P["sea_hi"], P["cream"], 0.35)
    # 空气雾（上缘透明 -> 海平线雾带）
    for i, y in enumerate(range(y0, 20)):
        t = (i + 1) / max(1, 20 - y0)
        cv.ohline(x0, y, w, mix(pale, P["cream"], 0.3), int(60 * t))
    # 海平线亮带
    cv.hline(x0, 20, w, mix(pale, P["cream"], 0.45), 210)
    cv.hline(x0, 21, w, mix(pale, P["sea_light"], 0.4), 180)
    cv.hline(x0, 22, w, P["sea_mid"])
    # 远海渐变（22 -> 46，下半段会被近海水体覆盖）
    for i, y in enumerate(range(22, 46)):
        t = i / 23
        cv.hline(x0, y, w, mix(mix(P["sea_mid"], P["sea_light"], 0.55), P["sea"], t * 0.75))
    # 远浪细纹
    for band in range(6):
        yb = 23 + band * 4
        xx = x0
        while xx < x0 + w:
            seg = rng.randint(5, 22)
            cv.ohline(xx, yb + rng.randint(0, 1), seg, P["sea_hi"], rng.randint(50, 130))
            xx += seg + rng.randint(5, 18)
    # 远处小帆船剪影（6px）
    cv.poly([(120, 30), (120, 24), (127, 30)], mix(P["cream_hi"], P["cream_dim"], 0.2))
    cv.hline(116, 30, 15, P["sea_deep"])
    cv.px(120, 23, P["coral"])
    # 底部与近海同色（被 WATER 覆盖）
    for y in range(40, 46):
        cv.hline(x0, y, w, P["sea"])
    return cv


# --------------------------------------------------------------------------- 帆船（视差 0.7）
def build_sailboat() -> Canvas:
    """近处帆船：船体 + 主帆/前帆 + 桅顶小旗 + 尾迹；只在海平线带内可见。"""
    cv = new_layer(SAIL_BOX)
    rng = random.Random(SEEDS["sailboat"])
    ink = P["ink"]
    mast_x = 206
    deck_y = 38
    # 桅杆
    cv.vline(mast_x, 25, 14, ink)
    cv.vline(mast_x + 1, 26, 12, P["wood_dark"])
    # 主帆（右侧三角，先描边后填色）
    cv.poly([(mast_x, 26), (mast_x, 38), (mast_x + 14, 38)], ink)
    cv.poly([(mast_x + 1, 27), (mast_x + 1, 37), (mast_x + 12, 37)], P["cream_hi"])
    cv.poly([(mast_x + 2, 30), (mast_x + 2, 37), (mast_x + 9, 37)], P["cream"])
    # 前帆（左侧小三角）
    cv.poly([(mast_x - 1, 30), (mast_x - 1, 37), (mast_x - 8, 37)], ink)
    cv.poly([(mast_x - 2, 31), (mast_x - 2, 36), (mast_x - 7, 36)], P["cream_dim"])
    # 船体
    cv.poly([(194, 38), (226, 38), (222, 42), (198, 42)], ink)
    cv.poly([(196, 39), (224, 39), (221, 41), (199, 41)], P["wood_dark"])
    cv.hline(198, 39, 24, P["wood_light"])
    cv.hline(200, 40, 18, P["wood"])
    # 桅顶小旗
    cv.px(mast_x, 24, P["coral"])
    cv.hline(mast_x + 1, 24, 3, P["coral_deep"])
    # 尾迹/近处白浪
    for i in range(6):
        cv.opx(228 + i * 3, 41 + (i & 1), P["water_foam"], 90 - i * 10)
    cv.ohline(180, 40, 12, P["water_foam"], 70)
    cv.ohline(236, 38, 9, P["water_foam"], 60)
    _ = rng  # 帆船为手绘固定形状，保留种子便于后续微调
    return cv


# --------------------------------------------------------------------------- 近海水体（3 帧）
def build_sea(frame: int) -> Canvas:
    """近海 3 帧：深度渐变 + 长浪脊 + 白浪高光点 + 近岸浅水透沙；帧间错位形成波动。"""
    x0, y0, w, h = SEA_BOX
    cv = new_layer(SEA_BOX)
    rng = random.Random(SEEDS["sea"] + frame * 97)
    top_col = mix(P["sea_mid"], P["sea_light"], 0.35)
    shore_col = mix(P["sea_light"], P["sand"], 0.32)
    for i, y in enumerate(range(y0, y0 + h)):
        t = i / (h - 1)
        if t < 0.30:
            col = mix(top_col, P["sea"], t / 0.30)
        elif t < 0.62:
            col = mix(P["sea"], P["water_mid"], (t - 0.30) / 0.32)
        else:
            col = mix(P["water_mid"], shore_col, (t - 0.62) / 0.38)
        cv.hline(x0, y, w, col)
    # 顶部 2 行跨帧固定（与远海相接，避免接缝闪烁）
    for y in (y0, y0 + 1):
        cv.hline(x0, y, w, mix(top_col, P["sea"], 0.25))
    # 长浪脊：3 帧相位不同
    for band in range(6):
        yb = y0 + 5 + band * 8
        phase = frame * 0.9 + band * 0.7
        for x in range(x0, x0 + w):
            yy = yb + int(
                round(2.0 * math.sin(x * 0.05 + phase) + 0.9 * math.sin(x * 0.13 + phase * 1.7))
            )
            if rng.random() < 0.32:
                cv.px(x, yy, mix(P["water_mid"], P["sea_hi"], 0.42))
            if rng.random() < 0.08:
                cv.opx(x, yy - 1, mix(P["sea_light"], P["cream"], 0.35), 150)
    # 白浪高光点（逐帧错位 -> 闪烁）
    for _ in range(56):
        cx = x0 + rng.randrange(w)
        cy = y0 + 6 + rng.randrange(h - 16)
        if rng.random() < 0.5:
            cv.opx(cx, cy, mix(P["sea_hi"], P["cream"], 0.45), 180)
        else:
            cv.ohline(cx, cy, rng.randint(2, 5), mix(P["sea_hi"], P["cream"], 0.25), 130)
    # 近岸浅水：透出沙色，越靠下越亮
    for i, y in enumerate(range(y0 + h - 12, y0 + h)):
        t = (y - (y0 + h - 12)) / 11
        col = mix(P["water_mid"], mix(P["water_light"], P["sand"], 0.35), 0.35 + 0.5 * t)
        cv.ohline(x0, y, w, col, 120)
    # 两三条横向涌浪（拉开节奏）
    for i, yb in enumerate((y0 + 13, y0 + 31, y0 + 44)):
        phase = frame * 1.3 + i
        for x in range(x0, x0 + w):
            yy = yb + int(round(1.6 * math.sin(x * 0.033 + phase)))
            if (x + i * 7) % 5 < 3:
                cv.opx(x, yy, P["sea_hi"], 120)
    return cv


# --------------------------------------------------------------------------- 浪线 / 泡沫（WAVE）
def build_shore_foam() -> Canvas:
    """岸线浪花：主泡沫线 + 外侧第二道浪 + 湿沙上的残沫（WAVE 上下轻摆 1px）。"""
    x0, y0, w, h = FOAM_BOX
    cv = new_layer(FOAM_BOX)
    rng = random.Random(SEEDS["foam"])
    # 外侧第二道浪（较淡，断续）
    for x in range(x0, x0 + w):
        y2 = waterline_y(x) - 7 + int(round(1.6 * math.sin(x * 0.045 + 2.0)))
        if (x + 3) % 11 < 6:
            cv.opx(x, y2, P["water_foam"], 78)
            cv.opx(x, y2 - 1, P["sea_hi"], 60)
    # 主泡沫线：亮奶油色 1px + 上下柔边
    for x in range(x0, x0 + w):
        y = waterline_y(x)
        cv.opx(x, y - 1, P["water_foam"], 92)
        cv.px(x, y, P["cream_hi"] if (x // 5) % 3 else P["water_foam"])
        cv.px(x, y + 1, P["water_foam"])
        cv.opx(x, y + 2, P["water_foam"], 132)
        cv.opx(x, y + 3, P["water_foam"], 70)
        if x % 17 < 3:
            cv.px(x, y - 1, P["water_foam"])
    # 湿沙上的残沫（潮水退去留下的小泡沫弧）
    for _ in range(72):
        x = rng.randrange(x0, x0 + w)
        y = waterline_y(x) + rng.randint(3, 13)
        r = rng.choice((1, 1, 2))
        cv.oellipse(x, y, r * 2, r, P["water_foam"], rng.randint(45, 115))
    # 浪线被打散的高光点
    for _ in range(90):
        x = rng.randrange(x0, x0 + w)
        y = waterline_y(x) + rng.randint(-3, 2)
        cv.opx(x, y, P["cream_hi"], rng.randint(70, 150))
    return cv


# --------------------------------------------------------------------------- 湿沙（反光带）
def build_wet_sand() -> Canvas:
    """湿沙：岸线之上透明（露出海水），岸线之下湿沙 + 反光横纹 + 潮池 + 下缘抖动过渡到干沙。"""
    cv = new_layer(WET_BOX)
    rng = random.Random(SEEDS["wet"])
    bottom = WET_BOX[1] + WET_BOX[3]
    for x in range(0, SCENE_W):
        top = waterline_y(x)
        for y in range(top, bottom):
            t = (y - top) / max(1, bottom - top)
            col = mix(P["wet_sand"], P["wet_sand_light"], 0.52 - 0.30 * t)
            if rng.random() < 0.045:
                col = mix(col, P["sand_dark"], 0.5)
            if y >= bottom - 8:
                tt = (y - (bottom - 8)) / 8
                if rng.random() < tt:
                    col = mix(P["sand_light"], P["sand"], rng.random() * 0.7)
            cv.px(x, y, col)
        # 紧贴水线的深色湿痕（1px 轮廓规则）
        cv.px(x, top, mix(P["wet_sand"], P["water_dark"], 0.55))
        cv.opx(x, top + 1, P["water_dark"], 60)
    # 反光横纹（湿沙的镜面感）
    for i in range(11):
        base_y = waterline_y(120) + 4 + i * 3
        xx = rng.randrange(-24, 60)
        while xx < SCENE_W:
            seg = rng.randint(14, 48)
            cv.ohline(
                xx,
                base_y + rng.randint(-1, 1),
                seg,
                mix(P["wet_sand_light"], P["cream"], 0.4),
                rng.randint(45, 105),
            )
            xx += seg + rng.randint(18, 56)
    # 反光亮点 / 小石子
    for _ in range(46):
        x = rng.randrange(0, SCENE_W)
        y = waterline_y(x) + rng.randint(3, 20)
        cv.opx(x, y, P["water_hi"], rng.randint(35, 85))
    # 潮池（退潮残留水洼）
    for _ in range(6):
        x = rng.randrange(24, SCENE_W - 24)
        y = rng.randrange(100, 118)
        rw = rng.randint(10, 24)
        rh = rng.randint(3, 6)
        cv.oellipse(x, y, rw, rh, mix(P["sea_light"], P["wet_sand"], 0.5), 60)
        cv.oellipse(x + 2, y + 1, rw - 4, rh - 2, mix(P["water_hi"], P["wet_sand"], 0.4), 50)
        cv.opx(x + 4, y + 2, P["cream_hi"], 90)
    # 贝壳碎屑/亮砂
    speckle(cv, 0, 96, SCENE_W, 30, (P["cream_dim"], P["sand_hi"], P["rose"]), SEEDS["wet"] + 5, 0.01)
    return cv


# --------------------------------------------------------------------------- 干沙（含沙丘波纹 / 淡色沙路 / 潮线）
def build_ground_sand() -> Canvas:
    cv = new_layer(GROUND_BOX)
    x0, y0, w, h = GROUND_BOX
    sand_field(cv, x0, y0, w, h, SEEDS["ground"])
    rng = random.Random(SEEDS["ground"] + 1)
    # 上缘湿沙过渡（正常被 wet-sand 覆盖，留作兜底）
    for y in range(y0, y0 + 22):
        t = (y - y0) / 22
        cv.ohline(x0, y, w, mix(P["wet_sand"], P["sand_light"], t), 90)
    # 大块受光/背光色斑（有序抖动，避免平涂）
    for _ in range(6):
        pw = rng.randint(60, 150)
        ph = rng.randint(24, 50)
        px0 = rng.randrange(x0, x0 + w - pw)
        py0 = rng.randrange(y0 + 26, SCENE_H - ph - 6)
        col = P["sand_light"] if rng.random() < 0.5 else P["sand_dark"]
        dither_rect(cv, px0, py0, pw, ph, col, rng.randrange(99999), density=0.16)
    # 沙丘波纹（断续弧线）
    for band in range(9):
        base_y = y0 + 30 + band * 13
        phase = rng.uniform(0, math.tau)
        xx = rng.randrange(-20, 40)
        while xx < SCENE_W:
            seg = rng.randint(9, 28)
            yy = base_y + int(round(1.6 * math.sin((xx + seg / 2) * 0.021 + phase)))
            col = P["sand_light"] if rng.random() < 0.55 else P["sand_dark"]
            cv.ohline(xx, yy, seg, col, 105)
            cv.ohline(xx + 2, yy + 1, max(1, seg - 4), mix(col, P["sand"], 0.4), 62)
            xx += seg + rng.randint(7, 26)
    # 潮线（高潮位残留：细碎海草与小石子）
    for _ in range(120):
        x = rng.randrange(0, SCENE_W)
        y = 130 + rng.randint(0, 7)
        cv.px(x, y, rng.choice((P["sand_dark"], P["dirt_dark"], P["sea_deep"], P["leaf"])))
    for _ in range(16):
        x = rng.randrange(0, SCENE_W - 6)
        y = 131 + rng.randint(0, 5)
        seg = rng.randint(2, 5)
        cv.hline(x, y, seg, P["leaf_dark"])
        cv.opx(x + 1, y - 1, P["leaf_light"], 120)
    # 淡色沙路（从左门到栈桥桥台，被踩出来的浅色带 + 深色路缘）
    path_ribbon(
        cv,
        PALE_PATH,
        12,
        SEEDS["ground"] + 2,
        base=P["sand_light"],
        light=P["sand_hi"],
        dark=P["sand_dark"],
        hi=P["cream_dim"],
    )
    # 脚印（沿路两侧交错）
    for (ax, ay), (bx, by) in zip(PALE_PATH, PALE_PATH[1:]):
        steps = max(1, int(max(abs(bx - ax), abs(by - ay)) // 16))
        for s in range(steps):
            t = (s + 0.5) / steps
            cx = int(ax + (bx - ax) * t + (7 if s % 2 else -6))
            cy = int(ay + (by - ay) * t)
            cv.opx(cx, cy, P["sand_dark"], 66)
            cv.opx(cx + 1, cy + 2, P["sand_dark"], 48)
    # 零散小石子/贝壳碎
    for _ in range(34):
        x = rng.randrange(0, SCENE_W)
        y = rng.randrange(y0 + 34, SCENE_H - 10)
        cv.px(x, y, rng.choice((P["stone_light"], P["sand_hi"], P["sand_dark"], P["cream_dim"])))
    # 底部环境压暗（前景草之后还要再叠一层亮部）
    for y in range(SCENE_H - 16, SCENE_H):
        a = int(42 * (y - (SCENE_H - 16)) / 16)
        cv.ohline(0, y, SCENE_W, P["sand_dark"], a)
    return cv


# --------------------------------------------------------------------------- 木栈桥
def _pier_half(y: int) -> float:
    return 13 + 3 * (y - PIER_TOP) / (PIER_BOTTOM - PIER_TOP)


def build_pier() -> Canvas:
    """木栈桥：从海里（y≈22 海平线）伸到沙滩（y≈160），带 1px 轮廓、横板缝、护栏柱、桥台。"""
    cv = new_layer(PIER_BOX)
    rng = random.Random(SEEDS["pier"])
    ink = P["ink"]
    # 落影（沙滩上，先画在下面）
    cv.oellipse(PIER_CX - 26, PIER_BOTTOM - 10, 56, 16, P["sand_dark"], 90)
    cv.oellipse(PIER_CX - 12, PIER_BOTTOM + 2, 30, 8, P["ink"], 60)
    # 桥面逐行梯形
    for y in range(PIER_TOP, PIER_BOTTOM + 1):
        hw = _pier_half(y)
        x_l = int(round(PIER_CX - hw))
        x_r = int(round(PIER_CX + hw))
        cv.hline(x_l, y, x_r - x_l + 1, P["wood_warm"])
    # 两侧 1px 轮廓 + 内侧高光/暗边
    for y in range(PIER_TOP, PIER_BOTTOM + 1):
        hw = _pier_half(y)
        x_l = int(round(PIER_CX - hw))
        x_r = int(round(PIER_CX + hw))
        cv.px(x_l - 1, y, ink)
        cv.px(x_r + 1, y, ink)
        cv.px(x_l, y, P["wood_hi"])
        cv.px(x_r, y, P["wood_deep"])
    # 横板缝（每 5px 一条深缝 + 亮边）
    for y in range(PIER_TOP + 4, PIER_BOTTOM, 5):
        hw = _pier_half(y)
        x_l = int(round(PIER_CX - hw))
        x_r = int(round(PIER_CX + hw))
        cv.hline(x_l + 1, y, x_r - x_l - 1, P["wood_dark"])
        cv.ohline(x_l + 1, y + 1, x_r - x_l - 1, P["wood_light"], 120)
    # 纵向木纹
    for _ in range(34):
        y = rng.randrange(PIER_TOP + 2, PIER_BOTTOM - 3)
        hw = _pier_half(y)
        x_l = int(round(PIER_CX - hw)) + 3
        x_r = int(round(PIER_CX + hw)) - 3
        xx = rng.randrange(x_l, max(x_l + 1, x_r))
        cv.vline(xx, y, rng.randint(2, 4), P["wood_deep"])
    # 护栏柱（两侧，间距随透视略变）
    y = PIER_TOP + 3
    idx = 0
    while y < PIER_BOTTOM - 8:
        hw = _pier_half(y)
        x_l = int(round(PIER_CX - hw))
        x_r = int(round(PIER_CX + hw))
        for x_post, outward in ((x_l - 3, -1), (x_r, 1)):
            cv.rect(x_post, y, 4, 8, ink)
            cv.rect(x_post + 1, y + 1, 2, 7, P["wood_dark"])
            cv.px(x_post + 1, y + 1, P["wood_hi"])
        # 桥面边缘的小系缆桩
        if idx % 3 == 1:
            cv.rect(x_r - 2, y + 2, 3, 3, P["wood_deep"])
        y += 12 if idx < 1 else 11
        idx += 1
    # 海那头的端头平台（略宽，护栏收口）
    head_y = PIER_TOP
    cv.rect(PIER_CX - 18, head_y - 2, 36, 3, ink)
    cv.rect(PIER_CX - 17, head_y - 1, 34, 1, P["wood_light"])
    for dx in (-16, 14):
        cv.rect(PIER_CX + dx, head_y - 6, 3, 6, ink)
        cv.rect(PIER_CX + dx + 1, head_y - 5, 1, 5, P["wood_deep"])
    # 水中的桥墩柱 + 水线泡沫（栈桥在海上的一段）
    for y in range(44, 96, 13):
        hw = _pier_half(y)
        x_l = int(round(PIER_CX - hw))
        x_r = int(round(PIER_CX + hw))
        for x_post in (x_l - 2, x_r + 2):
            cv.vline(x_post, y, 10, ink)
            cv.vline(x_post + 1, y + 1, 8, P["wood_dark"])
            cv.opx(x_post + 1, y + 9, P["water_foam"], 110)
            cv.opx(x_post + 2, y + 10, P["water_foam"], 80)
    # 海水拍桥墩的泡沫/倒影
    for y in range(48, 94, 3):
        if y % 6 == 0:
            cv.opx(PIER_CX - 20, y, P["water_foam"], 60)
            cv.opx(PIER_CX + 20, y + 1, P["water_foam"], 55)
    # 岸上桥台（加宽、更亮的木板 + 台阶）
    base_y = PIER_BOTTOM - 6
    cv.rect(PIER_CX - 22, base_y, 44, 3, ink)
    cv.rect(PIER_CX - 21, base_y + 1, 42, 10, P["wood_warm"])
    cv.hline(PIER_CX - 21, base_y + 1, 42, P["wood_light"])
    for i in range(2):
        cv.hline(PIER_CX - 20, base_y + 4 + i * 3, 40, P["wood_dark"])
    for dx in (-20, 18):
        cv.vline(PIER_CX + dx, base_y + 1, 10, ink)
    # 桥台前的木桩 + 绳圈
    cv.rect(PIER_CX - 26, base_y + 4, 4, 12, ink)
    cv.rect(PIER_CX - 25, base_y + 5, 2, 11, P["wood"])
    cv.opx(PIER_CX - 24, base_y + 8, P["cream_dim"], 140)
    # 苔藓/盐渍做旧
    for _ in range(26):
        x = rng.randrange(PIER_CX - 26, PIER_CX + 26)
        y = rng.randrange(PIER_TOP + 6, PIER_BOTTOM + 4)
        cv.opx(x, y, rng.choice((P["moss"], P["cream_dim"], P["wood_dark"])), rng.randint(30, 80))
    return cv


def build_pier_lamp() -> Canvas:
    """栈桥灯（岸这头的木质灯柱 + 灯头）；夜里由 lighting.pier-lamp 加色点亮。"""
    cv = new_layer(LAMP_BOX)
    post_x = 336
    ink = P["ink"]
    # 落影
    cv.oellipse(post_x - 8, 156, 18, 5, P["ink"], 70)
    # 灯柱
    cv.rect(post_x - 2, 132, 5, 26, ink)
    cv.rect(post_x - 1, 133, 3, 24, P["wood"])
    cv.rect(post_x - 1, 133, 1, 24, P["wood_light"])
    cv.rect(post_x + 1, 133, 1, 24, P["wood_deep"])
    # 横臂
    cv.hline(post_x - 9, 130, 12, ink)
    cv.hline(post_x - 8, 131, 10, P["wood_deep"])
    # 灯头（方灯罩）
    cv.rect(post_x - 12, 121, 10, 10, ink)
    cv.rect(post_x - 11, 122, 8, 8, P["cream_hi"])
    cv.rect(post_x - 11, 122, 8, 2, P["gold_hi"])
    cv.rect(post_x - 11, 126, 8, 2, P["cream_dim"])
    cv.hline(post_x - 13, 120, 12, P["wood_deep"])
    cv.px(post_x - 8, 119, ink)
    cv.vline(post_x - 3, 119, 2, P["wood_dark"])
    # 灯顶小尖
    cv.px(post_x - 8, 118, ink)
    # 灯柱上的环/钉
    cv.px(post_x - 1, 140, P["wood_hi"])
    cv.px(post_x - 1, 148, P["wood_hi"])
    # 柱脚沙堆
    cv.oellipse(post_x - 7, 154, 16, 5, P["sand_light"], 120)
    return cv


# --------------------------------------------------------------------------- 礁石群
def build_rocks() -> Canvas:
    cv = new_layer(ROCKS_BOX)
    rng = random.Random(SEEDS["rocks"])
    # 沙上落影
    cv.oellipse(-6, 224, 64, 16, P["sand_dark"], 80)
    rocks_cluster(cv, 0, 184, SEEDS["rocks"], scale=1.0)
    # 潮池（礁石间残留的一汪水）
    cv.oellipse(14, 196, 18, 8, P["sea_deep"])
    cv.oellipse(15, 197, 16, 6, mix(P["sea"], P["water_light"], 0.4))
    cv.opx(20, 199, P["water_hi"], 120)
    cv.opx(24, 200, P["cream_hi"], 90)
    # 苔藓/藤壶点缀
    for _ in range(22):
        x = rng.randrange(2, 54)
        y = rng.randrange(190, 234)
        if rng.random() < 0.5:
            cv.opx(x, y, P["moss"], 150)
        else:
            cv.px(x, y, P["cream_dim"])
    # 海草（礁石脚）
    for _ in range(7):
        x = rng.randrange(2, 50)
        y = rng.randrange(214, 238)
        h = rng.randint(6, 14)
        lean = rng.choice((-2, -1, 1, 2))
        for i in range(h):
            cv.px(int(x + lean * i / h), y - i, P["grass_dark"] if i % 3 else P["grass_light"])
    # 石缝里的贝壳残片
    cv.px(34, 214, P["cream"])
    cv.px(35, 215, P["cream_dim"])
    cv.px(9, 218, P["rose"])
    # 底部沙的暗边（让礁石“坐”在沙上）
    for _ in range(26):
        x = rng.randrange(0, 56)
        cv.opx(x, 236 + rng.randint(0, 8), P["sand_dark"], rng.randint(20, 50))
    return cv


# --------------------------------------------------------------------------- 贝壳 / 海星 / 螃蟹
def build_shells() -> Canvas:
    """贝壳滩：湿沙到干沙交界的大片贝壳/碎壳/小海螺（COLLECT_SHELL 15,10 附近加密）。"""
    cv = new_layer(SHELLS_BOX)
    x0, y0, w, h = SHELLS_BOX
    shell_scatter(cv, x0, y0, w, h, SEEDS["shells"], count=13)
    # 手工补几枚更大的贝壳，保证 4x 预览可读（围绕 (15,10) = x240..256 / y160..176）
    def fan_shell(cx: int, cy: int, s: int = 1, col=None):
        col = col or P["cream"]
        cv.ellipse(cx - 4 * s, cy - 2 * s, 8 * s, 6 * s, P["ink"])
        cv.ellipse(cx - 3 * s, cy - 1 * s, 6 * s, 4 * s, col)
        for i in range(3):
            cv.px(cx - 2 * s + i * 2 * s, cy - 1 * s, P["cream_hi"])
            cv.vline(cx - 2 * s + i * 2 * s, cy, 2 * s, P["cream_dim"])

    def spiral_shell(cx: int, cy: int, s: int = 1):
        cv.ellipse(cx - 3 * s, cy - 2 * s, 7 * s, 6 * s, P["ink"])
        cv.ellipse(cx - 2 * s, cy - 1 * s, 5 * s, 4 * s, P["cream_dim"])
        cv.px(cx - 1 * s, cy, P["cream_hi"])
        cv.px(cx + 1 * s, cy + 1 * s, P["dirt_light"])
        cv.px(cx, cy + 2 * s, P["rose"])

    for cx, cy, kind in ((240, 164, 0), (252, 176, 1), (226, 172, 0), (286, 168, 1), (132, 156, 0)):
        if kind == 0:
            fan_shell(cx, cy, 1, P["cream"])
        else:
            spiral_shell(cx, cy + 2)
    # 碎壳亮点
    for _ in range(28):
        x = x0 + random.Random(SEEDS["shells"] + 7).randrange(w)
        y = y0 + random.Random(SEEDS["shells"] + 8).randrange(h)
        cv.px(x, y, P["cream_dim"])
    return cv


def build_starfish() -> Canvas:
    """珊瑚色海星（5 臂 + 1px 领边 + 米白高光）。"""
    cv = new_layer(STARFISH_BOX)
    cx, cy = 224, 148
    ink, body = P["ink"], P["coral"]
    outer, inner = 10, 5
    pts = []
    for i in range(10):
        ang = -math.pi / 2 + i * math.pi / 5
        r = outer if i % 2 == 0 else inner
        pts.append((cx + round(r * math.cos(ang)), cy + round(r * math.sin(ang))))
    outline = []
    for i in range(10):
        ang = -math.pi / 2 + i * math.pi / 5
        r = (outer + 1) if i % 2 == 0 else (inner + 1)
        outline.append((cx + round(r * math.cos(ang)), cy + round(r * math.sin(ang))))
    cv.poly(outline, ink)
    cv.poly(pts, body)
    # 亮面（偏左上）
    inner_pts = []
    for i in range(10):
        ang = -math.pi / 2 + i * math.pi / 5
        r = (outer - 3) if i % 2 == 0 else (inner - 1)
        inner_pts.append((cx + round(r * math.cos(ang)) - 1, cy + round(r * math.sin(ang)) - 1))
    cv.poly(inner_pts, mix(body, P["gold_hi"], 0.45))
    # 中心与斑点
    cv.ellipse(cx - 2, cy - 2, 5, 5, P["gold"])
    cv.px(cx, cy, P["cream_hi"])
    for ang in (-math.pi / 2 + 0.5, math.pi / 2, 0.2):
        cv.px(cx + round(6 * math.cos(ang)), cy + round(6 * math.sin(ang)), P["cream_hi"])
        cv.px(cx + round(7 * math.cos(ang)), cy + round(7 * math.sin(ang)), P["cream_dim"])
    # 沙上阴影
    cv.oellipse(cx - 12, cy + 10, 24, 5, P["sand_dark"], 90)
    return cv


def build_crab() -> Canvas:
    """小螃蟹（珊瑚色）：身体 + 双钳 + 8 条腿 + 眼睛，1px 描边。"""
    cv = new_layer(CRAB_BOX)
    cx, cy = 266, 157
    ink = P["ink"]
    # 影子
    cv.oellipse(cx - 10, cy + 5, 20, 4, P["sand_dark"], 100)
    # 腿（每侧 3 条）
    for i, yy in enumerate((cy + 2, cy + 3, cy + 4)):
        cv.hline(cx - 9 - i, yy, 3, ink)
        cv.px(cx - 10 - i, yy + 1, ink)
        cv.hline(cx + 7 + i, yy, 3, ink)
        cv.px(cx + 9 + i, yy + 1, ink)
    # 钳子
    for side in (-1, 1):
        bx = cx + side * 9
        cv.vline(bx, cy - 2, 4, ink)
        cv.ellipse(bx - 3, cy - 7, 7, 5, ink)
        cv.ellipse(bx - 2, cy - 6, 5, 3, P["coral_deep"])
        cv.px(bx - 1, cy - 6, P["coral"])
    # 身体
    cv.ellipse(cx - 6, cy - 2, 13, 8, ink)
    cv.ellipse(cx - 5, cy - 1, 11, 6, P["coral_deep"])
    cv.ellipse(cx - 4, cy, 9, 4, P["coral"])
    cv.px(cx - 3, cy - 2, P["rose"])
    # 眼睛
    cv.vline(cx - 4, cy - 5, 3, ink)
    cv.vline(cx + 3, cy - 5, 3, ink)
    cv.px(cx - 4, cy - 6, P["cream_hi"])
    cv.px(cx + 3, cy - 6, P["cream_hi"])
    cv.px(cx - 3, cy - 6, ink)
    cv.px(cx + 4, cy - 6, ink)
    return cv


# --------------------------------------------------------------------------- 漂木长椅（REST 9,12）
def build_driftwood_bench() -> Canvas:
    cv = new_layer(BENCH_BOX)
    driftwood_bench(cv, 120, 200, SEEDS["props"])
    rng = random.Random(SEEDS["props"] + 3)
    # 长椅上的小细节：一枚贝壳、一截绳圈
    cv.px(146, 201, P["cream_hi"])
    cv.px(147, 202, P["cream_dim"])
    cv.opx(136, 202, P["cream_dim"], 160)
    cv.opx(137, 203, P["cream_dim"], 120)
    # 沙面被长椅腿压出的暗部
    for _ in range(18):
        x = rng.randrange(118, 172)
        cv.opx(x, rng.randrange(216, 224), P["sand_dark"], rng.randint(20, 55))
    return cv


# --------------------------------------------------------------------------- 归途木门（portal GARDEN 0,10）
def build_gate_garden() -> Canvas:
    """左侧归途木门：风化的双柱 + 门楣/小檐 + 半开木门 + 门洞里的土路与一小片绿 + 贝壳风铃。"""
    cv = new_layer(GATE_BOX)
    rng = random.Random(SEEDS["gate"])
    ink = P["ink"]
    base_y = 190
    # 沙滩上的落影
    cv.oellipse(2, base_y - 2, 46, 10, P["sand_dark"], 100)
    # 门柱（左右）
    for px0 in (2, 28):
        cv.rect(px0, 150, 7, base_y - 150, ink)
        cv.rect(px0 + 1, 151, 5, base_y - 152, P["wood"])
        cv.rect(px0 + 1, 151, 2, base_y - 152, P["wood_light"])
        cv.rect(px0 + 4, 151, 1, base_y - 152, P["wood_deep"])
        cv.px(px0 + 2, 149, ink)
        cv.px(px0 + 3, 148, P["wood_hi"])
        # 柱脚石
        cv.rect(px0 - 1, base_y - 4, 9, 4, P["stone_dark"])
        cv.hline(px0, base_y - 4, 7, P["stone"])
    # 门楣 + 小披檐
    cv.rect(0, 142, 36, 8, ink)
    cv.rect(1, 143, 34, 6, P["wood"])
    cv.hline(1, 143, 34, P["wood_light"])
    cv.hline(2, 148, 32, P["wood_deep"])
    cv.poly([(-2, 142), (38, 142), (34, 136), (2, 136)], ink)
    cv.poly([(-1, 141), (37, 141), (33, 138), (3, 138)], P["wood_dark"])
    cv.hline(3, 140, 30, P["wood_light"])
    # 门洞（暗部）
    cv.rect(9, 150, 19, base_y - 150, P["wood_deep"])
    cv.rect(10, 151, 17, base_y - 151, "#2b241d")
    # 门洞里：远去的土路 + 一小片花园绿意（暗示通向花园）
    cv.rect(13, 176, 11, base_y - 176, P["dirt_dark"])
    cv.rect(15, 179, 7, base_y - 179, P["dirt_light"])
    cv.rect(11, 152, 4, 7, mix(P["leaf_deep"], "#2b241d", 0.45))
    cv.px(14, 154, P["leaf_light"])
    cv.px(21, 153, mix(P["leaf"], "#2b241d", 0.5))
    cv.px(18, 156, P["cream_dim"])
    # 半开的木门扇（贴在右柱内侧）
    cv.rect(23, 152, 5, 38, ink)
    cv.rect(24, 153, 3, 36, P["wood_warm"])
    cv.vline(24, 153, 36, P["wood_hi"])
    cv.rect(25, 170, 1, 3, P["wood_deep"])
    cv.px(26, 168, P["gold"])
    # 门楣下的小灯（夜里由 lighting.gate-lantern 加色点亮）
    cv.vline(17, 148, 5, ink)
    cv.rect(14, 152, 7, 8, ink)
    cv.rect(15, 153, 5, 6, P["cream_hi"])
    cv.rect(15, 153, 5, 2, P["gold_hi"])
    cv.hline(13, 151, 9, P["wood_dark"])
    # 贝壳风铃（门楣右侧）
    cv.vline(30, 148, 3, P["cream_dim"])
    for i, (sx, sy, col) in enumerate(
        ((30, 151, P["cream"]), (32, 153, P["rose"]), (29, 154, P["cream_dim"]))
    ):
        cv.ellipse(sx - 1, sy, 3, 3, ink)
        cv.px(sx, sy + 1, col)
    # 门口沙堆/草
    cv.oellipse(4, base_y - 2, 16, 5, P["sand_light"], 130)
    for _ in range(9):
        x = rng.randrange(0, 34)
        h = rng.randint(4, 9)
        for i in range(h):
            cv.px(int(x + (i // 4)), base_y - 2 - i, P["grass"] if i % 2 else P["grass_light"])
    # 做旧/藤蔓
    for _ in range(20):
        x = rng.randrange(2, 36)
        y = rng.randrange(150, 186)
        cv.opx(x, y, rng.choice((P["moss"], P["wood_deep"], P["cream_dim"])), rng.randint(30, 80))
    return cv


# --------------------------------------------------------------------------- 沙滩草（前景）
def build_beach_grass() -> Canvas:
    """前景沙滩草：底部连续草带（略压画面下缘）+ 几簇点缀；SWAY 轻微摆动。"""
    cv = new_layer((0, 0, SCENE_W, SCENE_H))
    rng = random.Random(SEEDS["grass"])
    # 底部连续草带：先铺深色团块，再用草叶打散
    for x in range(0, SCENE_W):
        hgt = 7 + int(4 * math.sin(x * 0.03 + 1.2)) + rng.randint(0, 2)
        cv.rect(x, SCENE_H - hgt, 1, hgt, P["grass_deep"])
    for x in range(-4, SCENE_W + 4, 9):
        cv.oellipse(x, SCENE_H - 5, 14, 7, P["grass_dark"], 150)
    for _ in range(280):
        x = rng.randrange(0, SCENE_W)
        h = rng.randint(5, 16)
        lean = rng.choice((-2, -1, 0, 1, 2))
        col = rng.choice((P["grass_dark"], P["grass"], P["grass_light"], P["moss"]))
        for i in range(h):
            xx = int(x + lean * i / h)
            cv.px(xx, SCENE_H - 1 - i, col if i < h * 0.7 else P["grass_hi"])
    # 左右下角的几簇高草，增加前景层次
    for cx, base_h in ((6, 20), (22, 16), (358, 18), (374, 22)):
        for _ in range(11):
            x = cx + rng.randint(-7, 7)
            h = rng.randint(base_h - 8, base_h + 6)
            lean = rng.choice((-2, -1, 1, 2))
            for i in range(h):
                cv.px(int(x + lean * i / h), SCENE_H - 1 - i, P["grass_light"] if i > h * 0.6 else P["grass"])
    # 底部沙脊的暗带（把草带压进画面）
    for y in range(SCENE_H - 4, SCENE_H):
        cv.ohline(0, y, SCENE_W, P["sand_dark"], 24)
    # 中景零星几簇小沙草
    for cx, cy in ((58, 240), (146, 238), (300, 242), (330, 236)):
        for _ in range(5):
            x = cx + rng.randint(-4, 4)
            h = rng.randint(3, 7)
            lean = rng.choice((-1, 0, 1))
            for i in range(h):
                cv.px(int(x + lean * i / h), cy - i, P["grass"] if i % 2 else P["grass_light"])
    return cv


# --------------------------------------------------------------------------- 云影 / 磷光 / 海鸥
def build_cloud_shadow() -> Canvas:
    cv = new_layer((0, 0, SCENE_W, SCENE_H))
    cloud_shadow(cv, SEEDS["effects"])
    return cv


def build_phosphor() -> Canvas:
    """夜晚湿沙磷光（TWINKLE 层）：岸线附近与礁石边的薄荷色微光。"""
    cv = new_layer((0, 0, SCENE_W, SCENE_H))
    rng = random.Random(SEEDS["effects"] + 6)
    for _ in range(32):
        x = rng.randrange(8, SCENE_W - 8)
        y = waterline_y(x) + rng.randint(4, 26)
        cv.opx(x, y, P["mint"], rng.randint(90, 175))
        if rng.random() < 0.55:
            cv.oellipse(x - 2, y - 1, 5, 3, P["mint"], rng.randint(30, 60))
    for _ in range(9):
        x = rng.randrange(2, 52)
        y = rng.randrange(196, 236)
        cv.opx(x, y, P["mint_mid"], rng.randint(60, 125))
    return cv


def build_gull(variant: int) -> Canvas:
    """海鸥 sprite（15×10，2 帧：翅膀上举 / 下压），1px 墨线轮廓。"""
    cv = Canvas(GULL_W, GULL_H)
    ink = P["ink"]
    body = P["cream"]
    dim = P["cream_dim"]
    tip = P["stone"]
    beak = P["gold"]
    # 身体（描边 + 填色）
    cv.ellipse(4, 4, 8, 4, ink)
    cv.ellipse(5, 5, 6, 2, body)
    cv.px(11, 5, ink)
    cv.px(11, 5, beak)
    cv.px(3, 5, ink)
    cv.px(3, 4, dim)
    # 翅膀
    if variant == 0:  # 上举 V
        wings = ([(6, 5), (4, 3), (2, 1), (1, 0)], [(9, 5), (11, 3), (13, 1), (14, 0)])
        outline = 1
    else:  # 下压 Λ
        wings = ([(6, 6), (4, 7), (2, 8), (1, 9)], [(9, 6), (11, 7), (13, 8), (14, 9)])
        outline = -1
    for pts in wings:
        cv.line([(x, y + outline) for x, y in pts], ink)
        cv.line(pts, body)
        cv.px(pts[-1][0], pts[-1][1], tip)
        cv.px(pts[-2][0], pts[-2][1], dim)
    # 尾羽/头
    cv.px(2, 5, ink)
    cv.px(2, 4, body)
    cv.px(10, 4, P["cream_hi"])
    return cv


# --------------------------------------------------------------------------- layers.json v2
def build_manifest() -> dict:
    manifest = oc.base_manifest(
        SCENE_CODE,
        "海风沙滩 · 暖沙木栈桥 + 四时海面",
        "frontend/scripts/assets/beach_scene/generate.py",
        SEEDS,
    )
    manifest["layerOrder"] = [
        {
            "name": "SKY_GRADIENT",
            "z": -10,
            "note": "整屏天空/环境基底（顶部 22px 为天空，其余为兜底环境渐变，被海/沙覆盖）",
        },
        {"name": "PARALLAX_FAR", "z": -5, "note": "远海（雾带/海平线/远处帆影），随相机 0.35 倍位移"},
        {"name": "PARALLAX_NEAR", "z": 5, "note": "近处帆船 + 近岸白浪，随相机 0.7 倍位移"},
        {"name": "WATER", "z": 18, "note": "近海水体 3 帧（地面层之上、湿沙之下）"},
        {"name": "FLOOR", "z": 20, "note": "干沙 + 湿沙反光带；湿沙上缘按岸线曲线透明露出海水"},
        {"name": "WATER_GLINT", "z": 22, "note": "岸线浪花/泡沫（WAVE 上下轻摆）"},
        {"name": "STATIC_FURNITURE", "z": 50, "note": "栈桥/礁石/贝壳/漂木长椅/归途门；同层按 z 排序"},
        {"name": "DYNAMIC_FURNITURE", "z": 70, "note": "栈桥灯等可动件（FLOAT 轻微上下）"},
        {"name": "ACTOR", "z": 80, "note": "宠物（由渲染器绘制，本文件只占位）"},
        {"name": "EFFECTS", "z": 85, "note": "云影 DRIFT + 海鸥 BIRD + 湿沙磷光 TWINKLE；天气粒子另由粒子层负责"},
        {"name": "FOREGROUND", "z": 90, "note": "底部沙滩草前景遮挡"},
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
            "height": SCENE_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "整屏天空/环境基底（顶部 22px 天空 + 海平线余晖，四时按 sky.resolve 换图）",
        },
        {
            "id": "far-sea",
            "layer": "PARALLAX_FAR",
            "z": -5,
            "src": "far-sea.png",
            "x": -48,
            "y": 14,
            "width": 480,
            "height": 32,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "PARALLAX",
                "factorX": 1.0,
                "factorY": 1.0,
                "note": "只做横向视差：海平线不随相机上下漂移，避免与近海水体错位；左右各扩 48px",
            },
            "description": "远海：空气雾 + 海平线亮带 + 远浪细纹 + 远处小帆船剪影（左右各扩 48px 供视差）",
        },
        {
            "id": "sailboat",
            "layer": "PARALLAX_NEAR",
            "z": 5,
            "src": "sailboat.png",
            "x": 188,
            "y": 16,
            "width": 50,
            "height": 30,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "PARALLAX",
                "factorX": 1.0,
                "factorY": 1.0,
                "note": "帆船比海平线位移更快 -> 中景纵深；与远海 0.35 形成视差差",
            },
            "description": "近处帆船（主帆/前帆/尾迹）+ 近岸白浪，位于海平线带内",
        },
        {
            "id": "sea",
            "layer": "WATER",
            "z": 18,
            "src": "sea-1.png",
            "x": 0,
            "y": 42,
            "width": SCENE_W,
            "height": 54,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "WATER",
                "frames": 3,
                "periodMs": 1500,
                "assetPattern": "sea-{n}.png",
                "note": "长浪脊 + 高光点逐帧错位；顶部 2 行跨帧固定，避免与远海接缝闪烁",
            },
            "description": "近海水体 3 帧（深度渐变 + 浪脊 + 白浪高光 + 近岸浅水）",
        },
        {
            "id": "ground-sand",
            "layer": "FLOOR",
            "z": 199,
            "src": "ground-sand.png",
            "x": 0,
            "y": 112,
            "width": SCENE_W,
            "height": 144,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "干沙：沙粒纹理 + 沙丘波纹 + 潮线 + 淡色沙路（门 → 栈桥）",
        },
        {
            "id": "wet-sand",
            "layer": "FLOOR",
            "z": 200,
            "src": "wet-sand.png",
            "x": 0,
            "y": 86,
            "width": SCENE_W,
            "height": 42,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "湿沙反光带：上缘按岸线曲线透明露出海水，下缘抖动过渡到干沙",
        },
        {
            "id": "shore-foam",
            "layer": "WATER_GLINT",
            "z": 22,
            "src": "shore-foam.png",
            "x": 0,
            "y": 78,
            "width": SCENE_W,
            "height": 34,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "WAVE",
                "axis": "y",
                "amplitudePx": 1,
                "periodMs": 3600,
                "phase": 0.15,
                "regions": {"band-0": {"x": 0, "y": 78, "width": SCENE_W, "height": 34}},
                "note": "岸线泡沫整体上下轻摆 1px；区域仅供局部幅度参考",
            },
            "description": "岸线浪花（主泡沫线 + 第二道浪 + 湿沙残沫）",
        },
        {
            "id": "pier",
            "layer": "STATIC_FURNITURE",
            "z": 500,
            "src": "pier.png",
            "x": 296,
            "y": 16,
            "width": 52,
            "height": 152,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "右侧木栈桥（障碍 19..20 × 6..9；视觉 x≈304..336，y≈22..160，伸进海里）",
        },
        {
            "id": "rocks",
            "layer": "STATIC_FURNITURE",
            "z": 501,
            "src": "rocks.png",
            "x": 0,
            "y": 180,
            "width": 58,
            "height": 68,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "左下礁石群 + 潮池 + 海草（障碍 0..2 × 12..14）",
        },
        {
            "id": "gate-garden",
            "layer": "STATIC_FURNITURE",
            "z": 502,
            "src": "gate-garden.png",
            "x": -6,
            "y": 136,
            "width": 54,
            "height": 64,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "左侧归途木门 → GARDEN（门户 0,10）；门洞内是通向花园的土路 + 小灯 + 贝壳风铃",
        },
        {
            "id": "shell-bank",
            "layer": "STATIC_FURNITURE",
            "z": 503,
            "src": "shells.png",
            "x": 108,
            "y": 120,
            "width": 224,
            "height": 96,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "贝壳滩（COLLECT_SHELL 15,10 附近）：扇贝/海螺/碎壳/小螃蟹",
        },
        {
            "id": "starfish",
            "layer": "STATIC_FURNITURE",
            "z": 504,
            "src": "starfish.png",
            "x": 210,
            "y": 136,
            "width": 28,
            "height": 24,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "珊瑚色海星（贝壳滩显眼处）",
        },
        {
            "id": "crab",
            "layer": "STATIC_FURNITURE",
            "z": 505,
            "src": "crab.png",
            "x": 252,
            "y": 146,
            "width": 28,
            "height": 22,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "小螃蟹（贝壳滩边缘）",
        },
        {
            "id": "driftwood-bench",
            "layer": "STATIC_FURNITURE",
            "z": 506,
            "src": "driftwood-bench.png",
            "x": 114,
            "y": 192,
            "width": 68,
            "height": 36,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": None,
            "description": "漂木长椅（REST 海边歇脚处 9,12；视觉 x≈120..170，y≈200..220）",
        },
        {
            "id": "pier-lamp",
            "layer": "DYNAMIC_FURNITURE",
            "z": 700,
            "src": "pier-lamp.png",
            "x": 324,
            "y": 114,
            "width": 26,
            "height": 54,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "FLOAT",
                "axis": "y",
                "amplitudePx": 1,
                "periodMs": 2900,
                "phase": 0.2,
                "note": "灯头轻微呼吸浮动；暖光由 lighting.lights 的栈桥灯加色",
            },
            "description": "栈桥灯（木灯柱 + 方灯罩；白天不亮，夜里暖黄）",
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
                "speedPxPerSec": 5,
                "spanPx": 470,
                "note": "云影横移循环；spanPx 处回卷",
            },
            "description": "云影（半透明暗斑），晴/多云时缓慢横移",
        },
        {
            "id": "gulls",
            "layer": "EFFECTS",
            "z": 86,
            "src": "gull-1.png",
            "x": 40,
            "y": 24,
            "width": GULL_W,
            "height": GULL_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "BIRD",
                "bounds": {"x": 36, "y": 20, "width": 310, "height": 68},
                "periodMs": 26000,
                "count": 2,
                "seed": 11,
                "assetPattern": "gull-{n}.png",
                "note": "2 只海鸥低空盘旋（翅膀上举/下压两帧），路径确定性（core/animations.birdPath）",
            },
            "description": "海鸥 ×2（BIRD 层，两帧翅膀姿态）",
        },
        {
            "id": "phosphor",
            "layer": "EFFECTS",
            "z": 87,
            "src": "phosphor.png",
            "x": 0,
            "y": 0,
            "width": SCENE_W,
            "height": SCENE_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "opacityByMode": {"day": 0.0, "dusk": 0.25, "night": 1.0, "rain": 0.15},
            "animation": {
                "type": "TWINKLE",
                "periodMs": 2600,
                "amplitude": 0.28,
                "phase": 0.0,
                "note": "湿沙磷光呼吸闪烁；夜晚最亮",
            },
            "description": "湿沙磷光（薄荷色微光点，夜间/雨天可见）",
        },
        {
            "id": "beach-grass",
            "layer": "FOREGROUND",
            "z": 90,
            "src": "beach-grass.png",
            "x": 0,
            "y": 0,
            "width": SCENE_W,
            "height": SCENE_H,
            "anchor": "top-left",
            "blend": "normal",
            "opacity": 1.0,
            "animation": {
                "type": "SWAY",
                "axis": "x",
                "amplitudePx": 1,
                "periodMs": 5200,
                "phase": 0.1,
                "note": "底部沙滩草整体轻摆 1px",
            },
            "description": "前景沙滩草（底部草带 + 零星沙草，只压画面下缘）",
        },
    ]
    manifest["sky"] = {
        "assets": {
            "day": {
                "src": "sky-day.png",
                "phase": ["DAWN", "DAY"],
                "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                "description": "晴日天空：暖白 → 薄荷青渐变 + 太阳 + 淡云 + 海平线余晖",
            },
            "dusk": {
                "src": "sky-dusk.png",
                "phase": ["DUSK"],
                "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                "description": "黄昏天空：紫橙晚霞 + 半沉落日 + 珊瑚色云",
            },
            "night": {
                "src": "sky-night.png",
                "phase": ["NIGHT"],
                "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                "description": "夜晚天空：深蓝夜空 + 月亮 + 星点 + 薄云",
            },
            "rain": {
                "src": "sky-rain.png",
                "phase": ["DAWN", "DAY", "DUSK", "NIGHT"],
                "weather": ["RAIN", "SNOW", "METEOR"],
                "description": "阴雨天空：低灰云层 + 雨幕；METEOR 由 EFFECTS 流星粒子叠加",
            },
        },
        "resolve": [
            {
                "id": "rain",
                "when": {"weather": ["RAIN", "SNOW", "METEOR"], "phases": ["DAWN", "DAY", "DUSK", "NIGHT"]},
                "asset": "sky-rain.png",
                "priority": 100,
                "note": "雨雪共用阴雨天空",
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
        "byMode": {
            "day": "sky-day.png",
            "dusk": "sky-dusk.png",
            "night": "sky-night.png",
            "rain": "sky-rain.png",
        },
        "note": "sky 是整屏环境基底；顶部 22px 为可见天空，其下被远海/近海/沙覆盖",
    }
    manifest["parallax"] = {
        "reference": "camera",
        "layers": [
            {
                "id": "far-sea",
                "factorX": 1.0,
                "factorY": 1.0,
                "note": "只横向视差；海平线不随相机上下漂移",
            },
            {
                "id": "sailboat",
                "factorX": 1.0,
                "factorY": 1.0,
                "note": "中景帆船位移更快，与远海拉开纵深",
            },
        ],
        "stillFactor": 0,
        "note": "prefers-reduced-motion 时 stillFactor=0（不位移）",
    }
    manifest["water"] = {
        "frames": 3,
        "periodMs": 1500,
        "glint": {"periodMs": 2600, "amplitude": 0.25, "phase": 0.2},
        "shore": {"x": 0, "y": 78, "width": SCENE_W, "height": 34},
        "note": "M2 只做视觉水波/反光；海水交互 M3",
    }
    manifest["lighting"] = {
        "model": "additive",
        "composite": "ambient 先整屏罩色(over)，灯光用加色(add)叠在 LIGHTING 层",
        "previewTimeMs": PREVIEW_TIME_MS,
        "ambient": {
            "day": {"color": "#ffe3b8", "alpha": 0.05, "note": "海边晴日暖光（压低高光过曝）"},
            "dusk": {"color": "#ff9a66", "alpha": 0.15, "note": "黄昏橙金罩色"},
            "night": {"color": "#14203a", "alpha": 0.44, "note": "夜蓝罩色，靠月光/栈桥灯提亮"},
            "rain": {"color": "#7d97ab", "alpha": 0.25, "note": "雨天冷灰，降低饱和"},
        },
        "vignette": {
            "day": {"color": "#2a211b", "alpha": 0.07},
            "dusk": {"color": "#2a1c26", "alpha": 0.14},
            "night": {"color": "#0b1220", "alpha": 0.30},
            "rain": {"color": "#1d2a33", "alpha": 0.20},
        },
        "lights": [
            {
                "id": "pier-lamp",
                "kind": "POINT",
                "x": 336,
                "y": 127,
                "radius": 96,
                "color": {
                    "day": "#f2c14e",
                    "dusk": "#f2c14e",
                    "night": "#ffd27a",
                    "rain": "#ffd27a",
                },
                "intensity": {"day": 0.04, "dusk": 0.58, "night": 1.0, "rain": 0.82},
                "flicker": {"type": "breath", "periodMs": 3000, "amplitude": 0.06, "phase": 0.0},
                "note": "栈桥灯：17:00 后开灯，夜/雨最亮（与 pier-lamp.png 灯头位置对齐）",
            },
            {
                "id": "gate-lantern",
                "kind": "POINT",
                "x": 18,
                "y": 156,
                "radius": 52,
                "color": {
                    "day": "#f2c14e",
                    "dusk": "#f2c14e",
                    "night": "#ffd27a",
                    "rain": "#ffd27a",
                },
                "intensity": {"day": 0.02, "dusk": 0.34, "night": 0.62, "rain": 0.42},
                "flicker": {"type": "twinkle", "periodMs": 2400, "amplitude": 0.06, "phase": 0.35},
                "note": "归途门楣小灯，给左侧门户一点暖光锚点",
            },
            {
                "id": "moonbath",
                "kind": "AREA",
                "x": 0,
                "y": 0,
                "width": SCENE_W,
                "height": 110,
                "radius": 230,
                "color": {"day": "#9fb4d8", "dusk": "#9fb4d8", "night": "#9fb4d8", "rain": "#9fb4d8"},
                "intensity": {"day": 0.0, "dusk": 0.02, "night": 0.14, "rain": 0.0},
                "flicker": None,
                "note": "夜间海面月光提亮，避免上半屏死黑",
            },
            {
                "id": "sun-glint",
                "kind": "AREA",
                "x": 48,
                "y": 46,
                "width": 110,
                "height": 50,
                "radius": 140,
                "color": {"day": "#ffe6a3", "dusk": "#ffe6a3", "night": "#ffe6a3", "rain": "#ffe6a3"},
                "intensity": {"day": 0.13, "dusk": 0.0, "night": 0.0, "rain": 0.0},
                "flicker": None,
                "note": "晴日太阳在近海的暖色反光",
            },
            {
                "id": "sunset-glint",
                "kind": "AREA",
                "x": 196,
                "y": 44,
                "width": 132,
                "height": 52,
                "radius": 150,
                "color": {"day": "#ff9a66", "dusk": "#ff9a66", "night": "#ff9a66", "rain": "#ff9a66"},
                "intensity": {"day": 0.0, "dusk": 0.30, "night": 0.0, "rain": 0.0},
                "flicker": None,
                "note": "黄昏落日的人字夕照带（与 sky-dusk 的落日位置对齐）",
            },
            {
                "id": "moon-path",
                "kind": "AREA",
                "x": 158,
                "y": 44,
                "width": 72,
                "height": 52,
                "radius": 130,
                "color": {"day": "#9fb4d8", "dusk": "#9fb4d8", "night": "#9fb4d8", "rain": "#9fb4d8"},
                "intensity": {"day": 0.0, "dusk": 0.0, "night": 0.26, "rain": 0.04},
                "flicker": {"type": "twinkle", "periodMs": 3600, "amplitude": 0.10, "phase": 0.1},
                "note": "夜间月光海面反射带（与 sky-night 的月亮 x=192 对齐）",
            },
        ],
        "contactShadow": {
            "color": "#1a120e",
            "alpha": 0.24,
            "heightRatio": 0.20,
            "widthScale": 1.0,
            "offsetY": -2,
            "note": "户外道具落影；栈桥/礁石/长椅的影子已烘焙进各自 PNG",
        },
    }
    manifest["logic"] = {
        "entry": {"x": 1, "y": 10},
        "portals": [
            {
                "scene": "GARDEN",
                "x": 0,
                "y": 10,
                "gate": "gate-garden",
                "label": "回花园",
                "note": "左侧归途木门；与 WorldLayouts BEACH portal GARDEN(0,10) 对齐（视觉 x≈0..40, y≈140..192）",
            }
        ],
        "hotspots": [
            {"type": "WATCH_WAVES", "name": "看浪处", "x": 10, "y": 6},
            {"type": "COLLECT_SHELL", "name": "贝壳滩", "x": 15, "y": 10},
            {"type": "REST", "name": "海边歇脚处", "x": 9, "y": 12},
        ],
        "obstacles": [
            {"kind": "sea", "x": 0, "y": 0, "width": 24, "height": 6},
            {"kind": "pier", "x": 19, "y": 6, "width": 2, "height": 4},
            {"kind": "rocks", "x": 0, "y": 12, "width": 3, "height": 3},
        ],
        "note": "逻辑格由服务端 WorldLayouts 权威；本段只做视觉提示与 e2e 锚点（坐标 = 逻辑格左上）",
    }
    manifest["preview"] = {
        "weatherPreview": "phosphor",
        "timeMs": PREVIEW_TIME_MS,
        "dir": PREVIEW_DIR.replace("\\", "/"),
        "scale": PREVIEW_SCALE,
        "files": [f"beach-{mode}.png" for mode in MODES],
        "note": "预览 = layers.json 合成 + 灯光 + 天气近似粒子；游戏内粒子由 sceneFx 渲染",
    }
    return manifest


# --------------------------------------------------------------------------- 构建 / 主流程
def build_images() -> dict[str, Image.Image]:
    images: dict[str, Image.Image] = {}
    for mode in MODES:
        images[f"sky-{mode}.png"] = build_sky(mode).flatten()
    images["far-sea.png"] = build_far_sea().flatten()
    images["sailboat.png"] = build_sailboat().flatten()
    for frame in range(1, 4):
        images[f"sea-{frame}.png"] = build_sea(frame - 1).flatten()
    images["shore-foam.png"] = build_shore_foam().flatten()
    images["wet-sand.png"] = build_wet_sand().flatten()
    images["ground-sand.png"] = build_ground_sand().flatten()
    images["pier.png"] = build_pier().flatten()
    images["pier-lamp.png"] = build_pier_lamp().flatten()
    images["rocks.png"] = build_rocks().flatten()
    images["shells.png"] = build_shells().flatten()
    images["starfish.png"] = build_starfish().flatten()
    images["crab.png"] = build_crab().flatten()
    images["driftwood-bench.png"] = build_driftwood_bench().flatten()
    images["gate-garden.png"] = build_gate_garden().flatten()
    images["beach-grass.png"] = build_beach_grass().flatten()
    images["cloud-shadow.png"] = build_cloud_shadow().flatten()
    images["phosphor.png"] = build_phosphor().flatten()
    for variant in range(1, 3):
        images[f"gull-{variant}.png"] = build_gull(variant - 1).flatten()
    return images


def build_previews(manifest: dict) -> list[tuple[Image.Image, str, str]]:
    os.makedirs(os.path.join(oc.ROOT, PREVIEW_DIR), exist_ok=True)
    entries = []
    titles = {
        "day": ("BEACH · 晴日", "海面高光 / 白浪 / 海鸥视差 / 栈桥与淡色沙路"),
        "dusk": ("BEACH · 黄昏", "落日海平线 / 夕照带 / 栈桥灯提前亮"),
        "night": ("BEACH · 夜晚", "月光海面 / 栈桥灯 / 湿沙磷光 / 海鸥归巢"),
        "rain": ("BEACH · 雨天", "风浪线加密 / 雨幕 / 栈桥灯晕 / 冷灰罩色"),
    }
    for mode in MODES:
        scene = oc.compose_scene(SCENE_DIR, manifest, mode, PREVIEW_TIME_MS)
        path = oc.out_path(PREVIEW_DIR, f"beach-{mode}.png")
        title, subtitle = titles[mode]
        save_preview(scene, path, f"{title}  ·  24×16 / 384×256 vpx", subtitle)
        entries.append((scene, title, subtitle))
        print(f"  beach-{mode}.png  {PREVIEW_SCALE * SCENE_W}x{PREVIEW_SCALE * SCENE_H + 62}")
    return entries


def main() -> None:
    print("== BEACH 图层 ==")
    images = build_images()
    sizes = oc.save_all(SCENE_DIR, images)
    for name, (w, h) in sorted(sizes.items()):
        print(f"  {name:24s} {w:>3}x{h:<3}")
    manifest = build_manifest()
    oc.write_json(oc.out_path(SCENE_DIR, "layers.json"), manifest)
    print(
        f"  layers.json            {len(manifest['layers'])} 个图片图层 / "
        f"{len(manifest['lighting']['lights'])} 盏灯"
    )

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
