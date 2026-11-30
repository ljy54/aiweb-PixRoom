"""M2 花园 / 海边视觉方向概念稿（与 A+C 小屋同一套像素语言）。

384×256 vpx（24×16 格 × 16 vpx），3x 放大输出；每个场景给出白天 / 傍晚或夜晚 / 雨天
三种环境，演示 M2 的时间-天气系统要覆盖的表现。

仅用于方向评审，不是最终素材。运行：
  python frontend/scripts/assets/mockups/outdoor_scenes.py
输出：docs/assets/2026-11-06-m2-outdoor/*.png
"""

from __future__ import annotations

import os
import random
from PIL import Image, ImageDraw, ImageFilter, ImageFont

S = 3  # 放大倍数；1 vpx -> 3 px（文档里再按需缩放）
W, H = 384, 256  # 24x16 格 x 16 vpx
GRID = 16

OUT_DIR = os.path.join("docs", "assets", "2026-11-06-m2-outdoor")


# ---------------------------------------------------------------- 基础绘制器
class Px:
    """以虚拟像素(vpx)为坐标的绘制器，内部按 S 倍放大。"""

    def __init__(self, image: Image.Image):
        self.img = image
        self.d = ImageDraw.Draw(image)
        self.overlay = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
        self.od = ImageDraw.Draw(self.overlay)

    @staticmethod
    def _box(x, y, w, h):
        return [x * S, y * S, (x + w) * S - 1, (y + h) * S - 1]

    def rect(self, x, y, w, h, color):
        self.d.rectangle(self._box(x, y, w, h), fill=color)

    def px(self, x, y, color):
        self.rect(x, y, 1, 1, color)

    def hline(self, x, y, w, color, t=1):
        self.rect(x, y, w, t, color)

    def vline(self, x, y, h, color, t=1):
        self.rect(x, y, t, h, color)

    def ellipse(self, x, y, w, h, color):
        self.d.ellipse(self._box(x, y, w, h), fill=color)

    def poly(self, points, color):
        self.d.polygon([(x * S, y * S) for x, y in points], fill=color)

    def glow(self, x, y, w, h, color, alpha):
        self.od.ellipse(self._box(x, y, w, h), fill=(*hex_rgb(color), alpha))

    def glow_rect(self, x, y, w, h, color, alpha):
        self.od.rectangle(self._box(x, y, w, h), fill=(*hex_rgb(color), alpha))

    def composite(self) -> Image.Image:
        return Image.alpha_composite(self.img.convert("RGBA"), self.overlay).convert("RGB")


def hex_rgb(color: str) -> tuple[int, int, int]:
    color = color.lstrip("#")
    return int(color[0:2], 16), int(color[2:4], 16), int(color[4:6], 16)


def noise(p: Px, x, y, w, h, colors, seed, density=0.06):
    rng = random.Random(seed)
    for yy in range(y, y + h):
        for xx in range(x, x + w):
            if rng.random() < density:
                p.px(xx, yy, colors[rng.randrange(len(colors))])


def grass_ground(p: Px, x, y, w, h, base, dark, light, seed):
    p.rect(x, y, w, h, base)
    rng = random.Random(seed)
    for yy in range(y, y + h, 2):
        for xx in range(x, x + w, 2):
            roll = rng.random()
            if roll < 0.22:
                p.px(xx, yy + 1, dark)
            elif roll < 0.32:
                p.px(xx + 1, yy, dark)
            elif roll < 0.36:
                p.px(xx, yy, light)


def dirt_path(p: Px, points, width, base="#a8966f", light="#c2b18a", dark="#8a7a58", seed=1):
    rng = random.Random(seed)
    for i in range(len(points) - 1):
        x0, y0 = points[i]
        x1, y1 = points[i + 1]
        steps = max(abs(x1 - x0), abs(y1 - y0))
        for s in range(steps):
            t = s / max(1, steps)
            cx = x0 + (x1 - x0) * t
            cy = y0 + (y1 - y0) * t
            p.rect(int(cx - width / 2), int(cy - width / 2), width, width, base)
    # 碎石/亮度：只落在路径带内，不外溢到草地
    for i in range(len(points) - 1):
        x0, y0 = points[i]
        x1, y1 = points[i + 1]
        steps = max(abs(x1 - x0), abs(y1 - y0))
        for s in range(0, steps, 2):
            t = s / max(1, steps)
            cx = x0 + (x1 - x0) * t
            cy = y0 + (y1 - y0) * t
            for _ in range(3):
                off = rng.uniform(-width / 2 + 1, width / 2 - 1)
                p.px(int(cx + off), int(cy + off), light if rng.random() < 0.5 else dark)


def wooden_fence(p: Px, x, y, w, post="#6b4f36", rail="#a67c4f", rail_light="#c49a68", step=26):
    p.rect(x, y, w, 2, rail)
    p.rect(x, y + 2, w, 1, rail_light)
    p.rect(x, y + 7, w, 2, rail)
    p.rect(x, y + 9, w, 1, rail_light)
    for xx in range(x, x + w, step):
        p.rect(xx, y - 4, 3, 16, post)
        p.rect(xx, y - 4, 1, 16, "#8a6642")


def canopy(p: Px, cx, cy, size=30, dark="#2f5340", mid="#3f6b4e", light="#5c8a5c", seed=3):
    """树冠（可单独用于画面顶部的远景树 / 树篱）。cy 是树冠中心。"""
    rng = random.Random(seed)
    p.ellipse(cx - size, cy - int(size * 0.55), size * 2, int(size * 1.15), dark)
    p.ellipse(cx - size + 5, cy - int(size * 0.5), size * 2 - 10, int(size * 1.05), mid)
    p.ellipse(cx - size + 12, cy - int(size * 0.42), size * 2 - 24, int(size * 0.9), light)
    # 边缘的叶簇，打散“平圆”感
    for _ in range(7):
        ang = rng.random() * 6.283
        rr = size * (0.72 + rng.random() * 0.3)
        ex = cx + int(rr * 0.95 * (1 if rng.random() < 0.5 else -1))
        ey = cy + int(rr * 0.5 * (1 if rng.random() < 0.5 else -1)) - int(size * 0.4)
        p.ellipse(ex, ey, 7, 5, dark if rng.random() < 0.5 else mid)
    for _ in range(5):
        p.px(cx + rng.randint(-size + 8, size - 8), cy + rng.randint(-int(size * 0.4), int(size * 0.4)),
             light if rng.random() < 0.5 else "#7a9a64")


def tree(p: Px, cx, cy, size=30, trunk="#6b4a30", dark="#2f5340", mid="#3f6b4e", light="#5c8a5c",
         seed=3, shadow=True):
    """3/4 视角的树：可见树干 + 上方树冠。cy 是树干底部。"""
    if shadow:
        p.ellipse(cx - size * 0.6, cy - 4, size * 1.2, 8, "#2c4433")
    trunk_h = 34
    p.rect(cx - 3, cy - trunk_h, 6, trunk_h, trunk)
    p.rect(cx - 3, cy - trunk_h, 2, trunk_h, "#8a6642")
    p.rect(cx - 6, cy - 4, 12, 3, "#5c3f2c")  # 根部
    p.rect(cx - 9, cy - 2, 18, 2, "#4a3426")
    # 两根分枝
    p.hline(cx - 12, cy - trunk_h + 6, 14, trunk, 2)
    p.poly([(cx + 3, cy - trunk_h + 8), (cx + 14, cy - trunk_h - 4), (cx + 16, cy - trunk_h - 2)],
           trunk)
    canopy(p, cx, cy - trunk_h - int(size * 0.62), size, dark, mid, light, seed)


def bush(p: Px, x, y, w=16, h=10, dark="#2f5340", mid="#3f6b4e", light="#5c8a5c"):
    p.ellipse(x, y, w, h, dark)
    p.ellipse(x + 2, y - 1, w - 4, h - 3, mid)
    p.ellipse(x + 4, y, w - 10, h - 6, light)


def flowers(p: Px, x, y, w, seed, palette):
    rng = random.Random(seed)
    for i in range(w):
        xx = x + i
        if rng.random() < 0.55:
            yy = y + int(rng.random() * 4)
            color = palette[rng.randrange(len(palette))]
            p.px(xx, yy, color)
            p.px(xx, yy + 1, "#3f6b4e")


def pond(p: Px, x, y, w, h, deep="#2f6072", mid="#3f7f8a", light="#6fa9a4"):
    p.ellipse(x - 3, y - 3, w + 6, h + 6, "#7f8f6a")  # 岸边湿土
    p.ellipse(x, y, w, h, deep)
    p.ellipse(x + 3, y + 2, w - 6, h - 6, mid)
    for i in range(4):
        p.hline(x + 8 + i * 6, y + 8 + i * 5, w - 26, light, 1)
    # 睡莲
    for lx, ly in ((x + 10, y + 10), (x + w - 22, y + 14), (x + 22, y + h - 16)):
        p.ellipse(lx, ly, 9, 6, "#4e7a48")
        p.ellipse(lx + 2, ly + 1, 5, 3, "#6d9a5c")
    p.ellipse(x + w - 26, y + 8, 8, 6, "#d98fb0")
    p.px(x + w - 23, y + 10, "#f4e1a0")


def bench(p: Px, x, y, w=34, wood="#8a5c3c", light="#b07a50", leg="#5c3f2c"):
    p.rect(x, y, w, 4, light)
    p.rect(x, y + 4, w, 4, wood)
    p.rect(x + 2, y + 8, 3, 8, leg)
    p.rect(x + w - 5, y + 8, 3, 8, leg)
    p.rect(x, y - 6, w, 3, wood)
    p.rect(x + 2, y - 6, 2, 7, leg)
    p.rect(x + w - 4, y - 6, 2, 7, leg)


def lantern(p: Px, x, y, warm="#f2c14e", on=True):
    p.rect(x, y, 2, 14, "#5c4a38")
    p.rect(x - 3, y - 4, 8, 7, "#3a2f26")
    p.rect(x - 2, y - 3, 6, 5, "#f6d98a" if on else "#6b6152")
    if on:
        p.glow(x - 16, y - 20, 38, 34, warm, 60)


def lantern(p: Px, x, y, warm="#f2c14e", lit=True, glow=52):
    p.rect(x, y, 2, 14, "#5c4a38")
    p.rect(x - 3, y - 4, 8, 7, "#3a2f26")
    p.rect(x - 2, y - 3, 6, 5, "#f6d98a" if lit else "#6b6152")
    if lit and glow > 0:
        p.glow(x - 10, y - 14, 22, 22, warm, glow)


def swing(p: Px, x, y, seat_y, w=28):
    """树下的秋千：树枝 y 处垂两根绳到 seat_y 的木板。"""
    p.hline(x - 6, y, w + 12, "#7a563a", 2)  # 树枝
    p.rect(x, y, 2, seat_y - y, "#c9b38a")
    p.rect(x + w, y, 2, seat_y - y, "#c9b38a")
    p.rect(x - 4, seat_y, w + 10, 5, "#a06a3c")
    p.rect(x - 4, seat_y, w + 10, 1, "#c98d5a")
    p.rect(x - 2, seat_y + 5, 2, 2, "#6b4a30")
    p.rect(x + w + 1, seat_y + 5, 2, 2, "#6b4a30")
    p.ellipse(x - 8, seat_y + 5, w + 24, 6, "#2c4433")  # 落影


def gate(p: Px, x, y, w=22, h=30, wood="#7a563a", light="#a67c4f"):
    """侧向的木门/拱门（门户标识）。"""
    p.rect(x, y - h, 4, h, wood)
    p.rect(x + w, y - h, 4, h, wood)
    p.rect(x, y - h - 4, w + 4, 5, light)
    p.rect(x + 4, y - h + 4, w - 4, 3, wood)
    p.rect(x + 8, y - h + 8, w - 12, h - 12, "#2b241d")
    p.rect(x + 8, y - h + 8, w - 12, 2, "#5c4a38")


def planks(p: Px, x, y, w, h, base="#a67c4f", line="#7a563a", light="#c49a68", step=7, vertical=True):
    p.rect(x, y, w, h, base)
    if vertical:
        for xx in range(x + step, x + w, step):
            p.vline(xx, y, h, line)
        for xx in range(x + 3, x + w, step * 2):
            p.vline(xx, y + 2, h - 4, light)
    else:
        for yy in range(y + step, y + h, step):
            p.hline(x, yy, w, line)
        for yy in range(y + 2, y + h, step * 2):
            p.hline(x, yy, w, light)


def shore_waves(p: Px, x, y, w, seed):
    rng = random.Random(seed)
    for row in range(6):
        base_y = y + row * 4
        xx = x
        while xx < x + w:
            seg = rng.randint(8, 26)
            off = rng.randint(0, 3)
            p.hline(xx, base_y + off, seg, "#d9ece4" if row % 2 == 0 else "#a8cfc6", 1)
            xx += seg + rng.randint(4, 12)


def shells(p: Px, region, seed):
    rng = random.Random(seed)
    x, y, w, h = region
    for _ in range(10):
        xx = x + int(rng.random() * w)
        yy = y + int(rng.random() * h)
        kind = rng.randrange(3)
        if kind == 0:
            p.ellipse(xx, yy, 5, 4, "#f0dfc2")
            p.hline(xx + 4, yy + 1, 2, "#d9b48a")
        elif kind == 1:
            p.poly([(xx, yy), (xx + 5, yy), (xx + 2, yy + 4)], "#f2c14e")
        else:
            p.ellipse(xx, yy, 4, 3, "#e9a0a0")


def seagull(p: Px, x, y, scale=1.0):
    w = max(3, int(5 * scale))
    p.hline(x, y, w, "#f4f1e8")
    p.px(x - 1, y - 1, "#f4f1e8")
    p.px(x + w, y - 1, "#f4f1e8")


# ---------------------------------------------------------------- 花园
def garden_base(lanterns_lit: bool = True) -> Image.Image:
    img = Image.new("RGB", (W * S, H * S), "#42694b")
    p = Px(img)
    grass_ground(p, 0, 0, W, H, "#42694b", "#37593f", "#4e7654", seed=11)

    # 后方树冠带（视觉纵深，像从高处看到的果园/树篱）
    for i, (cx, cy, size) in enumerate(
        ((40, 22, 26), (110, 14, 30), (196, 18, 32), (352, 24, 24))
    ):
        canopy(p, cx, cy, size, dark="#2b4a39", mid="#38604a", light="#4e7654", seed=40 + i)
    bush(p, 6, 44, 26, 14, "#2b4a39", "#38604a", "#4e7654")
    bush(p, 340, 46, 30, 14, "#2b4a39", "#38604a", "#4e7654")

    # 顶边木栅栏（场景边界；可走区在其下方）
    wooden_fence(p, 0, 52, W, post="#6b4f36", rail="#a67c4f", step=24)

    # 主路径：左侧 HOME 门 → 中央 → 右侧 BEACH 门
    dirt_path(p, [(0, 172), (58, 178), (128, 190), (210, 182), (300, 176), (384, 168)], 12, seed=5)
    dirt_path(p, [(128, 190), (150, 232), (206, 244)], 10, seed=6)

    # 池塘（左中）+ 睡莲
    pond(p, 40, 120, 96, 52)

    # 花圃（中上两排 + 右下角一畦）
    for row in range(2):
        yy = 92 + row * 22
        p.rect(150, yy, 96, 14, "#5a4a38")
        flowers(p, 152, yy, 92, seed=20 + row, palette=["#e4938b", "#f2c14e", "#d98fb0", "#f4f1e8"])
    p.rect(268, 196, 74, 14, "#5a4a38")
    flowers(p, 270, 196, 70, seed=31, palette=["#9fb4d8", "#d98fb0", "#f4f1e8"])

    # 大树 + 秋千（右侧，秋千是用户点名的场景装置）
    tree(p, 308, 152, 40, dark="#2f5340", mid="#3f6b4e", light="#5c8a5c", seed=71)
    swing(p, 284, 118, 150, 30)
    # 秋千旁长椅
    bench(p, 230, 132)
    p.ellipse(226, 140, 44, 7, "#2c4433")
    lantern(p, 176, 150, lit=lanterns_lit)
    lantern(p, 30, 168, lit=lanterns_lit)

    # 右侧 BEACH 门户（栅栏缺口 + 门柱）
    gate(p, 356, 170, 24, 32)
    # 左侧 HOME 门户
    gate(p, 2, 176, 24, 32)

    # 小树/灌木点缀
    tree(p, 54, 210, 20, dark="#2f5340", mid="#3f6b4e", light="#5c8a5c", seed=72)
    bush(p, 120, 214, 24, 12)
    bush(p, 210, 226, 22, 12, "#2c5742", "#3f6b4e", "#5c8a5c")
    bush(p, 330, 236, 26, 12)

    # 花园灯串：从树冠到门柱，一点点暖光
    for i in range(16):
        t = i / 15
        x = int(60 + 290 * t)
        y = int(58 + 10 * ((t * 4) % 1))
        p.px(x, y, "#3a2a20")
        if i % 2 == 0:
            p.rect(x - 1, y + 1, 2, 2, "#f2c14e")

    return p.composite()


def garden_day() -> Image.Image:
    img = garden_base(lanterns_lit=False)
    p = Px(img)
    # 日光是暖的：低对比高光 + 天空反射
    p.glow(0, 0, 300, 180, "#ffe3b8", 20)
    p.glow_rect(0, 0, W, 40, "#fff3d0", 18)
    # 蝴蝶/飞虫
    for x, y in ((170, 150), (200, 236), (262, 92), (92, 158)):
        p.px(x, y, "#f4e1a0")
        p.px(x + 1, y - 1, "#fff3d0")
    return p.composite()


def garden_night() -> Image.Image:
    img = garden_base()
    # 夜蓝罩色
    solid = Image.new("RGB", img.size, "#1a2b4a")
    img = Image.blend(img, solid, 0.34)
    p = Px(img)
    # 月亮与星（顶部留空的天空区）
    p.ellipse(262, 14, 24, 24, "#f2d98a")
    p.ellipse(267, 12, 17, 17, "#e8cf7a")
    p.glow(250, 4, 48, 44, "#f2d98a", 36)
    for x, y in ((30, 20), (70, 12), (120, 30), (170, 14), (240, 24), (300, 40), (350, 54)):
        p.px(x, y, "#f4f1e8")
    # 灯笼与路径暖光
    for x, y in ((176, 150), (30, 168)):
        p.glow(x - 16, y - 20, 36, 32, "#f2c14e", 80)
    p.glow(96, 60, 200, 140, "#f2c14e", 18)
    # 萤火虫
    for x, y in (
        (60, 200), (72, 214), (96, 190), (140, 216), (188, 204), (232, 220),
        (258, 178), (286, 238), (322, 198), (340, 220), (200, 168), (116, 232),
    ):
        p.rect(x, y, 2, 2, "#d9f27a")
        p.glow(x - 4, y - 4, 10, 10, "#d9f27a", 120)
    # 池塘月光倒影
    p.glow(48, 120, 82, 46, "#9fb4d8", 30)
    return p.composite()


def garden_rain() -> Image.Image:
    img = garden_base()
    solid = Image.new("RGB", img.size, "#5d7484")
    img = Image.blend(img, solid, 0.26)
    p = Px(img)
    # 雨云阴影（整体压暗 + 冷色）
    p.glow_rect(0, 0, W, H, "#4b5f6e", 34)
    # 雨丝（斜向、两层）
    rng = random.Random(7)
    for _ in range(420):
        x = rng.randrange(-20, W)
        y = rng.randrange(0, H)
        length = rng.randint(4, 9)
        p.hline(x, y, 1, "#c8d8e0", 1)
        p.d.rectangle(
            [x * S, y * S, (x + 1) * S - 1, (y + length) * S - 1],
            fill=(200, 216, 224, 70),
        )
    # 地面反光
    p.glow(0, 170, W, 80, "#a8c4cc", 22)
    # 灯笼在雨里更亮
    for x, y in ((176, 150), (30, 168), (306, 120), (358, 168)):
        p.glow(x - 20, y - 26, 44, 40, "#f2c14e", 100)
    return p.composite()


# ---------------------------------------------------------------- 海边
def pier(p: Px, x, y, w, h):
    """从沙滩伸进海里的木栈桥（俯视：横板 + 两侧栏杆柱）。"""
    # 桥台（岸上）
    p.rect(x - 4, y + h - 14, w + 8, 14, "#6b4a30")
    p.rect(x - 4, y + h - 14, w + 8, 2, "#a67c4f")
    # 桥面
    p.rect(x, y, w, h, "#8a6242")
    for yy in range(y + 4, y + h, 7):
        p.hline(x, yy, w, "#6b4a30")
        p.hline(x, yy + 1, w, "#a67c4f")
    p.rect(x, y, 2, h, "#5c3f2c")
    p.rect(x + w - 2, y, 2, h, "#5c3f2c")
    # 两侧栏杆柱
    for py in (y + 12, y + 52, y + h - 48):
        p.rect(x - 3, py, 3, 6, "#5c3f2c")
        p.rect(x + w, py, 3, 6, "#5c3f2c")
    # 系船桩与倒影
    p.rect(x + w - 7, y + h - 20, 4, 14, "#7a563a")
    p.ellipse(x + w - 10, y + h - 8, 10, 4, "#2f6072")
    # 水面阴影/反光
    p.rect(x + w, y + 10, 2, h - 26, "#5d7484")
    p.hline(x + 3, y + 2, w - 6, "#c9b38a")


def beach_base() -> Image.Image:
    img = Image.new("RGB", (W * S, H * S), "#c7ae7f")
    p = Px(img)

    # 海（上 5 行 = 逻辑格 0-4，不可走）
    for y in range(0, 92):
        t = y / 91
        color = (
            int(47 + 20 * t),
            int(94 + 26 * t),
            int(110 + 20 * t),
        )
        p.hline(0, y, W, color)
    # 远海亮线 + 波浪
    p.hline(0, 6, W, "#5f9299", 2)
    p.hline(0, 18, W, "#4f7f8a", 1)
    shore_waves(p, 0, 60, W, seed=9)
    # 浪花（岸边）
    for y in range(88, 96):
        p.hline(0, y, W, "#cfe3d8" if y % 2 == 0 else "#a8cfc6", 1)
    # 湿沙
    p.rect(0, 94, W, 22, "#cbb587")
    p.rect(0, 94, W, 3, "#b89e73")
    # 干沙（带颗粒）
    grass_ground(p, 0, 116, W, H - 116, "#c7ae7f", "#b49a6d", "#d9c093", seed=41)
    # 沙滩缓坡/小路：左门到右侧栈桥
    dirt_path(p, [(0, 150), (70, 160), (150, 172), (240, 168), (330, 158)], 10, "#d4bb8c", "#e6cfa4", "#bda172", seed=12)

    # 左侧礁石群
    for i, (rx, ry, rw, rh) in enumerate(((10, 190, 34, 24), (40, 206, 28, 20), (16, 220, 20, 14))):
        p.ellipse(rx, ry, rw, rh, "#6f7466")
        p.ellipse(rx + 4, ry + 2, rw - 10, rh - 8, "#878c7a")
        p.hline(rx + 6, ry + 6, rw - 14, "#a7ac95", 1)
    # 右侧栈桥（从沙滩伸进海里）
    pier(p, 306, 24, 22, 142)
    # 沙滩波纹（短划线，避免整片扫描线感）
    rng = random.Random(23)
    for i, yy in enumerate(range(124, 244, 18)):
        for _ in range(6):
            x = rng.randrange(6, W - 40)
            p.hline(x, yy + rng.randint(-2, 2), rng.randint(6, 18), "#d9c093", 1)
        for _ in range(4):
            x = rng.randrange(6, W - 40)
            p.hline(x, yy + rng.randint(-2, 2), rng.randint(6, 14), "#bda172", 1)
    # 漂木长椅
    p.rect(120, 206, 46, 6, "#b59c6a")
    p.rect(120, 206, 46, 2, "#d9c093")
    p.rect(124, 212, 3, 8, "#8a7350")
    p.rect(160, 212, 3, 8, "#8a7350")
    # 贝壳与海星
    shells(p, (60, 170, 200, 50), seed=13)
    p.rect(230, 196, 3, 3, "#e4938b")
    p.px(232, 199, "#e4938b")
    # 沙滩草
    for x, y in ((30, 244), (38, 240), (46, 246), (250, 240), (258, 244), (266, 238)):
        p.rect(x, y, 2, 12, "#6f8a5a")
        p.rect(x - 2, y + 3, 2, 8, "#7f9a66")
    # 左侧 GARDEN 门户
    gate(p, 2, 168, 24, 32, "#8a6242", "#b58e5c")
    # 海鸥
    for x, y, s in ((70, 44, 1.0), (140, 30, 0.8), (212, 52, 1.1), (260, 22, 0.7)):
        seagull(p, x, y, s)
    # 远处帆船
    p.poly([(196, 46), (196, 36), (204, 46)], "#f4f1e8")
    p.rect(190, 46, 16, 2, "#6b5136")
    return p.composite()


def beach_day() -> Image.Image:
    img = beach_base()
    p = Px(img)
    p.glow_rect(0, 0, W, 100, "#ffe9b0", 26)
    p.glow(0, 0, 260, 160, "#ffe3b8", 22)
    # 海面高光
    for x, y in ((40, 30), (90, 48), (150, 22), (230, 40), (280, 56), (330, 18)):
        p.rect(x, y, 3, 1, "#e8f3e4")
    return p.composite()


def beach_dusk() -> Image.Image:
    img = beach_base()
    solid = Image.new("RGB", img.size, "#c47a56")
    img = Image.blend(img, solid, 0.18)
    p = Px(img)
    # 落日与橙色海面
    p.ellipse(244, 28, 34, 34, "#f6c27a")
    p.ellipse(248, 32, 26, 26, "#ffd9a0")
    p.glow(200, 0, 140, 100, "#ff9a66", 70)
    # 海面夕照带（从太阳下方展开）
    for i, y in enumerate(range(64, 92, 5)):
        p.hline(228 - i * 2, y, 40 + i * 7, "#e8a46a", 1)
    # 长影
    p.glow(0, 160, W, 80, "#ff9a66", 20)
    # 飞鸟归巢
    for x, y in ((120, 26), (136, 20), (150, 32)):
        p.hline(x, y, 5, "#3a2a20")
    return p.composite()


def beach_night() -> Image.Image:
    img = beach_base()
    solid = Image.new("RGB", img.size, "#152238")
    img = Image.blend(img, solid, 0.32)
    p = Px(img)
    # 月亮 + 星光
    p.ellipse(150, 14, 24, 24, "#f2d98a")
    p.ellipse(155, 12, 17, 17, "#e8cf7a")
    p.glow(138, 2, 48, 44, "#f2d98a", 34)
    for x, y in ((30, 12), (74, 22), (120, 10), (196, 26), (240, 14), (300, 34), (348, 22)):
        p.px(x, y, "#f4f1e8")
    # 月光海面
    for i, y in enumerate(range(20, 92, 5)):
        p.hline(140 - i * 2, y, 22 + i * 6, "#9fb4d8", 1)
    # 栈桥灯
    p.rect(302, 132, 2, 8, "#5c4a38")
    p.rect(300, 128, 6, 5, "#f6d98a")
    p.glow(290, 116, 26, 24, "#f2c14e", 90)
    # 萤火/磷光
    for x, y in ((60, 120), (84, 132), (120, 118), (170, 128), (210, 116), (250, 130)):
        p.rect(x, y, 1, 1, "#d9f27a")
        p.glow(x - 3, y - 3, 8, 8, "#d9f27a", 70)
    return p.composite()


def beach_rain() -> Image.Image:
    img = beach_base()
    solid = Image.new("RGB", img.size, "#61707c")
    img = Image.blend(img, solid, 0.30)
    p = Px(img)
    rng = random.Random(17)
    for _ in range(460):
        x = rng.randrange(-20, W)
        y = rng.randrange(0, H)
        length = rng.randint(4, 9)
        p.d.rectangle(
            [x * S, y * S, (x + 1) * S - 1, (y + length) * S - 1],
            fill=(200, 216, 224, 66),
        )
    # 海面风浪
    for y in range(20, 90, 8):
        p.hline(0, y, W, "#9fc6cf", 1)
    p.glow(0, 150, W, 90, "#a8c4cc", 20)
    # 栈桥灯在雨雾里
    p.glow(290, 116, 26, 24, "#f2c14e", 80)
    return p.composite()


# ---------------------------------------------------------------- 输出
def label(img: Image.Image, text: str) -> Image.Image:
    out = Image.new("RGB", (img.width, img.height + 34 * S // 2), "#141a18")
    out.paste(img, (0, 0))
    d = ImageDraw.Draw(out)
    try:
        font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 13 * S)
    except OSError:
        font = ImageFont.load_default()
    d.text((10 * S, img.height + 4 * S), text, fill="#f4f1e8", font=font)
    return out


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    scenes = [
        ("garden-day", "花园 · 晴日（午后暖光）", garden_day),
        ("garden-night", "花园 · 夜晚（灯串 / 萤火）", garden_night),
        ("garden-rain", "花园 · 雨天（雨丝 / 灯影）", garden_rain),
        ("beach-day", "海边 · 晴日（海风）", beach_day),
        ("beach-dusk", "海边 · 黄昏（落日）", beach_dusk),
        ("beach-night", "海边 · 夜晚（月光 / 磷光）", beach_night),
        ("beach-rain", "海边 · 雨天（风浪）", beach_rain),
    ]
    images = []
    for slug, title, builder in scenes:
        img = builder()
        images.append(img)
        path = os.path.join(OUT_DIR, f"{slug}.png")
        img.save(path)
        print("saved", path, img.size)

    # 总览图：2 列 × 4 行缩略图 + 右下角说明卡
    thumb_w, thumb_h = 640, 427
    cols, rows = 2, 4
    pad = 16
    overview = Image.new("RGB", (cols * thumb_w + pad * 3, rows * thumb_h + pad * 5), "#101614")
    for index in range(cols * rows):
        x = pad + (index % cols) * (thumb_w + pad)
        y = pad + (index // cols) * (thumb_h + pad)
        if index < len(images):
            img = images[index]
            title = scenes[index][1]
            thumb = img.resize((thumb_w, thumb_h), Image.LANCZOS)
            d = ImageDraw.Draw(thumb)
            try:
                font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 22)
            except OSError:
                font = ImageFont.load_default()
            d.rectangle([0, thumb_h - 34, thumb_w, thumb_h], fill=(20, 26, 24, 220))
            d.text((12, thumb_h - 30), title, fill="#f4f1e8", font=font)
            overview.paste(thumb, (x, y))
            continue
        # 说明卡
        card = Image.new("RGB", (thumb_w, thumb_h), "#18201d")
        d = ImageDraw.Draw(card)
        try:
            title_font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 30)
            body_font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 22)
        except OSError:
            title_font = ImageFont.load_default()
            body_font = ImageFont.load_default()
        d.text((28, 34), "M2 户外场景 · 方向稿", fill="#f2c14e", font=title_font)
        lines = [
            "· 与 A+C 小屋同一套像素语言与调色板",
            "· 24×16 网格 / 384×256 vpx，相机取景待定",
            "· 花园：秋千（树冠下）、池塘、花圃、长椅、两侧门户",
            "· 海边：浪线、栈桥、贝壳、礁石、海鸥、归途木门",
            "· 时间-天气：晴 / 黄昏 / 夜（月光 + 萤火 / 磷光）/ 雨",
            "· 动态：雨雪粒子、浪与反光、云影、树摇、海鸥、视差",
            "· 服务端逻辑不变：20×14 → 24×16 需同步布局与热点",
        ]
        for i, line in enumerate(lines):
            d.text((28, 96 + i * 44), line, fill="#d9e2d6", font=body_font)
        overview.paste(card, (x, y))
    path = os.path.join(OUT_DIR, "outdoor-overview.png")
    overview.save(path)
    print("saved", path, overview.size)


if __name__ == "__main__":
    main()
