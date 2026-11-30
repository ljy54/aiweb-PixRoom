"""M2 户外（GARDEN / BEACH）正式像素素材公共库。

约定（见 docs/archive/scene-engine/2026-11-06-m2-scene-layers-contract.md）：

- 场景画布 384×256 vpx（24×16 格 × 16 vpx），输出 S=1（1 px = 1 vpx），客户端只做整数倍
  nearest 放大，所以这里不放大、不抗锯齿；
- 分层 PNG + layers.json v2：基础层 / 视差层 / 水体 / 可动件 / 前景 / 灯光；
- 全部程序化绘制，固定种子；同一脚本重复运行输出逐字节一致；
- 与 HOME 共用 A+C 语言：暖木棕 + 苔绿 + 米白 + 暖灯、1px 轮廓、左上受光。

本模块只放「可复用」的东西：绘制器、调色板、草木/道具原语、动画数学（与
frontend/src/scene/core/animations.ts 同式）、四时预览合成、layers.json 校验。
具体场景的构图在 garden_scene/generate.py、beach_scene/generate.py。
"""

from __future__ import annotations

import hashlib
import json
import math
import os
import random
import sys

from PIL import Image, ImageChops, ImageDraw, ImageFont

try:  # Windows 控制台默认 GBK，中文输出会乱码
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
except Exception:  # pragma: no cover - 仅影响控制台显示
    pass

# --------------------------------------------------------------------------- 常量

SCENE_W, SCENE_H = 384, 256
CELL = 16
GRID_W, GRID_H = SCENE_W // CELL, SCENE_H // CELL  # 24 x 16

# 相机契约：320×224 视口、默认偏移 (32,16)、平移 bounds 与 HOME 一致
CAMERA = {
    "viewport": {"width": 320, "height": 224},
    "default": {"x": 32, "y": 16},
    "bounds": {"minX": 0, "minY": 0, "maxX": 64, "maxY": 32},
    "scales": [2, 3, 4],
    "defaultScale": 3,
    "snap": "integer",
}

MODES = ("day", "dusk", "night", "rain")
MODE_PHASE = {"day": "DAY", "dusk": "DUSK", "night": "NIGHT", "rain": "DAY"}
MODE_WEATHER = {"day": "CLEAR", "dusk": "CLEAR", "night": "CLEAR", "rain": "RAIN"}

PREVIEW_SCALE = 4  # 预览 4x nearest（1536×1024）
PREVIEW_TIME_MS = 1200
PREVIEW_SLUG = "2026-11-06-m2-final"
PREVIEW_DIR = os.path.join("docs", "assets", PREVIEW_SLUG)


def find_root(start: str) -> str:
    """向上找到同时含 frontend / docs 的仓库根目录。"""
    cur = os.path.abspath(start)
    while True:
        if os.path.isdir(os.path.join(cur, "frontend")) and os.path.isdir(
            os.path.join(cur, "docs")
        ):
            return cur
        parent = os.path.dirname(cur)
        if parent == cur:
            raise SystemExit("找不到仓库根目录（需要同时存在 frontend/ 与 docs/）")
        cur = parent


ROOT = find_root(os.path.dirname(os.path.abspath(__file__)))


def out_path(*parts: str) -> str:
    """仓库内路径，并自动创建父目录。"""
    path = os.path.join(ROOT, *parts)
    parent = os.path.dirname(path)
    if parent:
        os.makedirs(parent, exist_ok=True)
    return path


# --------------------------------------------------------------------------- 调色板

# A+C 户外扩展色板：暖木棕 / 苔绿 / 米白 / 暖灯 + 水色 / 砂色 / 石色
P = {
    "ink": "#241a15",
    "ink_soft": "#33251d",
    # 木
    "wood_dark": "#3f2c20",
    "wood_deep": "#4a3122",
    "wood": "#6b4a30",
    "wood_warm": "#8a5a3b",
    "wood_light": "#a97a4e",
    "wood_hi": "#d9a76c",
    # 苔绿 / 草地
    "grass_deep": "#2f4d36",
    "grass_dark": "#3c5c40",
    "grass": "#4c724c",
    "grass_mid": "#588150",
    "grass_light": "#6d9a5e",
    "grass_hi": "#8ab472",
    "moss": "#93b07a",
    # 树冠 / 叶子
    "leaf_deep": "#223d2e",
    "leaf_dark": "#2c4c38",
    "leaf": "#3d6647",
    "leaf_mid": "#4e7a52",
    "leaf_light": "#678f5c",
    "leaf_hi": "#86a970",
    # 泥土 / 土路
    "dirt_dark": "#7a6446",
    "dirt": "#a08a63",
    "dirt_light": "#c0a980",
    "dirt_hi": "#d8c49a",
    "soil_dark": "#4d3a26",
    "soil": "#5f4a31",
    "soil_light": "#765c3d",
    # 水
    "water_deep": "#274e5d",
    "water_dark": "#2f6072",
    "water": "#3f7f8a",
    "water_mid": "#4f9599",
    "water_light": "#6fa9a4",
    "water_hi": "#a8dcd2",
    "water_foam": "#d9ece4",
    # 砂
    "sand_dark": "#ab9060",
    "sand": "#c8ae7c",
    "sand_light": "#dbc493",
    "sand_hi": "#efe0b6",
    "wet_sand": "#b49c72",
    "wet_sand_light": "#d3c092",
    # 米白 / 暖灯 / 点缀
    "cream": "#f4f1e8",
    "cream_hi": "#fffaf0",
    "cream_dim": "#d8cfbc",
    "gold": "#f2c14e",
    "gold_hi": "#ffe6a3",
    "gold_deep": "#c98f2e",
    "mint": "#8fd3c7",
    "mint_mid": "#6bb3a8",
    "mint_deep": "#4f8a82",
    "coral": "#dd7a68",
    "coral_deep": "#b4553f",
    "rose": "#d98fb0",
    "rose_deep": "#b06a8a",
    "blue": "#9fb4d8",
    "blue_deep": "#6d84a8",
    "purple": "#a98fc4",
    # 石头 / 礁石
    "stone_dark": "#4f5349",
    "stone": "#6d7263",
    "stone_light": "#8f9480",
    "stone_hi": "#b9bfa6",
    # 夜 / 海
    "night_deep": "#0b1428",
    "night": "#182642",
    "night_mid": "#2a3a56",
    "sea_deep": "#1f4354",
    "sea_dark": "#2c5c6a",
    "sea": "#3d7884",
    "sea_mid": "#4f9599",
    "sea_light": "#72b0ac",
    "sea_hi": "#b7e0d4",
    "sky_day": "#cfe4de",
    "sky_dusk": "#f0b07a",
    "sky_night": "#16223c",
    "sky_rain": "#8b9c9a",
}


def rgba(color: str, alpha: int = 255) -> tuple[int, int, int, int]:
    h = color.lstrip("#")
    return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), alpha


def hex_rgb(color: str) -> tuple[int, int, int]:
    return rgba(color)[:3]


def mix(a: str, b: str, t: float) -> str:
    """两色线性插值（t 夹到 0..1）。"""
    ta, tb = rgba(a), rgba(b)
    t = max(0.0, min(1.0, t))
    return "#%02x%02x%02x" % tuple(
        int(round(ta[i] + (tb[i] - ta[i]) * t)) for i in range(3)
    )


def shade(color: str, factor: float) -> str:
    rgb = rgba(color)[:3]
    return "#%02x%02x%02x" % tuple(min(255, max(0, int(round(c * factor)))) for c in rgb)


def clamp01(v: float) -> float:
    return max(0.0, min(1.0, v))


# --------------------------------------------------------------------------- 绘制器


class Canvas:
    """以 vpx 为坐标的全彩 RGBA 画布。

    origin 允许画布只覆盖场景的一部分（例如单件道具的包围盒、视差层的扩边框）：
    绘制时继续用场景绝对坐标，内部自动平移。
    """

    def __init__(self, w: int, h: int, fill: str | None = None, origin: tuple[int, int] = (0, 0)):
        self.w, self.h = w, h
        self.ox, self.oy = origin
        self.img = Image.new("RGBA", (w, h), rgba(fill) if fill else (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.img)
        self.ov = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        self.od = ImageDraw.Draw(self.ov)

    # -- 坐标 ---------------------------------------------------------------
    def _x(self, x: int) -> int:
        return x - self.ox

    def _y(self, y: int) -> int:
        return y - self.oy

    # -- 不透明 -------------------------------------------------------------
    def rect(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.d.rectangle(
            [self._x(x), self._y(y), self._x(x + w) - 1, self._y(y + h) - 1], fill=rgba(color, alpha)
        )

    def px(self, x, y, color, alpha=255):
        self.d.point((self._x(x), self._y(y)), fill=rgba(color, alpha))

    def hline(self, x, y, w, color, alpha=255):
        self.rect(x, y, w, 1, color, alpha)

    def vline(self, x, y, h, color, alpha=255):
        self.rect(x, y, 1, h, color, alpha)

    def line(self, pts, color, width=1, alpha=255):
        self.d.line(
            [(self._x(px), self._y(py)) for px, py in pts],
            fill=rgba(color, alpha),
            width=width,
        )

    def ellipse(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.d.ellipse(
            [self._x(x), self._y(y), self._x(x + w) - 1, self._y(y + h) - 1],
            fill=rgba(color, alpha),
        )

    def poly(self, pts, color, alpha=255):
        self.d.polygon([(self._x(px), self._y(py)) for px, py in pts], fill=rgba(color, alpha))

    # -- 半透明（独立 overlay，最后 flatten） ---------------------------------
    def orect(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.od.rectangle(
            [self._x(x), self._y(y), self._x(x + w) - 1, self._y(y + h) - 1], fill=rgba(color, alpha)
        )

    def opx(self, x, y, color, alpha=255):
        self.od.point((self._x(x), self._y(y)), fill=rgba(color, alpha))

    def ohline(self, x, y, w, color, alpha=255):
        self.orect(x, y, w, 1, color, alpha)

    def ovline(self, x, y, h, color, alpha=255):
        self.orect(x, y, 1, h, color, alpha)

    def oellipse(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.od.ellipse(
            [self._x(x), self._y(y), self._x(x + w) - 1, self._y(y + h) - 1],
            fill=rgba(color, alpha),
        )

    def opoly(self, pts, color, alpha=255):
        self.od.polygon([(self._x(px), self._y(py)) for px, py in pts], fill=rgba(color, alpha))

    # -- 特殊 ---------------------------------------------------------------
    def punch_rect(self, x, y, w, h):
        """挖成完全透明（窗洞 / 池塘水面让位）。"""
        if w <= 0 or h <= 0:
            return
        box = (self._x(x), self._y(y), self._x(x + w), self._y(y + h))
        self.img.paste((0, 0, 0, 0), box)
        self.ov.paste((0, 0, 0, 0), box)

    def punch_ellipse(self, x, y, w, h):
        """椭圆挖空（池塘：地面层让位给 WATER 层）。"""
        if w <= 0 or h <= 0:
            return
        mask = Image.new("L", (self.w, self.h), 0)
        ImageDraw.Draw(mask).ellipse(
            [self._x(x), self._y(y), self._x(x + w) - 1, self._y(y + h) - 1], fill=255
        )
        empty = Image.new("RGBA", (self.w, self.h), (0, 0, 0, 0))
        self.img = Image.composite(empty, self.img, mask)
        self.ov = Image.composite(empty, self.ov, mask)
        self.d = ImageDraw.Draw(self.img)
        self.od = ImageDraw.Draw(self.ov)

    def blit(self, other: "Canvas", x: int, y: int):
        """把另一块画布按场景坐标叠进本画布（同层合成用）。"""
        self.img.alpha_composite(other.flatten(), (self._x(x), self._y(y)))

    # -- 合成与输出 ---------------------------------------------------------
    def flatten(self) -> Image.Image:
        return Image.alpha_composite(self.img, self.ov)

    def save(self, path: str) -> Image.Image:
        img = self.flatten()
        img.save(path, optimize=True)
        return img


def new_layer(box: tuple[int, int, int, int], fill: str | None = None) -> Canvas:
    """按包围盒建一块场景坐标画布：box = (x, y, w, h)。"""
    x, y, w, h = box
    return Canvas(w, h, fill=fill, origin=(x, y))


def sprite(box: tuple[int, int, int, int], fill: str | None = None) -> Canvas:
    return new_layer(box, fill=fill)


# --------------------------------------------------------------------------- 纹理 / 地面

# 2x2 有序抖动点阵（用于像素风的柔和过渡，而不是模糊渐变）
BAYER2 = ((0, 2), (3, 1))


def dither_rect(cv: Canvas, x, y, w, h, color, seed, density=0.5):
    """按 2x2 Bayer 点阵铺一层带颗粒感的色块。"""
    rng = random.Random(seed)
    for yy in range(y, y + h):
        for xx in range(x, x + w):
            if (BAYER2[yy & 1][xx & 1] / 4) < density or rng.random() < density - 0.5:
                cv.px(xx, yy, color)


def speckle(cv: Canvas, x, y, w, h, colors, seed, density=0.05):
    rng = random.Random(seed)
    for _ in range(int(w * h * density)):
        xx = x + rng.randrange(max(1, w))
        yy = y + rng.randrange(max(1, h))
        cv.px(xx, yy, colors[rng.randrange(len(colors))])


def grass_field(
    cv: Canvas,
    x,
    y,
    w,
    h,
    seed,
    base=P["grass"],
    dark=P["grass_dark"],
    light=P["grass_light"],
    hi=P["grass_hi"],
    patch=P["grass_mid"],
    blades_div=36,
):
    """草地：底色 + 大块色斑（抖动边缘）+ 草叶 + 小簇。"""
    rng = random.Random(seed)
    cv.rect(x, y, w, h, base)
    # 大块深浅斑（对角线走向，读起来像被修剪过的草坪）
    patches = max(4, (w * h) // 5200)
    for i in range(patches):
        pw = rng.randint(30, 78)
        ph = rng.randint(16, 34)
        px0 = x + rng.randint(0, max(1, w - pw))
        py0 = y + rng.randint(0, max(1, h - ph))
        col = (patch, dark, light)[i % 3]
        for yy in range(py0, py0 + ph):
            for xx in range(px0, px0 + pw):
                inner = (
                    xx - px0 >= 4
                    and xx < px0 + pw - 4
                    and yy - py0 >= 3
                    and yy < py0 + ph - 3
                )
                if inner or rng.random() < 0.4:
                    cv.px(xx, yy, col)
    # 草叶：短竖线，左亮右暗
    blades = max(24, (w * h) // blades_div)
    for _ in range(blades):
        xx = x + rng.randrange(max(1, w))
        yy = y + rng.randrange(max(1, h))
        roll = rng.random()
        if roll < 0.45:
            cv.px(xx, yy, light)
            cv.px(xx, yy - 1, hi)
        elif roll < 0.8:
            cv.px(xx, yy, dark)
            cv.px(xx + 1, yy, dark)
        else:
            cv.px(xx, yy, patch)
    # 小簇（3~5 像素的草团）
    for _ in range(max(3, (w * h) // 2600)):
        cx = x + rng.randrange(max(1, w))
        cy = y + rng.randrange(max(1, h))
        for dx, dy, col in (
            (0, 0, dark),
            (1, 0, light),
            (0, -1, light),
            (2, 0, dark),
        ):
            cv.px(cx + dx, cy + dy, col)


def sand_field(cv: Canvas, x, y, w, h, seed, base=P["sand"]):
    """沙滩：底色 + 砂粒 + 风纹（不画整片扫描线，避免像噪声屏）。"""
    rng = random.Random(seed)
    cv.rect(x, y, w, h, base)
    for i in range(max(3, (w * h) // 7000)):
        pw = rng.randint(26, 70)
        ph = rng.randint(10, 24)
        px0 = x + rng.randint(0, max(1, w - pw))
        py0 = y + rng.randint(0, max(1, h - ph))
        col = (P["sand_light"], P["sand_dark"])[i % 2]
        for yy in range(py0, py0 + ph):
            for xx in range(px0, px0 + pw):
                if rng.random() < 0.35:
                    cv.px(xx, yy, col)
    grains = int(w * h * 0.035)
    for _ in range(grains):
        xx = x + rng.randrange(max(1, w))
        yy = y + rng.randrange(max(1, h))
        cv.px(xx, yy, (P["sand_hi"], P["sand_dark"], P["sand_light"])[rng.randrange(3)])


def path_ribbon(
    cv: Canvas,
    points,
    width,
    seed,
    base=P["dirt"],
    light=P["dirt_light"],
    dark=P["dirt_dark"],
    hi=P["dirt_hi"],
):
    """沿折线铺一条土路：圆形刷子 -> 深色路缘 -> 碎石/亮斑。"""
    rng = random.Random(seed)
    cells: set[tuple[int, int]] = set()
    r = width / 2.0
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        steps = int(max(abs(x1 - x0), abs(y1 - y0))) + 1
        for s in range(steps + 1):
            t = s / steps
            cx = x0 + (x1 - x0) * t
            cy = y0 + (y1 - y0) * t
            for yy in range(int(cy - r) - 1, int(cy + r) + 2):
                for xx in range(int(cx - r) - 1, int(cx + r) + 2):
                    dx = xx + 0.5 - cx
                    dy = yy + 0.5 - cy
                    if dx * dx + dy * dy <= (r + 0.2) ** 2:
                        cells.add((xx, yy))
    for xx, yy in cells:
        cv.px(xx, yy, base)
    # 路缘：外侧 1px 深色，让草地与土路分开（1px 轮廓规则）
    for xx, yy in cells:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if (xx + dx, yy + dy) not in cells:
                cv.px(xx + dx, yy + dy, dark)
    # 中央被踩出的浅色带 + 碎石
    cells_list = sorted(cells)
    for _ in range(max(40, len(cells_list) // 5)):
        xx, yy = cells_list[rng.randrange(len(cells_list))]
        if rng.random() < 0.5:
            cv.px(xx, yy, light)
        else:
            cv.px(xx, yy, dark)
    for _ in range(max(12, len(cells_list) // 22)):
        xx, yy = cells_list[rng.randrange(len(cells_list))]
        roll = rng.random()
        if roll < 0.45:
            cv.hline(xx, yy, 2, light)
            cv.px(xx, yy - 1, hi)
        elif roll < 0.8:
            cv.hline(xx, yy, 2, dark)
        else:
            cv.px(xx, yy, P["stone_light"])
    return cells


# --------------------------------------------------------------------------- 草木


def canopy(
    cv: Canvas,
    cx: float,
    cy: float,
    rx: float,
    ry: float,
    seed: int,
    deep=P["leaf_dark"],
    mid=P["leaf"],
    light=P["leaf_light"],
    hi=P["leaf_hi"],
    outline=P["ink"],
):
    """树冠：多个椭圆簇 -> 轮廓 -> 暗部 -> 中间色 -> 左上高光 + 叶簇碎点。"""
    rng = random.Random(seed)
    blobs = []
    for _ in range(9):
        ang = rng.random() * math.tau
        dist = rng.uniform(0.15, 0.72)
        bx = cx + math.cos(ang) * rx * dist
        by = cy + math.sin(ang) * ry * dist * 0.9
        brx = rx * rng.uniform(0.34, 0.52)
        bry = ry * rng.uniform(0.34, 0.52)
        blobs.append((bx, by, brx, bry))
    blobs.append((cx, cy, rx * 0.62, ry * 0.62))
    # 1px 轮廓：所有椭圆外扩 1px 画 ink
    for bx, by, brx, bry in blobs:
        cv.ellipse(
            round(bx - brx - 1), round(by - bry - 1), round(brx * 2 + 2), round(bry * 2 + 2), outline
        )
    # 暗部
    for bx, by, brx, bry in blobs:
        cv.ellipse(round(bx - brx), round(by - bry), round(brx * 2), round(bry * 2), deep)
    # 中间色（整体右上偏移一点点，制造体积）
    for bx, by, brx, bry in blobs[:-1]:
        cv.ellipse(
            round(bx - brx + 1), round(by - bry + 1), round(brx * 1.82), round(bry * 1.82), mid
        )
    # 左上受光色
    for bx, by, brx, bry in blobs[:4]:
        cv.ellipse(
            round(bx - brx * 0.85 + 1),
            round(by - bry * 0.9 + 1),
            round(brx * 1.25),
            round(bry * 1.15),
            light,
        )
    # 高光叶簇 / 暗部缝隙：打散“平圆”
    for _ in range(16):
        bx, by = _random_in_ellipse(rng, cx, cy, rx * 0.78, ry * 0.72)
        roll = rng.random()
        if roll < 0.34:
            cv.px(int(bx), int(by), hi)
            if rng.random() < 0.4:
                cv.px(int(bx) + 1, int(by), hi)
        elif roll < 0.62:
            cv.px(int(bx), int(by), light)
        else:
            cv.px(int(bx), int(by), deep)
    # 底部垂叶：几簇叶尖，让树冠下缘不整齐
    for _ in range(5):
        bx = cx + rng.uniform(-rx * 0.7, rx * 0.7)
        by = cy + ry * rng.uniform(0.55, 0.95)
        cv.px(int(bx), int(by), outline)
        cv.px(int(bx), int(by) - 1, deep)
        cv.px(int(bx) + 1, int(by), light)


def _random_in_ellipse(rng: random.Random, cx, cy, rx, ry) -> tuple[float, float]:
    while True:
        dx = rng.uniform(-1, 1)
        dy = rng.uniform(-1, 1)
        if dx * dx + dy * dy <= 1.0:
            return cx + dx * rx, cy + dy * ry


def trunk(cv: Canvas, cx: int, base_y: int, height: int, width: int, seed: int):
    """树干 + 根部 + 树皮纹理（左上受光）。"""
    rng = random.Random(seed)
    top_y = base_y - height
    # 轮廓
    cv.rect(cx - width // 2 - 1, top_y - 1, width + 2, height + 2, P["ink"])
    # 根部外扩
    cv.ellipse(cx - width, base_y - 5, width * 2, 8, P["ink"])
    cv.ellipse(cx - width + 1, base_y - 5, width * 2 - 2, 6, P["wood_dark"])
    # 主干
    cv.rect(cx - width // 2, top_y, width, height, P["wood"])
    cv.rect(cx - width // 2, top_y, max(1, width // 3), height, P["wood_warm"])
    cv.rect(cx - width // 2, top_y, 1, height, P["wood_light"])
    cv.rect(cx + width // 2 - 1, top_y, 1, height, P["wood_dark"])
    # 树皮纹理：短横纹 + 节疤
    for _ in range(max(4, height // 8)):
        yy = top_y + rng.randrange(max(1, height))
        cv.hline(cx - width // 2 + rng.randint(0, 1), yy, rng.randint(2, max(2, width - 1)), P["wood_deep"])
    for _ in range(max(2, height // 16)):
        yy = top_y + rng.randrange(max(1, height - 3))
        cv.rect(cx - width // 2 + 1, yy, 2, 3, P["wood_dark"])
        cv.px(cx, yy + 1, P["wood_light"])
    # 根部亮线
    cv.hline(cx - width + 2, base_y - 4, width * 2 - 4, P["wood_light"])
    return top_y


def big_tree(
    cv: Canvas,
    cx: int,
    base_y: int,
    trunk_h: int,
    crown_rx: int,
    crown_ry: int,
    seed: int,
    trunk_w: int = 9,
):
    """花园主树：树干 + 两根分枝 + 分层树冠。"""
    rng = random.Random(seed)
    top = trunk(cv, cx, base_y, trunk_h, trunk_w, seed)
    crown_cy = top - int(crown_ry * 0.55)
    # 分枝（先画、被树冠压住根部）
    cv.line([(cx - 1, top + 6), (cx - crown_rx // 2, top - crown_ry // 3)], P["ink"], 3)
    cv.line([(cx - 1, top + 6), (cx - crown_rx // 2, top - crown_ry // 3)], P["wood"], 1)
    cv.line([(cx + 1, top + 2), (cx + crown_rx // 2, top - crown_ry // 2)], P["ink"], 3)
    cv.line([(cx + 1, top + 2), (cx + crown_rx // 2, top - crown_ry // 2)], P["wood_warm"], 1)
    # 主冠 + 两侧辅冠（层次）
    canopy(cv, cx, crown_cy, crown_rx, crown_ry, seed + 1)
    canopy(
        cv,
        cx - crown_rx * 0.72,
        crown_cy + crown_ry * 0.30,
        crown_rx * 0.52,
        crown_ry * 0.55,
        seed + 2,
    )
    canopy(
        cv,
        cx + crown_rx * 0.70,
        crown_cy + crown_ry * 0.24,
        crown_rx * 0.50,
        crown_ry * 0.52,
        seed + 3,
    )
    canopy(cv, cx - crown_rx * 0.28, crown_cy - crown_ry * 0.55, crown_rx * 0.46, crown_ry * 0.45, seed + 4)
    # 树冠下的暗部（让树干有纵深）
    cv.ellipse(
        cx - crown_rx // 2,
        crown_cy + crown_ry // 2,
        crown_rx,
        max(6, crown_ry // 2),
        P["leaf_deep"],
    )
    for _ in range(9):
        cv.px(
            cx + rng.randint(-crown_rx // 2, crown_rx // 2),
            crown_cy + crown_ry // 2 + rng.randint(0, max(1, crown_ry // 2)),
            P["leaf_dark"],
        )


def bush(
    cv: Canvas,
    cx: int,
    cy: int,
    rx: int,
    ry: int,
    seed: int,
    berry: str | None = None,
    deep=P["leaf_dark"],
    mid=P["leaf"],
    light=P["leaf_light"],
):
    """圆灌木：轮廓 + 三层明暗 + 果/花点。"""
    rng = random.Random(seed)
    blobs = [
        (cx, cy, rx, ry),
        (cx - rx * 0.55, cy + ry * 0.25, rx * 0.55, ry * 0.7),
        (cx + rx * 0.6, cy + ry * 0.2, rx * 0.5, ry * 0.65),
    ]
    for bx, by, brx, bry in blobs:
        cv.ellipse(
            round(bx - brx - 1), round(by - bry - 1), round(brx * 2 + 2), round(bry * 2 + 2), P["ink"]
        )
    for bx, by, brx, bry in blobs:
        cv.ellipse(round(bx - brx), round(by - bry), round(brx * 2), round(bry * 2), deep)
    for bx, by, brx, bry in blobs:
        cv.ellipse(
            round(bx - brx + 1), round(by - bry + 1), round(brx * 1.8), round(bry * 1.8), mid
        )
    for bx, by, brx, bry in blobs[:2]:
        cv.ellipse(
            round(bx - brx * 0.8 + 1),
            round(by - bry * 0.85 + 1),
            round(brx * 1.2),
            round(bry * 1.05),
            light,
        )
    for _ in range(7):
        bx, by = _random_in_ellipse(rng, cx, cy, rx * 0.8, ry * 0.7)
        cv.px(int(bx), int(by), light if rng.random() < 0.6 else P["leaf_hi"])
    if berry:
        for _ in range(4):
            bx, by = _random_in_ellipse(rng, cx, cy, rx * 0.6, ry * 0.5)
            cv.px(int(bx), int(by), berry)
            cv.px(int(bx) + 1, int(by), shade(berry, 0.8))
    # 落影
    cv.oellipse(cx - rx - 2, cy + ry - 2, rx * 2 + 4, max(4, ry // 2), P["leaf_deep"], 90)


def flower_cluster(cv: Canvas, cx: int, cy: int, seed: int, palette, scale: int = 1, stem_h: int = 4):
    """一株小花：茎 + 叶 + 2~4px 花头（1px 轮廓感靠深色花芯/叶片分层）。"""
    rng = random.Random(seed)
    top_y = cy - stem_h
    cv.vline(cx, top_y, stem_h, P["leaf_dark"])
    if scale <= 1 and rng.random() < 0.7:
        cv.px(cx - 1, cy - 2, P["leaf"])
        cv.px(cx + 1, cy - 3, P["leaf"])
    color = palette[rng.randrange(len(palette))]
    if rng.random() < 0.35 and scale >= 2:
        # 小雏菊：米白花瓣 + 金心
        cv.hline(cx - 1, top_y, 3, P["cream"])
        cv.px(cx, top_y - 1, P["cream_hi"])
        cv.px(cx, top_y + 1, P["gold"])
        cv.px(cx - 1, top_y + 1, P["leaf"])
    else:
        cv.px(cx, top_y - 1, color)
        cv.px(cx - 1, top_y, color)
        cv.px(cx + 1, top_y, shade(color, 0.82))
        cv.px(cx, top_y, P["gold_hi"])
    if scale >= 2:
        cv.px(cx, top_y + 1, P["leaf_dark"])


def planter_bed(
    cv: Canvas,
    x: int,
    y: int,
    w: int,
    h: int,
    seed: int,
    palette,
    flowers_per_row: int = 9,
):
    """木边花圃：外框木条 + 泥土 + 两排花（后排高、前排矮）。"""
    rng = random.Random(seed)
    # 木框（1px 轮廓）
    cv.rect(x, y, w, h, P["ink"])
    cv.rect(x + 1, y + 1, w - 2, h - 2, P["wood"])
    cv.rect(x + 1, y + 1, w - 2, 2, P["wood_light"])
    cv.rect(x + 1, y + h - 3, w - 2, 2, P["wood_dark"])
    cv.rect(x + 1, y + 1, 2, h - 2, P["wood_warm"])
    cv.rect(x + w - 3, y + 1, 2, h - 2, P["wood_dark"])
    # 木纹
    for i in range(0, w - 6, 9):
        cv.vline(x + 3 + i, y + 3, h - 6, P["wood_deep"])
    # 泥土
    cv.rect(x + 4, y + 5, w - 8, h - 9, P["soil_dark"])
    speckle(cv, x + 5, y + 6, w - 10, h - 11, (P["soil"], P["soil_light"]), seed + 1, 0.10)
    # 后排花（高）
    back_y = y + 6
    step = max(5, (w - 12) // flowers_per_row)
    for i in range(flowers_per_row):
        cx = x + 7 + i * step
        flower_cluster(cv, cx, back_y + 2, seed + 10 + i, palette, scale=2, stem_h=5)
    # 前排花（矮，填满）
    for i in range(flowers_per_row - 1):
        cx = x + 9 + i * step + rng.randint(-1, 1)
        flower_cluster(cv, cx, y + h - 5, seed + 40 + i, palette, scale=1, stem_h=3)
    # 苗/嫩叶
    for _ in range(max(3, w // 18)):
        cx = x + rng.randint(6, w - 6)
        cy = y + h - 6
        cv.px(cx, cy, P["leaf_light"])
        cv.px(cx + 1, cy - 1, P["leaf"])


def reeds(cv: Canvas, cx: int, base_y: int, count: int, seed: int, height: int = 14):
    """池塘边的芦苇/香蒲。"""
    rng = random.Random(seed)
    for _ in range(count):
        x = cx + rng.randint(-3, 3)
        h = height + rng.randint(-4, 6)
        lean = rng.choice((-1, 0, 1))
        for i in range(h):
            xx = x + (lean if i > h * 0.6 else 0)
            yy = base_y - i
            col = P["grass_light"] if i > h * 0.5 else P["grass"]
            cv.px(xx, yy, col)
        # 香蒲穗
        if rng.random() < 0.55:
            cv.rect(x + lean - 1, base_y - h - 3, 2, 4, P["wood_dark"])
            cv.px(x + lean - 1, base_y - h - 3, P["wood_light"])


# --------------------------------------------------------------------------- 道具


def bench(cv: Canvas, x: int, y: int, w: int, seed: int):
    """花园长椅：靠背 + 坐板 + 扶手 + 腿；y 为坐板顶。"""
    rng = random.Random(seed)
    # 落影
    cv.oellipse(x - 3, y + 12, w + 6, 6, P["leaf_deep"], 110)
    # 靠背
    cv.rect(x, y - 11, w, 12, P["ink"])
    cv.rect(x + 1, y - 10, w - 2, 10, P["wood"])
    cv.rect(x + 1, y - 10, w - 2, 2, P["wood_light"])
    cv.rect(x + 1, y - 4, w - 2, 2, P["wood_warm"])
    for i in range(3, w - 4, 9):
        cv.vline(x + i, y - 9, 8, P["wood_deep"])
    # 坐板
    cv.rect(x - 1, y, w + 2, 5, P["ink"])
    cv.rect(x, y + 1, w, 3, P["wood_light"])
    cv.rect(x, y + 1, w, 1, P["wood_hi"])
    cv.rect(x, y + 3, w, 1, P["wood"])
    # 扶手
    cv.rect(x - 3, y - 3, 4, 5, P["wood_dark"])
    cv.rect(x + w - 1, y - 3, 4, 5, P["wood_dark"])
    cv.px(x - 2, y - 4, P["wood_hi"])
    cv.px(x + w, y - 4, P["wood_hi"])
    # 腿
    cv.rect(x + 2, y + 5, 3, 9, P["ink"])
    cv.rect(x + 3, y + 5, 2, 8, P["wood_dark"])
    cv.rect(x + w - 5, y + 5, 3, 9, P["ink"])
    cv.rect(x + w - 4, y + 5, 2, 8, P["wood_dark"])
    cv.rect(x + 2, y + 13, 3, 2, P["wood_deep"])
    cv.rect(x + w - 5, y + 13, 3, 2, P["wood_deep"])
    # 木纹
    for _ in range(w // 8):
        xx = x + rng.randrange(max(1, w - 2))
        cv.px(xx, y + 2, P["wood_hi"] if rng.random() < 0.5 else P["wood_deep"])


def lantern_post(cv: Canvas, x: int, base_y: int, seed: int, height: int = 30, lit: bool = True):
    """花园灯笼：木柱 + 小屋顶 + 暖玻璃灯头；x 为柱中心，base_y 为柱底。"""
    rng = random.Random(seed)
    head_y = base_y - height
    # 底部石座
    cv.ellipse(x - 6, base_y - 3, 12, 5, P["ink"])
    cv.ellipse(x - 5, base_y - 3, 10, 4, P["stone"])
    cv.hline(x - 4, base_y - 2, 8, P["stone_light"])
    # 柱
    cv.rect(x - 2, head_y, 4, height, P["ink"])
    cv.rect(x - 1, head_y, 2, height, P["wood_dark"])
    cv.rect(x - 1, head_y, 1, height, P["wood_warm"])
    # 柱上小横档
    cv.rect(x - 3, head_y + 9, 6, 2, P["wood_deep"])
    cv.hline(x - 2, head_y + 9, 4, P["wood_light"])
    # 灯头：木框 + 玻璃
    glass = P["gold_hi"] if lit else P["cream_dim"]
    cv.rect(x - 6, head_y - 8, 12, 9, P["ink"])
    cv.rect(x - 5, head_y - 7, 10, 7, P["wood_deep"])
    cv.rect(x - 4, head_y - 6, 8, 5, glass)
    if lit:
        cv.rect(x - 3, head_y - 6, 2, 3, P["cream_hi"])
        cv.px(x + 1, head_y - 5, P["gold"])
    else:
        cv.rect(x - 3, head_y - 6, 2, 3, P["cream"])
    # 小屋顶 + 顶珠
    cv.rect(x - 7, head_y - 11, 14, 3, P["ink"])
    cv.rect(x - 6, head_y - 11, 12, 2, P["wood_dark"])
    cv.hline(x - 6, head_y - 11, 12, P["wood_dark"])
    cv.px(x - 7, head_y - 9, P["wood_dark"])
    cv.px(x + 6, head_y - 9, P["wood_dark"])
    cv.rect(x - 1, head_y - 13, 2, 2, P["ink"])
    cv.px(x - 1, head_y - 13, P["wood_light"])
    # 白天不点灯时，玻璃偏冷
    return (x, head_y - 4)


def fence_row(cv: Canvas, x0: int, x1: int, base_y: int, seed: int, step: int = 26):
    """顶部木栅栏：两根横杆 + 立柱（带 1px 轮廓与左上高光）。"""
    rng = random.Random(seed)
    rail_hi = P["wood_light"]
    # 横杆（先画，柱子压在上面）
    for ry in (base_y - 29, base_y - 20):
        cv.hline(x0, ry, x1 - x0, P["ink"])
        cv.hline(x0, ry + 1, x1 - x0, P["wood_warm"])
        cv.hline(x0, ry + 2, x1 - x0, P["wood"])
        cv.hline(x0, ry + 3, x1 - x0, rail_hi)
        cv.hline(x0, ry + 4, x1 - x0, P["wood_dark"])
    # 立柱
    xx = x0 - 8
    i = 0
    while xx < x1:
        post_h = 32 + rng.choice((0, 0, 1, -1))
        top = base_y - post_h
        cv.rect(xx, top, 5, post_h, P["ink"])
        cv.rect(xx + 1, top + 1, 3, post_h - 1, P["wood"])
        cv.rect(xx + 1, top + 1, 1, post_h - 1, P["wood_light"])
        cv.px(xx + 1, top + 1, P["wood_hi"])
        cv.vline(xx + 3, top + 2, post_h - 2, P["wood_deep"])
        # 柱顶斜面
        cv.px(xx + 2, top, P["ink"])
        cv.px(xx + 2, top - 1, P["wood_light"])
        # 藤蔓/小花
        if i % 3 == 1:
            cv.vline(xx + 4, top + 6, 7, P["leaf"])
            cv.px(xx + 5, top + 8, P["leaf_light"])
            cv.px(xx + 5, top + 12, P["rose"] if i % 2 else P["cream"])
            cv.px(xx + 6, top + 13, P["leaf_dark"])
        xx += step
        i += 1
    # 地面接缝的草影
    for _ in range(26):
        gx = x0 + rng.randrange(1, max(2, x1 - x0))
        cv.px(gx, base_y - rng.randint(0, 2), P["grass_deep"])


# --------------------------------------------------------------------------- 水


def pond_water(
    cv: Canvas,
    cx: int,
    cy: int,
    rx: int,
    ry: int,
    frame: int,
    seed: int,
):
    """池塘水面（单帧）：椭圆分带 + 会移动的涟漪 + 固定睡莲。"""
    rng = random.Random(seed + frame)
    # 椭圆分带：外深内浅（俯视池塘，中间受光）
    bands = (
        (1.00, P["water_deep"]),
        (0.92, P["water_dark"]),
        (0.80, P["water"]),
        (0.64, P["water_mid"]),
        (0.44, P["water_light"]),
    )
    for scale, color in bands:
        cv.ellipse(
            round(cx - rx * scale),
            round(cy - ry * scale),
            round(rx * 2 * scale),
            round(ry * 2 * scale),
            color,
        )
    # 分带之间用 2x2 抖动打散硬边（像素风过渡）
    for scale, color in (bands[1], bands[2], bands[3]):
        pass
    # 涟漪：3 条波状亮线，帧间错位（frame 0/1/2 相位差 1/3 周期）
    phase = frame / 3.0
    for row in range(3):
        base_y = cy - ry * 0.42 + row * ry * 0.40
        for step in range(-rx + 8, rx - 8, 2):
            t = (step + rx) / (rx * 2)
            wave = math.sin(t * math.tau * 1.4 + phase * math.tau + row * 1.7) * 2.0
            xx = cx + step
            yy = int(base_y + wave)
            if (step // 2 + row + frame) % 5 == 0:
                cv.px(xx, yy, P["water_hi"])
            elif (step // 2 + frame) % 3 == 0:
                cv.px(xx, yy, P["water_light"])
    # 高光碎点（随帧移动）
    for i in range(14):
        ang = (i * 2.399 + phase * math.tau) % math.tau
        rr = 0.25 + (i % 5) * 0.13
        xx = int(cx + math.cos(ang) * rx * rr)
        yy = int(cy + math.sin(ang) * ry * rr)
        cv.px(xx, yy, P["water_foam"] if i % 3 == 0 else P["water_hi"])
    # 睡莲（固定，三帧一致）：叶子 + 粉色花
    pads = (
        (cx - rx * 0.52, cy - ry * 0.10, 13, 8),
        (cx + rx * 0.34, cy + ry * 0.30, 12, 7),
        (cx - rx * 0.10, cy + ry * 0.48, 10, 6),
        (cx + rx * 0.55, cy - ry * 0.34, 9, 5),
    )
    for px, py, pw, ph in pads:
        cv.ellipse(int(px), int(py), pw, ph, P["leaf_deep"])
        cv.ellipse(int(px) + 1, int(py) + 1, pw - 2, ph - 2, P["leaf"])
        cv.ellipse(int(px) + 2, int(py) + 1, pw - 5, ph - 3, P["leaf_light"])
        cv.px(int(px) + pw // 2, int(py), P["water_dark"])  # 叶缺口
    # 睡莲花
    fx, fy = int(cx - rx * 0.52) + 5, int(cy - ry * 0.10) - 3
    cv.px(fx, fy, P["rose"])
    cv.px(fx - 1, fy + 1, P["rose"])
    cv.px(fx + 1, fy + 1, P["rose_deep"])
    cv.px(fx, fy + 1, P["gold_hi"])
    # 池边阴影（内圈）
    cv.oellipse(cx - rx + 2, cy - ry + 2, rx * 2 - 4, ry * 2 - 4, P["water_deep"], 40)


def pond_glint(cv: Canvas, cx: int, cy: int, rx: int, ry: int, seed: int):
    """池面反光层（WAVE 上下摆动）：亮色短线 + 月光/日光反射带。"""
    rng = random.Random(seed)
    for row in range(5):
        base_y = cy - ry * 0.55 + row * ry * 0.28
        for _ in range(5):
            xx = int(cx + rng.uniform(-rx * 0.7, rx * 0.7))
            yy = int(base_y + rng.uniform(-2, 2))
            w = rng.randint(2, 5)
            cv.hline(xx, yy, w, P["water_foam"] if rng.random() < 0.45 else P["water_hi"])
            if rng.random() < 0.3:
                cv.px(xx, yy - 1, P["cream_hi"])


# --------------------------------------------------------------------------- 海边元素


def seagull_sprite(variant: int) -> Canvas:
    """海鸥 sprite（12×8）：variant 0 翅膀上举 / 1 平展 / 2 下压。"""
    cv = Canvas(12, 8)
    body = P["cream"]
    body_hi = P["cream_hi"]
    tip = P["stone_light"]
    # 身体
    cv.hline(4, 4, 4, body)
    cv.px(8, 3, body_hi)
    cv.px(3, 4, body)
    cv.px(8, 4, body)
    if variant == 0:
        cv.line([(4, 4), (1, 1)], body, 1)
        cv.line([(7, 4), (10, 1)], body, 1)
        cv.px(1, 1, tip)
        cv.px(10, 1, tip)
    elif variant == 1:
        cv.line([(4, 4), (0, 3)], body)
        cv.line([(7, 4), (11, 3)], body)
        cv.px(0, 3, tip)
        cv.px(11, 3, tip)
    else:
        cv.line([(4, 4), (1, 6)], body)
        cv.line([(7, 4), (10, 6)], body)
        cv.px(1, 6, tip)
        cv.px(10, 6, tip)
    cv.px(9, 4, P["gold"])  # 喙
    return cv


def butterfly_sprite(variant: int) -> Canvas:
    """蝴蝶 sprite（9×7）：两组翅膀 + 触角。"""
    cv = Canvas(9, 7)
    wing = P["coral"] if variant % 2 == 0 else P["gold"]
    wing_hi = P["rose"] if variant % 2 == 0 else P["gold_hi"]
    cv.px(3, 3, P["ink"])
    cv.px(4, 3, P["ink"])
    cv.px(3, 4, P["ink_soft"])
    cv.px(4, 4, P["ink_soft"])
    # 翅膀
    cv.rect(0, 2, 3, 3, wing)
    cv.rect(6, 2, 3, 3, wing)
    cv.px(1, 2, wing_hi)
    cv.px(7, 2, wing_hi)
    cv.px(2, 4, shade(wing, 0.8))
    cv.px(6, 4, shade(wing, 0.8))
    cv.px(2, 1, P["cream"])
    cv.px(6, 1, P["cream"])
    # 触角
    cv.px(3, 2, P["ink_soft"])
    cv.px(5, 2, P["ink_soft"])
    return cv


def rocks_cluster(cv: Canvas, x: int, y: int, seed: int, scale: float = 1.0):
    """礁石群：2~4 块圆石，1px 轮廓、湿面高光、苔藓。"""
    rng = random.Random(seed)
    blobs = [
        (x + 18 * scale, y + 20 * scale, 20 * scale, 14 * scale),
        (x + 40 * scale, y + 26 * scale, 15 * scale, 11 * scale),
        (x + 8 * scale, y + 34 * scale, 13 * scale, 9 * scale),
        (x + 30 * scale, y + 8 * scale, 11 * scale, 8 * scale),
    ]
    for bx, by, brx, bry in blobs:
        cv.ellipse(round(bx - brx - 1), round(by - bry - 1), round(brx * 2 + 2), round(bry * 2 + 2), P["ink"])
    for bx, by, brx, bry in blobs:
        cv.ellipse(round(bx - brx), round(by - bry), round(brx * 2), round(bry * 2), P["stone_dark"])
    for bx, by, brx, bry in blobs:
        cv.ellipse(
            round(bx - brx + 1), round(by - bry + 1), round(brx * 1.75), round(bry * 1.6), P["stone"]
        )
        cv.ellipse(
            round(bx - brx * 0.6 + 1),
            round(by - bry * 0.7 + 1),
            round(brx * 0.9),
            round(bry * 0.7),
            P["stone_light"],
        )
        cv.hline(round(bx - brx * 0.4), round(by - bry * 0.55), round(brx * 0.6), P["stone_hi"])
    # 苔藓与裂纹
    for _ in range(10):
        bx = x + rng.uniform(6 * scale, 54 * scale)
        by = y + rng.uniform(6 * scale, 38 * scale)
        if rng.random() < 0.5:
            cv.px(int(bx), int(by), P["leaf_light"])
            cv.px(int(bx) + 1, int(by), P["moss"])
        else:
            cv.px(int(bx), int(by), P["stone_dark"])
    # 水线
    cv.oellipse(x + 4, y + 42 * scale, 54 * scale, 6, P["water_dark"], 120)


def shell_scatter(cv: Canvas, x: int, y: int, w: int, h: int, seed: int, count: int = 14):
    """贝壳 / 海星 / 小螃蟹（湿沙与干沙交界）。"""
    rng = random.Random(seed)
    for _ in range(count):
        sx = x + rng.randrange(max(1, w))
        sy = y + rng.randrange(max(1, h))
        kind = rng.randrange(5)
        if kind == 0:  # 扇贝
            cv.ellipse(sx, sy, 5, 4, P["cream"])
            cv.hline(sx + 1, sy, 3, P["cream_hi"])
            cv.px(sx + 2, sy + 3, P["cream_dim"])
            cv.px(sx + 4, sy + 1, P["dirt_light"])
        elif kind == 1:  # 螺旋壳
            cv.ellipse(sx, sy, 4, 4, P["cream_dim"])
            cv.px(sx + 1, sy + 1, P["cream"])
            cv.px(sx + 2, sy + 2, P["dirt_light"])
        elif kind == 2:  # 海星
            star = P["coral"]
            cv.px(sx + 1, sy, star)
            cv.hline(sx, sy + 1, 5, star)
            cv.px(sx + 2, sy + 2, shade(star, 0.85))
            cv.px(sx + 1, sy + 1, P["gold"])
        elif kind == 3:  # 粉色小贝壳
            cv.ellipse(sx, sy, 4, 3, P["rose"])
            cv.px(sx + 1, sy, P["cream_hi"])
        else:  # 小石子
            cv.hline(sx, sy, 2, P["stone_light"])
            cv.px(sx, sy + 1, P["stone"])
    # 小螃蟹（固定位置，海星附近）
    cx, cy = x + w // 3, y + h // 2
    cv.ellipse(cx, cy, 6, 4, P["coral_deep"])
    cv.px(cx + 1, cy, P["coral"])
    cv.px(cx + 1, cy - 1, P["ink"])
    cv.px(cx + 4, cy - 1, P["ink"])
    cv.px(cx - 1, cy + 3, P["coral_deep"])
    cv.px(cx + 5, cy + 3, P["coral_deep"])


def dune_grass(cv: Canvas, x: int, y: int, seed: int, tufts: int = 3):
    """沙丘草：弯草叶 + 沙面阴影。"""
    rng = random.Random(seed)
    for t in range(tufts):
        bx = x + rng.randint(0, 16)
        by = y + rng.randint(0, 6)
        cv.oellipse(bx - 5, by + 1, 12, 3, P["sand_dark"], 110)
        for _ in range(9):
            h = rng.randint(6, 15)
            lean = rng.choice((-2, -1, 0, 1, 2))
            col = P["grass"] if rng.random() < 0.6 else P["grass_light"]
            for i in range(h):
                xx = bx + lean * (i / h) + rng.choice((0, 0, 1))
                yy = by - i
                if i > h * 0.7:
                    col2 = P["grass_hi"]
                else:
                    col2 = col
                cv.px(int(xx), yy, col2)


def driftwood_bench(cv: Canvas, x: int, y: int, seed: int):
    """海边漂木长椅：一块风化的圆木当座椅 + 两块石头当腿。"""
    rng = random.Random(seed)
    cv.oellipse(x + 1, y + 12, 44, 6, P["sand_dark"], 120)
    # 圆木
    cv.rect(x, y, 42, 8, P["ink"])
    cv.rect(x + 1, y + 1, 40, 6, P["wood_light"])
    cv.rect(x + 1, y + 1, 40, 2, P["cream_dim"])
    cv.rect(x + 1, y + 5, 40, 2, P["wood"])
    for i in range(4, 38, 7):
        cv.vline(x + i, y + 2, 4, P["wood_deep"])
    # 木头年轮端面
    cv.ellipse(x + 40, y + 1, 4, 5, P["ink"])
    cv.ellipse(x + 40, y + 2, 3, 3, P["wood_light"])
    cv.px(x + 41, y + 3, P["wood_deep"])
    # 石腿
    for lx in (x + 6, x + 32):
        cv.ellipse(lx, y + 7, 8, 6, P["ink"])
        cv.ellipse(lx + 1, y + 7, 6, 4, P["stone"])
        cv.hline(lx + 1, y + 7, 5, P["stone_light"])
    # 海草/贝壳点缀
    cv.px(x + 3, y - 1, P["cream_dim"])
    cv.px(x + 38, y - 1, P["rose"])


# --------------------------------------------------------------------------- 天空 / 天气辅助


def sky_gradient(cv: Canvas, w: int, h: int, stops, seed: int):
    """竖向多段渐变（逐行取色，保留像素带状感）。"""
    ys = [0]
    for _, pos in stops[1:]:
        ys.append(int(h * pos))
    for i in range(len(stops) - 1):
        c0, p0 = stops[i]
        c1, p1 = stops[i + 1]
        y0 = int(h * p0)
        y1 = int(h * p1)
        for yy in range(y0, max(y0 + 1, y1)):
            t = (yy - y0) / max(1, y1 - y0)
            cv.hline(0, yy, w, mix(c0, c1, t))


def sun_disc(cv: Canvas, cx: int, cy: int, r: int, core=P["gold_hi"], halo=P["gold"], alpha=70):
    """日光/月光：圆盘 + 多层半透明光晕。"""
    for i, a in ((r * 3, alpha // 3), (r * 2, alpha // 2), (r + 3, alpha)):
        cv.oellipse(cx - i, cy - i, i * 2, i * 2, halo, a)
    cv.ellipse(cx - r, cy - r, r * 2, r * 2, core)
    cv.ellipse(cx - r + 1, cy - r + 1, r * 2 - 4, r * 2 - 4, P["cream_hi"])


def moon_disc(cv: Canvas, cx: int, cy: int, r: int, glow_alpha=70):
    cv.oellipse(cx - r * 3, cy - r * 3, r * 6, r * 6, P["cream_dim"], glow_alpha // 3)
    cv.oellipse(cx - r * 2, cy - r * 2, r * 4, r * 4, P["cream_dim"], glow_alpha // 2)
    cv.ellipse(cx - r, cy - r, r * 2, r * 2, P["cream_hi"])
    cv.ellipse(cx - r + 1, cy - r + 1, r * 2 - 2, r * 2 - 2, P["cream"])
    # 环形山
    for dx, dy, rr in ((-2, -2, 2), (2, 1, 2), (-1, 3, 1), (3, -3, 1)):
        cv.ellipse(cx + dx - rr, cy + dy - rr, rr * 2, rr * 2, P["cream_dim"])


def star_field(cv: Canvas, x, y, w, h, seed, count=34):
    rng = random.Random(seed)
    for _ in range(count):
        sx = x + rng.randrange(max(1, w))
        sy = y + rng.randrange(max(1, h))
        roll = rng.random()
        if roll < 0.7:
            cv.px(sx, sy, P["cream"])
        elif roll < 0.9:
            cv.px(sx, sy, P["cream_hi"])
            cv.px(sx + 1, sy, P["blue"])
        else:
            cv.px(sx, sy, P["cream_hi"])
            cv.hline(sx - 1, sy, 3, P["cream"])
            cv.vline(sx, sy - 1, 3, P["cream"])


def cloud_puff(cv: Canvas, cx: int, cy: int, scale: float, seed: int, color=P["cream"], shadow=P["cream_dim"]):
    """像素云：几个圆叠加 + 底部阴影。"""
    rng = random.Random(seed)
    blobs = [(0, 0, 12), (9, -2, 9), (-10, -1, 8), (4, 2, 8)]
    for dx, dy, r in blobs:
        rr = int(r * scale)
        cv.oellipse(cx + int(dx * scale) - rr, cy + int(dy * scale) - rr + 1, rr * 2, rr * 2, shadow, 120)
    for dx, dy, r in blobs:
        rr = int(r * scale)
        cv.ellipse(cx + int(dx * scale) - rr, cy + int(dy * scale) - rr, rr * 2, rr * 2, color)
    for _ in range(max(2, int(6 * scale))):
        cv.px(
            cx + rng.randint(-int(12 * scale), int(12 * scale)),
            cy + rng.randint(-int(4 * scale), int(2 * scale)),
            P["cream_hi"],
        )


def cloud_shadow(cv: Canvas, seed: int, w: int = SCENE_W, h: int = SCENE_H):
    """云影（DRIFT 层）：大块半透明软暗斑，横向循环漂移。"""
    rng = random.Random(seed)
    for cx, cy, rx, ry in (
        (110, 120, 70, 34),
        (250, 168, 60, 26),
        (330, 96, 46, 22),
    ):
        for i in range(6):
            t = i / 5
            sx = int(cx - rx * (1 - t * 0.5))
            sy = int(cy - ry * (1 - t * 0.5))
            cv.oellipse(sx, sy, int(rx * 2 * (1 - t * 0.4)), int(ry * 2 * (1 - t * 0.4)), P["ink"], 12)
    # 抖动边缘，避免柔边像糊了
    for _ in range(160):
        cx = rng.choice((110, 250, 330)) + rng.randint(-70, 70)
        cy = rng.choice((120, 168, 96)) + rng.randint(-30, 30)
        cv.opx(cx, cy, P["ink"], 10)


# --------------------------------------------------------------------------- 动画数学（与 TS 同式）


def water_frame_index(time_ms: float, frames: int, period_ms: float) -> int:
    if frames < 1 or period_ms <= 0:
        return 0
    return int((time_ms // period_ms) % frames)


def _mod(value: float, size: float) -> float:
    if size <= 0 or not math.isfinite(value):
        return 0.0
    return ((value % size) + size) % size


def sway_offset(time_ms: float, amplitude: float, period_ms: float, phase: float = 0.0) -> float:
    if period_ms <= 0 or amplitude <= 0 or not math.isfinite(time_ms):
        return 0.0
    unit = _mod(time_ms / period_ms + phase, 1.0)
    return amplitude * math.sin(math.tau * unit)


def twinkle_factor(time_ms: float, period_ms: float, amplitude: float = 0.15, phase: float = 0.0) -> float:
    if period_ms <= 0 or not math.isfinite(time_ms):
        return 1.0
    unit = _mod(time_ms / period_ms + phase, 1.0)
    return 1.0 + max(-1.0, min(1.0, amplitude * math.sin(math.tau * unit)))


def drift_offset(time_ms: float, speed_px_per_sec: float, span_px: float) -> float:
    if not (span_px > 0):
        return 0.0
    return _mod((time_ms / 1000.0) * speed_px_per_sec, span_px)


def parallax_world_offset(camera_x: float, camera_y: float, factor_x: float, factor_y: float):
    """世界容器内的额外位移：camera * (1 - factor)，与 animations.parallaxWorldOffset 同式。"""
    return camera_x * (1.0 - factor_x), camera_y * (1.0 - factor_y)


_UINT32 = 4294967296


def _imul(a: int, b: int) -> int:
    return ((a & 0xFFFFFFFF) * (b & 0xFFFFFFFF)) & 0xFFFFFFFF


def _next_random(state: int) -> tuple[float, int]:
    """mulberry32 单步（与 core/particles.nextRandom 同式）。"""
    nxt = (state + 0x6D2B79F5) & 0xFFFFFFFF
    t = nxt
    t = _imul(t ^ (t >> 15), t | 1)
    t = (t ^ ((t + _imul(t ^ (t >> 7), t | 61)) & 0xFFFFFFFF)) & 0xFFFFFFFF
    return ((t ^ (t >> 14)) & 0xFFFFFFFF) / _UINT32, nxt


def bird_params(seed: int):
    state = abs(int(seed)) % _UINT32 if math.isfinite(seed) else 1
    vals = []
    for _ in range(4):
        value, state = _next_random(state)
        vals.append(value)
    return {
        "phase": vals[0],
        "amplitude_ratio": 0.05 + vals[1] * 0.12,
        "baseline_ratio": 0.15 + vals[2] * 0.35,
        "direction": -1 if vals[3] < 0.5 else 1,
    }


def bird_pose(time_ms: float, bounds, period_ms: float, seed: int):
    """与 animations.birdPath 同式的确定性循环路径。"""
    x0, y0, bw, bh = bounds
    bw = max(1.0, abs(bw))
    bh = max(1.0, abs(bh))
    params = bird_params(seed)
    margin = max(8.0, bw * 0.08)
    progress = 0.0 if period_ms <= 0 else _mod(time_ms, period_ms) / period_ms
    span = bw + margin * 2
    start = x0 - margin if params["direction"] > 0 else x0 + bw + margin
    x = start + params["direction"] * progress * span
    wave = math.sin(math.tau * (progress + params["phase"])) * bh * params["amplitude_ratio"]
    y = y0 + bh * params["baseline_ratio"] + wave
    y = max(y0, min(y0 + bh, y))
    return {"x": x, "y": y, "flip": params["direction"] < 0}


def resolve_sky_asset(manifest: dict, mode: str) -> str:
    """按 sky.resolve 规则（priority 降序）取天空图；与 homeLayers.resolveSkyAsset 一致。"""
    sky = manifest.get("sky") or {}
    phase = MODE_PHASE.get(mode, "DAY")
    weather = MODE_WEATHER.get(mode, "CLEAR")
    rules = sorted(sky.get("resolve") or [], key=lambda r: -int(r.get("priority", 0)))
    for rule in rules:
        when = rule.get("when") or {}
        if phase in (when.get("phases") or []) and weather in (when.get("weather") or []):
            return rule["asset"]
    by_mode = sky.get("byMode") or {}
    if mode in by_mode:
        return by_mode[mode]
    return sky.get("fallback") or ""


def expand_asset_pattern(pattern: str, count: int) -> list[str]:
    """`water-{n}.png` 展开成 water-1..N（{n} 1-based，{i} 0-based）。"""
    if not pattern or count <= 0 or ("{n}" not in pattern and "{i}" not in pattern):
        return []
    return [
        pattern.replace("{n}", str(i + 1)).replace("{i}", str(i)) for i in range(count)
    ]


# --------------------------------------------------------------------------- 预览合成


class SceneImages:
    """按文件名取图层 PNG（1:1 vpx，RGBA）。"""

    def __init__(self, scene_dir: str):
        self.scene_dir = scene_dir
        self.cache: dict[str, Image.Image] = {}

    def get(self, name: str) -> Image.Image | None:
        if name not in self.cache:
            path = os.path.join(ROOT, self.scene_dir, name)
            if not os.path.isfile(path):
                return None
            self.cache[name] = Image.open(path).convert("RGBA")
        return self.cache[name]


def _scale_alpha(img: Image.Image, factor: float) -> Image.Image:
    out = img.copy()
    out.putalpha(img.getchannel("A").point(lambda v: max(0, min(255, int(v * factor)))))
    return out


def paste_rgba(dst: Image.Image, src: Image.Image, x: int, y: int, alpha: float = 1.0):
    """把 RGBA 图贴进 dst（支持负坐标/越界裁剪 + 整体透明度）。"""
    x, y = int(round(x)), int(round(y))
    if alpha <= 0:
        return
    frag = _scale_alpha(src, alpha) if alpha < 1.0 else src
    sx0, sy0 = max(0, -x), max(0, -y)
    dx0, dy0 = max(0, x), max(0, y)
    w = min(frag.width - sx0, dst.width - dx0)
    h = min(frag.height - sy0, dst.height - dy0)
    if w <= 0 or h <= 0:
        return
    dst.alpha_composite(frag.crop((sx0, sy0, sx0 + w, sy0 + h)), (dx0, dy0))


def ordered_layers(manifest: dict) -> list[dict]:
    """按 layerOrder 的组 z + 图层自身 z 排序（与渲染器分组一致）。"""
    order_z = {entry["name"]: entry["z"] for entry in manifest.get("layerOrder") or []}
    return sorted(manifest["layers"], key=lambda d: (order_z.get(d["layer"], d["z"]), d["z"]))


def compose_scene(scene_dir: str, manifest: dict, mode: str, time_ms: float) -> Image.Image:
    """按 layers.json 合成 384×256 场景（1 vpx = 1 px），再叠环境色/灯光/天气。"""
    images = SceneImages(scene_dir)
    scene = Image.new("RGBA", (SCENE_W, SCENE_H), (0, 0, 0, 255))
    cam = manifest.get("camera", {}).get("default", {"x": 32, "y": 16})
    parallax_specs = {spec["id"]: spec for spec in (manifest.get("parallax") or {}).get("layers", [])}
    water = manifest.get("water") or {}
    time_ms = float(time_ms)

    for layer in ordered_layers(manifest):
        animation = layer.get("animation") or {}
        kind = animation.get("type")
        if kind == "BIRD":
            bounds = animation.get("bounds") or {
                "x": layer["x"],
                "y": layer["y"],
                "width": layer["width"],
                "height": layer["height"],
            }
            count = int(animation.get("count") or 1)
            period = float(animation.get("periodMs") or 9000)
            seed = int(animation.get("seed") or 1)
            names = expand_asset_pattern(animation.get("assetPattern") or "", count)
            if not names:
                names = [layer["src"]] * count
            for index in range(count):
                pose = bird_pose(
                    time_ms + index * (period / max(1, count)),
                    (bounds["x"], bounds["y"], bounds["width"], bounds["height"]),
                    period,
                    seed + index,
                )
                img = images.get(names[index])
                if img is None:
                    continue
                if pose["flip"]:
                    img = img.transpose(Image.FLIP_LEFT_RIGHT)
                paste_rgba(scene, img, round(pose["x"]), round(pose["y"]))
            continue

        src = layer["src"]
        if kind == "WATER":
            frames = int(animation.get("frames") or water.get("frames") or 1)
            period = float(animation.get("periodMs") or water.get("periodMs") or 1400)
            pattern = animation.get("assetPattern") or ""
            names = expand_asset_pattern(pattern, frames)
            if names:
                src = names[water_frame_index(time_ms, frames, period) % len(names)]
        elif layer["id"] == "sky":
            src = resolve_sky_asset(manifest, mode) or src

        img = images.get(src)
        if img is None:
            continue

        dx = dy = 0.0
        alpha = 1.0
        if layer.get("opacityByMode"):
            alpha = float(layer["opacityByMode"].get(mode, layer.get("opacity", 1.0)))
        elif layer.get("opacity") is not None:
            alpha = float(layer["opacity"])

        if kind == "PARALLAX" or layer["id"] in parallax_specs:
            spec = parallax_specs.get(layer["id"], {})
            fx = float(animation.get("factorX", spec.get("factorX", 0.5)))
            fy = float(animation.get("factorY", spec.get("factorY", 0.5)))
            dx, dy = parallax_world_offset(cam.get("x", 0), cam.get("y", 0), fx, fy)
        elif kind == "WAVE":
            amplitude = float(animation.get("amplitudePx", animation.get("amplitude", 1)))
            offset = sway_offset(time_ms, amplitude, float(animation.get("periodMs", 3200)), float(animation.get("phase", 0)))
            if animation.get("axis") == "x":
                dx = offset
            else:
                dy = offset
        elif kind == "SWAY":
            offset = sway_offset(
                time_ms,
                float(animation.get("amplitudePx", animation.get("amplitude", 1))),
                float(animation.get("periodMs", 4000)),
                float(animation.get("phase", 0)),
            )
            if animation.get("axis") == "x":
                dx = offset
            else:
                dy = offset
        elif kind == "FLOAT":
            dy = sway_offset(
                time_ms,
                float(animation.get("amplitudePx", animation.get("amplitude", 1))),
                float(animation.get("periodMs", 2800)),
                float(animation.get("phase", 0)),
            )
        elif kind == "DRIFT":
            span = float(animation.get("spanPx") or 0)
            dx = drift_offset(time_ms, float(animation.get("speedPxPerSec") or 0), span)
            # 循环：同一张图在 span 外再补一份，避免右侧露空
            if span > 0:
                paste_rgba(scene, _scale_alpha(img, alpha), layer["x"] + dx - span, layer["y"] + dy)
        elif kind == "TWINKLE":
            alpha *= max(
                0.75,
                twinkle_factor(
                    time_ms,
                    float(animation.get("periodMs", 2400)),
                    float(animation.get("amplitude", 0.22)),
                    float(animation.get("phase", 0)),
                ),
            )

        paste_rgba(scene, _scale_alpha(img, alpha) if alpha < 1.0 else img, layer["x"] + dx, layer["y"] + dy)

    rgb = scene.convert("RGB")
    rgb = apply_ambient(rgb, mode, manifest)
    rgb = apply_lights(rgb, mode, manifest)
    rgb = apply_weather_preview(rgb, mode, manifest)
    rgb = apply_vignette(rgb, mode, manifest)
    return rgb


# -- 灯光（与 home_scene/generate.py 同式，便于跨场景口径一致） ----------------

_LIGHT_CACHE: dict[tuple, Image.Image] = {}


def _radial_patch(radius: int, color: str, intensity: float, power: float = 1.8) -> Image.Image:
    key = (radius, color, round(intensity, 3), power)
    if key in _LIGHT_CACHE:
        return _LIGHT_CACHE[key]
    size = radius * 2
    patch = Image.new("RGB", (size, size), (0, 0, 0))
    px = patch.load()
    r, g, b = hex_rgb(color)
    for y in range(size):
        dy = (y + 0.5 - radius) / radius
        for x in range(size):
            dx = (x + 0.5 - radius) / radius
            d = math.hypot(dx, dy)
            if d >= 1.0:
                continue
            f = (1.0 - d) ** power * intensity
            px[x, y] = (int(r * f), int(g * f), int(b * f))
    _LIGHT_CACHE[key] = patch
    return patch


def add_patch(img: Image.Image, patch: Image.Image, x0: int, y0: int) -> Image.Image:
    pw, ph = patch.size
    left, top = max(0, x0), max(0, y0)
    right, bottom = min(img.width, x0 + pw), min(img.height, y0 + ph)
    if right <= left or bottom <= top:
        return img
    sub = patch.crop((left - x0, top - y0, right - x0, bottom - y0))
    region = img.crop((left, top, right, bottom))
    img.paste(ImageChops.add(region, sub), (left, top))
    return img


def add_light(img, cx, cy, radius, color, intensity, power=1.8, mask=None):
    if intensity <= 0 or radius <= 0:
        return img
    patch = _radial_patch(int(radius), color, intensity, power)
    if mask:
        mx, my, mw, mh = mask
        px = patch.load()
        for y in range(patch.height):
            wy = int(cy - radius + y)
            if not (my <= wy < my + mh):
                continue
            for x in range(patch.width):
                wx = int(cx - radius + x)
                if mx <= wx < mx + mw:
                    px[x, y] = (0, 0, 0)
    return add_patch(img, patch, int(round(cx - radius)), int(round(cy - radius)))


def flicker_factor(flicker, time_ms: float) -> float:
    if not flicker:
        return 1.0
    period = max(1.0, float(flicker.get("periodMs", 3000)))
    phase = float(flicker.get("phase", 0.0))
    amp = float(flicker.get("amplitude", 0.0))
    return 1.0 + amp * math.sin(math.tau * (time_ms / period + phase))


def apply_ambient(scene: Image.Image, mode: str, manifest: dict) -> Image.Image:
    amb = manifest["lighting"]["ambient"][mode]
    tint = Image.new("RGB", scene.size, hex_rgb(amb["color"]))
    return Image.blend(scene, tint, float(amb["alpha"]))


def apply_vignette(scene: Image.Image, mode: str, manifest: dict) -> Image.Image:
    v = manifest["lighting"]["vignette"][mode]
    if v["alpha"] <= 0:
        return scene
    ov = Image.new("RGBA", scene.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    steps = 30
    for i in range(steps):
        a = int(255 * float(v["alpha"]) * (1 - i / steps) ** 2.2)
        d.rectangle([i, i, scene.width - 1 - i, scene.height - 1 - i], outline=rgba(v["color"], a))
    return Image.alpha_composite(scene.convert("RGBA"), ov).convert("RGB")


def apply_lights(scene: Image.Image, mode: str, manifest: dict) -> Image.Image:
    lighting = manifest["lighting"]
    t_ms = float(lighting.get("previewTimeMs", PREVIEW_TIME_MS))
    for light in lighting.get("lights") or []:
        intensity = float(light["intensity"].get(mode, 0)) * flicker_factor(light.get("flicker"), t_ms)
        color = light["color"][mode]
        kind = light["kind"]
        if kind == "POINT":
            scene = add_light(scene, light["x"], light["y"], light["radius"], color, intensity)
        elif kind == "AREA":
            cx = light["x"] + light["width"] / 2
            cy = light["y"] + light["height"] / 2
            scene = add_light(scene, cx, cy, light["radius"], color, intensity * 0.85)
    sticks = lighting.get("stringLights") or {}
    for bulb in sticks.get("bulbs") or []:
        inten = float(bulb["intensity"].get(mode, 0)) * flicker_factor(
            bulb.get("flicker"), t_ms + bulb["index"] * 37
        )
        scene = add_light(scene, bulb["x"], bulb["y"], bulb["radius"], bulb["color"], inten, power=2.0)
    return scene


# -- 天气/时段氛围（预览用近似，与 EFFECTS 粒子层对应） -----------------------


def apply_weather_preview(scene: Image.Image, mode: str, manifest: dict) -> Image.Image:
    kind = (manifest.get("preview") or {}).get("weatherPreview", "none")
    if mode == "rain":
        ov = Image.new("RGBA", scene.size, (0, 0, 0, 0))
        d = ImageDraw.Draw(ov)
        rng = random.Random(711)
        for _ in range(420):
            x = rng.randrange(-24, SCENE_W + 8)
            y = rng.randrange(0, SCENE_H)
            length = rng.randint(5, 11)
            alpha = rng.randint(60, 110)
            for i in range(length):
                d.point((x - i // 3, y + i), fill=rgba(P["water_foam"], alpha))
        # 薄雾/湿气
        for band_y, band_h, a in ((0, 40, 18), (150, 60, 12)):
            d.rectangle([0, band_y, SCENE_W - 1, band_y + band_h], fill=rgba(P["water_foam"], a))
        scene = Image.alpha_composite(scene.convert("RGBA"), ov).convert("RGB")
        # 湿地反光
        scene = add_light(scene, SCENE_W // 2, 190, 220, P["water_light"], 0.10, power=1.2)
        return scene
    if mode == "night" and kind == "fireflies":
        ov = Image.new("RGBA", scene.size, (0, 0, 0, 0))
        d = ImageDraw.Draw(ov)
        rng = random.Random(503)
        for _ in range(16):
            x = rng.randrange(40, SCENE_W - 40)
            y = rng.randrange(120, SCENE_H - 12)
            for r, a in ((4, 40), (2, 90), (1, 170)):
                d.ellipse([x - r, y - r, x + r, y + r], fill=rgba("#d9f27a", a))
            d.point((x, y), fill=rgba(P["cream_hi"], 220))
        return Image.alpha_composite(scene.convert("RGBA"), ov).convert("RGB")
    if mode == "night" and kind == "phosphor":
        ov = Image.new("RGBA", scene.size, (0, 0, 0, 0))
        d = ImageDraw.Draw(ov)
        rng = random.Random(607)
        for _ in range(26):
            x = rng.randrange(20, SCENE_W - 20)
            y = rng.randrange(104, 224)
            d.point((x, y), fill=rgba("#8fd3c7", 120))
        for _ in range(8):
            x = rng.randrange(20, SCENE_W - 20)
            y = rng.randrange(108, 200)
            d.ellipse([x - 2, y - 2, x + 2, y + 2], fill=rgba("#8fd3c7", 60))
        # 月光海面反射带
        for i in range(10):
            yy = 48 + i * 5
            w = 18 + i * 5
            d.rectangle([SCENE_W // 2 - w // 2, yy, SCENE_W // 2 + w // 2, yy], fill=rgba(P["blue"], 70 - i * 4))
        return Image.alpha_composite(scene.convert("RGBA"), ov).convert("RGB")
    return scene


# -- 预览输出 ---------------------------------------------------------------


def _font(size: int):
    for candidate in ("C:/Windows/Fonts/msyh.ttc", "C:/Windows/Fonts/simhei.ttf"):
        try:
            return ImageFont.truetype(candidate, size)
        except OSError:
            continue
    return ImageFont.load_default()


def save_preview(scene: Image.Image, path: str, title: str, subtitle: str = "") -> Image.Image:
    """4x nearest 放大 + 底部标题条（供 Lead/用户视觉确认）。"""
    big = scene.resize((SCENE_W * PREVIEW_SCALE, SCENE_H * PREVIEW_SCALE), Image.NEAREST)
    bar_h = 62
    out = Image.new("RGB", (big.width, big.height + bar_h), "#141a18")
    out.paste(big, (0, 0))
    d = ImageDraw.Draw(out)
    d.rectangle([0, 0, out.width - 1, 2], fill="#2c3a34")
    d.text((18, big.height + 8), title, fill="#f4f1e8", font=_font(26))
    if subtitle:
        d.text((18, big.height + 36), subtitle, fill="#9fb4a8", font=_font(17))
    out.save(path, optimize=True)
    return out


def contact_sheet(entries: list[tuple[Image.Image, str, str]], path: str):
    """2 列 × N 行缩略图总览（与方向稿 overview 同构）。"""
    thumb_w, thumb_h = 608, 405
    cols = 2
    rows = (len(entries) + cols - 1) // cols
    pad = 14
    sheet = Image.new("RGB", (cols * thumb_w + pad * 3, rows * thumb_h + pad * (rows + 1)), "#101614")
    for index, (img, title, note) in enumerate(entries):
        x = pad + (index % cols) * (thumb_w + pad)
        y = pad + (index // cols) * (thumb_h + pad)
        thumb = img.resize((thumb_w, thumb_h), Image.LANCZOS)
        d = ImageDraw.Draw(thumb)
        d.rectangle([0, thumb_h - 46, thumb_w, thumb_h], fill=(16, 20, 18))
        d.text((14, thumb_h - 42), title, fill="#f4f1e8", font=_font(23))
        d.text((14, thumb_h - 18), note, fill="#9fb4a8", font=_font(15))
        sheet.paste(thumb, (x, y))
    sheet.save(path, optimize=True)
    return sheet


# --------------------------------------------------------------------------- layers.json 工具


def write_json(path: str, data) -> None:
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(data, fh, ensure_ascii=False, indent=2)
        fh.write("\n")


def base_manifest(scene: str, style_name: str, generated_by: str, seeds: dict) -> dict:
    """layers.json v2 公共骨架（size/grid/camera/phases/sky/lighting 占位）。"""
    return {
        "version": 2,
        "scene": scene,
        "style": "A+C",
        "styleName": style_name,
        "generatedBy": generated_by,
        "unit": "vpx",
        "seeds": seeds,
        "size": {"width": SCENE_W, "height": SCENE_H},
        "grid": {
            "cols": GRID_W,
            "rows": GRID_H,
            "cellVpx": CELL,
            "note": "24×16 格 × 16 vpx；可走区/热点/门户以服务端 WorldLayouts 为准",
        },
        "camera": CAMERA,
        "effectsMask": "screen",
        "phases": {
            "bands": [
                {"phase": "DAWN", "fromHour": 5.0, "toHour": 7.0, "mode": "day"},
                {"phase": "DAY", "fromHour": 7.0, "toHour": 17.0, "mode": "day"},
                {"phase": "DUSK", "fromHour": 17.0, "toHour": 20.0, "mode": "dusk"},
                {"phase": "NIGHT", "fromHour": 20.0, "toHour": 5.0, "mode": "night"},
            ],
            "modes": list(MODES),
            "note": "连续插值由 EnvironmentRuntime 做；mode 是四时视觉基线档（雨雪走 rain 档）",
        },
        "preview": {
            "timeMs": PREVIEW_TIME_MS,
            "dir": PREVIEW_DIR.replace("\\", "/"),
            "scale": PREVIEW_SCALE,
        },
    }


REQUIRED_LAYER_ORDER = (
    "SKY_GRADIENT",
    "PARALLAX_FAR",
    "PARALLAX_NEAR",
    "WATER",
    "FLOOR",
    "WATER_GLINT",
    "STATIC_FURNITURE",
    "DYNAMIC_FURNITURE",
    "ACTOR",
    "EFFECTS",
    "FOREGROUND",
    "LIGHTING",
    "DOM_OVERLAY",
)


def check_scene(scene_dir: str, manifest: dict, image_sizes: dict[str, tuple[int, int]]) -> list[str]:
    """素材/契约自检：尺寸、图层引用、动画字段、天空/水体帧、逻辑坐标。"""
    problems: list[str] = []

    def bad(msg: str):
        problems.append(msg)

    if manifest.get("version") != 2:
        bad("version 必须为 2")
    size = manifest.get("size") or {}
    if size.get("width") != SCENE_W or size.get("height") != SCENE_H:
        bad(f"size 必须为 {SCENE_W}×{SCENE_H}")
    cam = manifest.get("camera") or {}
    if (cam.get("viewport") or {}).get("width") != 320:
        bad("camera.viewport.width 必须为 320")
    if (cam.get("default") or {}).get("x") != 32:
        bad("camera.default.x 必须为 32")
    bounds = cam.get("bounds") or {}
    if bounds != {"minX": 0, "minY": 0, "maxX": 64, "maxY": 32}:
        bad("camera.bounds 必须为 minX0/maxX64/minY0/maxY32")
    if cam.get("scales") != [2, 3, 4] or cam.get("defaultScale") != 3:
        bad("camera.scales/defaultScale 必须为 [2,3,4]/3")
    names = [entry.get("name") for entry in manifest.get("layerOrder") or []]
    for required in REQUIRED_LAYER_ORDER:
        if required not in names:
            bad(f"layerOrder 缺少 {required}")
    layer_ids = set()
    for layer in manifest.get("layers") or []:
        lid = layer.get("id")
        if not lid:
            bad("图层缺少 id")
            continue
        layer_ids.add(lid)
        if layer.get("layer") not in names:
            bad(f"图层 {lid} 的 layer={layer.get('layer')} 不在 layerOrder 中")
        src = layer.get("src") or ""
        expected = image_sizes.get(src)
        if expected is None:
            bad(f"图层 {lid} 的 src={src} 不存在")
        elif expected != (layer.get("width"), layer.get("height")):
            bad(
                f"图层 {lid} 尺寸不符：json {layer.get('width')}×{layer.get('height')} vs png {expected[0]}×{expected[1]}"
            )
        for key in ("x", "y", "z"):
            if not isinstance(layer.get(key), (int, float)):
                bad(f"图层 {lid} 缺少 {key}")
        anim = layer.get("animation") or {}
        kind = anim.get("type")
        if kind:
            if kind == "PARALLAX" and not ("factorX" in anim and "factorY" in anim):
                bad(f"图层 {lid} PARALLAX 缺少 factorX/factorY")
            if kind == "WATER":
                frames = int(anim.get("frames") or 0)
                pattern = anim.get("assetPattern") or ""
                names2 = expand_asset_pattern(pattern, frames)
                if frames < 2 or not names2:
                    bad(f"图层 {lid} WATER 帧/模板非法")
                for name in names2:
                    if name not in image_sizes:
                        bad(f"水体帧 {name} 不存在")
                    elif name in image_sizes and image_sizes[name] != (
                        layer.get("width"),
                        layer.get("height"),
                    ):
                        bad(f"水体帧 {name} 尺寸与图层不一致")
            if kind == "BIRD":
                if not anim.get("bounds") or int(anim.get("count") or 0) < 1:
                    bad(f"图层 {lid} BIRD 缺少 bounds/count")
                pattern = anim.get("assetPattern") or ""
                for name in expand_asset_pattern(pattern, int(anim.get("count") or 0)):
                    if name not in image_sizes:
                        bad(f"海鸥 sprite {name} 不存在")
            if kind == "DRIFT" and not (anim.get("spanPx") and anim.get("speedPxPerSec")):
                bad(f"图层 {lid} DRIFT 缺少 spanPx/speedPxPerSec")
    sky = manifest.get("sky") or {}
    sky_assets = sky.get("assets") or {}
    if not sky_assets:
        bad("sky.assets 不能为空")
    for name in list(sky_assets):
        asset = sky_assets[name]
        src = asset.get("src")
        if src not in image_sizes:
            bad(f"天空素材 {src} 不存在")
        if not asset.get("phase") or not asset.get("weather"):
            bad(f"天空素材 {name} 缺少 phase/weather")
    for rule in sky.get("resolve") or []:
        if rule.get("asset") not in image_sizes:
            bad(f"sky.resolve 引用了不存在的 {rule.get('asset')}")
    water = manifest.get("water") or {}
    if int(water.get("frames") or 0) < 2:
        bad("water.frames 至少 2 帧")
    if not water.get("shore"):
        bad("water.shore 缺失")
    lighting = manifest.get("lighting") or {}
    for mode in MODES:
        if mode not in (lighting.get("ambient") or {}):
            bad(f"lighting.ambient 缺少 {mode}")
        if mode not in (lighting.get("vignette") or {}):
            bad(f"lighting.vignette 缺少 {mode}")
    for light in lighting.get("lights") or []:
        for mode in MODES:
            if mode not in (light.get("color") or {}):
                bad(f"灯 {light.get('id')} color 缺少 {mode}")
            if mode not in (light.get("intensity") or {}):
                bad(f"灯 {light.get('id')} intensity 缺少 {mode}")
    logic = manifest.get("logic") or {}
    if not logic.get("entry") or not logic.get("portals"):
        bad("logic.entry/portals 缺失")
    for layer in manifest.get("layers") or []:
        pass
    return problems


# --------------------------------------------------------------------------- 输出工具


def sha256_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def save_all(scene_dir: str, images: dict[str, Image.Image]) -> dict[str, tuple[int, int]]:
    """保存全部图层 PNG（RGBA、optimize、无时间戳），返回尺寸表。"""
    sizes: dict[str, tuple[int, int]] = {}
    for name, img in sorted(images.items()):
        path = out_path(scene_dir, name)
        img.save(path, optimize=True)
        sizes[name] = img.size
    return sizes


def print_hashes(scene_dir: str) -> None:
    """打印全部输出文件的 sha256（用于两次运行一致性对比）。"""
    scene_path = os.path.join(ROOT, scene_dir)
    files = sorted(os.listdir(scene_path))
    total = 0
    for name in files:
        path = os.path.join(scene_path, name)
        digest = sha256_file(path)
        total += os.path.getsize(path)
        print(f"  {digest[:16]}  {name:28s} {os.path.getsize(path):>7d} B")
    print(f"  -- 合计 {len(files)} 个文件 / {total / 1024:.1f} KB")
