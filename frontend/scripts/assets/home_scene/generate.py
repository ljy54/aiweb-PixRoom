"""新小屋 M1b（A+C 视觉方向）程序化像素素材生成器。

一次运行从零产出：

  1. frontend/public/scene/home/*.png         场景图层与窗外天空（1 px = 1 vpx，无抗锯齿）
  2. frontend/public/scene/home/layers.json   图层清单 / 坐标 / 窗洞 / 相机 / 灯光 / 天气映射
  3. frontend/public/scene/home/components.json  10 件重绘版种子家具（pixel_component 同构数据）
  4. docs/assets/2026-11-06-m1b/home-{day,dusk,night,rain}.png
     四张 1536×1024（384×256 的 4 倍 nearest 放大）合成预览

设计基准（见 docs/archive/scene-engine/2026-11-05-scene-engine-design.md §4）：
  - 场景 384×256 vpx（24×16 格 × 16 vpx），墙 y=0..160，地板 y=160..256
  - 相机默认取景 320×224，居中偏移 (32, 16)，只做整数倍缩放
  - 图层顺序 SKY → PARALLAX → BACKDROP → FLOOR → STATIC_FURNITURE →
    DYNAMIC_FURNITURE → ACTOR → EFFECTS → LIGHTING → DOM_OVERLAY
  - A 暖木花园窗为主视觉，C 的夜间灯光/串灯并入全局时间-灯光系统

运行（仓库根目录）：
  python frontend/scripts/assets/home_scene/generate.py

只依赖 Pillow，不读数据库、不访问网络；重复运行结果一致（随机数使用固定种子）。
"""

from __future__ import annotations

import json
import math
import os
import random
import sys

from PIL import Image, ImageDraw, ImageChops

try:  # Windows 控制台默认 GBK，中文输出会乱码
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
except Exception:  # pragma: no cover - 仅影响控制台显示
    pass

# --------------------------------------------------------------------------- 常量

SCENE_W, SCENE_H = 384, 256
CELL = 16
GRID_W, GRID_H = SCENE_W // CELL, SCENE_H // CELL  # 24 x 16
FLOOR_TOP = 160
WALL_H = FLOOR_TOP
CAMERA = {"x": (SCENE_W - 320) // 2, "y": (SCENE_H - 224) // 2, "w": 320, "h": 224}

# 窗洞 = 天空图内容区（窗外只画天空/天气/远景）
WINDOW = {"x": 140, "y": 40, "w": 112, "h": 88}
FRAME = {"x": 126, "y": 34, "w": 140, "h": 110}  # 窗框 + 窗台图，含洞
DOOR = {"x": 308, "y": 48, "w": 64, "h": 112}
CURTAINS = {"x": 112, "y": 26, "w": 168, "h": 128}
BEAM = {"x": 0, "y": 0, "w": SCENE_W, "h": 18}
STRINGS = {"x": 12, "y": 16, "w": 300, "h": 36}

SCENE_DIR = os.path.join("frontend", "public", "scene", "home")
PREVIEW_DIR = os.path.join("docs", "assets", "2026-11-06-m1b")

# A+C 主色板：暖木棕 / 夜蓝 / 奶白 / 薄荷 / 金色灯光
P = {
    "ink": "#241a15",
    "ink_soft": "#33251d",
    "wood_dark": "#3f2c20",
    "wood_deep": "#4a3122",
    "wood": "#6b4a30",
    "wood_warm": "#8a5a3b",
    "wood_light": "#b97a4b",
    "wood_hi": "#d9a76c",
    "night_deep": "#111a2c",
    "night": "#1b2740",
    "night_mid": "#2a3a56",
    "night_light": "#3f5470",
    "blue_light": "#6d8dae",
    "cream": "#f4f1e8",
    "cream_hi": "#fffaf0",
    "cream_dim": "#d8cfbc",
    "cream_shadow": "#b9ae98",
    "mint": "#8fd3c7",
    "mint_mid": "#6bb3a8",
    "mint_deep": "#4f8a82",
    "gold": "#f2c14e",
    "gold_hi": "#ffe6a3",
    "gold_deep": "#c98f2e",
    "leaf": "#5f8a5c",
    "leaf_light": "#9dbf7d",
    "leaf_deep": "#3f6b45",
    "coral": "#dd7a68",
    "rose": "#8a5148",
    "rose_dark": "#6b3f3a",
    "rose_light": "#a86a5c",
    "glass": "#a9d8d2",
}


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
    path = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    return path


# --------------------------------------------------------------------------- 绘制工具


def rgba(color: str, alpha: int = 255) -> tuple[int, int, int, int]:
    h = color.lstrip("#")
    return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), alpha


def mix(a: str, b: str, t: float) -> str:
    """两色线性插值，返回 #RRGGBB。"""
    ta, tb = rgba(a), rgba(b)
    t = max(0.0, min(1.0, t))
    return "#%02x%02x%02x" % tuple(
        int(round(ta[i] + (tb[i] - ta[i]) * t)) for i in range(3)
    )


def shade(color: str, factor: float) -> str:
    """factor<1 变暗，>1 变亮（夹紧）。"""
    rgb = rgba(color)[:3]
    return "#%02x%02x%02x" % tuple(min(255, int(round(c * factor))) for c in rgb)


class Canvas:
    """以 vpx 为坐标的全彩 RGBA 画布；半透明效果画在独立 overlay，保存时合成。"""

    def __init__(self, w: int, h: int, fill: str | None = None):
        self.w, self.h = w, h
        self.img = Image.new("RGBA", (w, h), rgba(fill) if fill else (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.img)
        self.ov = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        self.od = ImageDraw.Draw(self.ov)

    # -- 不透明 -------------------------------------------------------------
    def rect(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.d.rectangle([x, y, x + w - 1, y + h - 1], fill=rgba(color, alpha))

    def px(self, x, y, color, alpha=255):
        self.d.point((x, y), fill=rgba(color, alpha))

    def hline(self, x, y, w, color, alpha=255):
        self.rect(x, y, w, 1, color, alpha)

    def vline(self, x, y, h, color, alpha=255):
        self.rect(x, y, 1, h, color, alpha)

    def line(self, pts, color, width=1, alpha=255):
        self.d.line(pts, fill=rgba(color, alpha), width=width)

    def polyline(self, pts, color, width=1, alpha=255):
        self.d.line(pts, fill=rgba(color, alpha), width=width, joint="curve")

    def ellipse(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.d.ellipse([x, y, x + w - 1, y + h - 1], fill=rgba(color, alpha))

    def poly(self, pts, color, alpha=255):
        self.d.polygon(pts, fill=rgba(color, alpha))

    def grad_v(self, x, y, w, h, top: str, bottom: str, stops: int = 0):
        """竖向渐变，逐行填充；可选 3 段中间停靠点。"""
        for i in range(h):
            t = i / max(1, h - 1)
            self.hline(x, y + i, w, mix(top, bottom, t))

    def grad_v3(self, x, y, w, h, top: str, mid: str, bottom: str):
        half = max(1, h // 2)
        self.grad_v(x, y, w, half, top, mid)
        self.grad_v(x, y + half, w, h - half, mid, bottom)

    # -- 半透明（overlay） ---------------------------------------------------
    def orect(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.od.rectangle([x, y, x + w - 1, y + h - 1], fill=rgba(color, alpha))

    def opx(self, x, y, color, alpha=255):
        self.od.point((x, y), fill=rgba(color, alpha))

    def ohline(self, x, y, w, color, alpha=255):
        self.orect(x, y, w, 1, color, alpha)

    def ovline(self, x, y, h, color, alpha=255):
        self.orect(x, y, 1, h, color, alpha)

    def oellipse(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        self.od.ellipse([x, y, x + w - 1, y + h - 1], fill=rgba(color, alpha))

    def opoly(self, pts, color, alpha=255):
        self.od.polygon(pts, fill=rgba(color, alpha))

    def punch(self, x, y, w, h):
        """挖空为完全透明（用于窗洞等让位区域）。"""
        if w <= 0 or h <= 0:
            return
        self.img.paste((0, 0, 0, 0), (x, y, x + w, y + h))
        self.ov.paste((0, 0, 0, 0), (x, y, x + w, y + h))

    # -- 合成与输出 ----------------------------------------------------------
    def flatten(self) -> Image.Image:
        return Image.alpha_composite(self.img, self.ov)

    def save(self, path: str) -> Image.Image:
        img = self.flatten()
        img.save(path)
        return img


class Sprite:
    """调色板 + 索引的像素组件画布（palette[0] = 透明）。"""

    def __init__(self, w: int, h: int):
        self.w, self.h = w, h
        self.palette: list[str] = ["#00000000"]
        self._index = {"#00000000": 0}
        self.data = [0] * (w * h)

    # -- 调色板 -------------------------------------------------------------
    def color(self, c: str) -> int:
        key = c.upper()
        if key not in self._index:
            self._index[key] = len(self.palette)
            self.palette.append(key)
        return self._index[key]

    def get(self, x: int, y: int) -> int:
        if 0 <= x < self.w and 0 <= y < self.h:
            return self.data[y * self.w + x]
        return 0

    def set(self, x: int, y: int, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.data[y * self.w + x] = self.color(c) if isinstance(c, str) else c

    # -- 图元 ---------------------------------------------------------------
    def rect(self, x, y, w, h, c):
        idx = self.color(c) if isinstance(c, str) else c
        for yy in range(max(0, y), min(self.h, y + h)):
            base = yy * self.w
            for xx in range(max(0, x), min(self.w, x + w)):
                self.data[base + xx] = idx

    def px(self, x, y, c):
        self.set(x, y, c)

    def hline(self, x, y, w, c):
        self.rect(x, y, w, 1, c)

    def vline(self, x, y, h, c):
        self.rect(x, y, 1, h, c)

    def line(self, x0, y0, x1, y1, c):
        idx = self.color(c) if isinstance(c, str) else c
        x0, y0, x1, y1 = int(x0), int(y0), int(x1), int(y1)
        dx, dy = abs(x1 - x0), abs(y1 - y0)
        sx = 1 if x0 < x1 else -1
        sy = 1 if y0 < y1 else -1
        err = dx - dy
        while True:
            if 0 <= x0 < self.w and 0 <= y0 < self.h:
                self.data[y0 * self.w + x0] = idx
            if x0 == x1 and y0 == y1:
                break
            e2 = 2 * err
            if e2 > -dy:
                err -= dy
                x0 += sx
            if e2 < dx:
                err += dx
                y0 += sy

    def polyline(self, pts, c):
        for i in range(len(pts) - 1):
            self.line(pts[i][0], pts[i][1], pts[i + 1][0], pts[i + 1][1], c)

    def ellipse(self, x, y, w, h, c):
        idx = self.color(c) if isinstance(c, str) else c
        if w <= 0 or h <= 0:
            return
        cx, cy, rx, ry = x + w / 2, y + h / 2, w / 2, h / 2
        for py in range(max(0, y), min(self.h, y + h)):
            for px_ in range(max(0, x), min(self.w, x + w)):
                dx = (px_ + 0.5 - cx) / rx
                dy = (py + 0.5 - cy) / ry
                if dx * dx + dy * dy <= 1.0:
                    self.data[py * self.w + px_] = idx

    def poly(self, pts, c):
        idx = self.color(c) if isinstance(c, str) else c
        ys = [p[1] for p in pts]
        top, bottom = int(math.floor(min(ys))), int(math.ceil(max(ys)))
        for y in range(max(0, top), min(self.h, bottom + 1)):
            yc = y + 0.5
            xs = []
            for i in range(len(pts)):
                x1, y1 = pts[i]
                x2, y2 = pts[(i + 1) % len(pts)]
                if (y1 <= yc < y2) or (y2 <= yc < y1):
                    xs.append(x1 + (yc - y1) / (y2 - y1) * (x2 - x1))
            xs.sort()
            for i in range(0, len(xs) - 1, 2):
                xa, xb = xs[i], xs[i + 1]
                start = max(0, int(math.ceil(xa - 0.5)))
                end = min(self.w - 1, int(math.ceil(xb - 0.5)) - 1)
                for x in range(start, end + 1):
                    self.data[y * self.w + x] = idx

    def outline(self, c: str = P["ink"]):
        """给所有不透明像素加 1px 外描边（4 邻域）。"""
        idx = self.color(c)
        solid = [v != 0 for v in self.data]
        for y in range(self.h):
            for x in range(self.w):
                if solid[y * self.w + x]:
                    continue
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < self.w and 0 <= ny < self.h and solid[ny * self.w + nx]:
                        self.data[y * self.w + x] = idx
                        break

    def shadow(self, c: str, dx: int = 1, dy: int = 1):
        """在已有像素右下方补 1px 投影（不覆盖已有像素）。"""
        idx = self.color(c)
        solid = [v != 0 for v in self.data]
        for y in range(self.h - 1, -1, -1):
            for x in range(self.w - 1, -1, -1):
                if solid[y * self.w + x]:
                    continue
                for ox, oy in ((dx, 0), (0, dy)):
                    nx, ny = x - ox, y - oy
                    if 0 <= nx < self.w and 0 <= ny < self.h and solid[ny * self.w + nx]:
                        self.data[y * self.w + x] = idx
                        break

    # -- 输出 ---------------------------------------------------------------
    def to_image(self) -> Image.Image:
        img = Image.new("RGBA", (self.w, self.h), (0, 0, 0, 0))
        pix = img.load()
        for i, v in enumerate(self.data):
            if v == 0:
                continue
            pix[i % self.w, i // self.w] = rgba(self.palette[v])
        return img

    def used_colors(self) -> int:
        return len({v for v in self.data if v})


# --------------------------------------------------------------------------- 场景建筑层


def build_wall() -> Image.Image:
    """384×160 墙面：暖棕灰泥 + 木护墙板 + 踢脚线，窗洞处完全透明。"""
    cv = Canvas(SCENE_W, WALL_H)

    # 灰泥主体（比家具木色更亮、更灰，避免暖棕糊成一片）
    for y in range(0, 122):
        t = min(1.0, y / 40.0)
        cv.hline(0, y, SCENE_W, mix("#463c33", "#605247", t))

    # 板条墙：每 48px 一根 3px 木条（高光/木色/暗缝），比壁纸更像“能住的木屋”
    for x in range(20, SCENE_W, 48):
        cv.vline(x, 22, 99, "#78654f")
        cv.vline(x + 1, 22, 99, "#6d5c49")
        cv.vline(x + 2, 22, 99, "#453a32")
        cv.opx(x + 1, 22, "#8a7761", 90)

    # 灰泥颗粒（固定种子，保证可重跑）
    rnd = random.Random(20261106)
    for _ in range(320):
        x = rnd.randrange(0, SCENE_W)
        y = rnd.randrange(22, 122)
        c = "#5e5147" if rnd.random() < 0.5 else "#4a3f37"
        cv.opx(x, y, c, 70)

    # 顶角线（在梁下再压一道结构线）
    cv.rect(0, 18, SCENE_W, 4, "#6b5138")
    cv.hline(0, 18, SCENE_W, "#8f6c48")
    cv.hline(0, 21, SCENE_W, "#3a2c21")
    cv.ohline(0, 22, SCENE_W, "#1d1712", 60)

    # 墙面靠近腰线处更暗（室内体积感）
    for i in range(8):
        cv.ohline(0, 121 - i, SCENE_W, "#241a15", 5 * i)

    # 挂镜线 / 腰线
    cv.rect(0, 121, SCENE_W, 2, "#33251b")
    cv.rect(0, 123, SCENE_W, 6, "#7a5338")
    cv.hline(0, 123, SCENE_W, "#a87a52")
    cv.hline(0, 128, SCENE_W, "#33251b")

    # 护墙板：32px 一块凸板（外框 + 内凹 + 高光）
    cv.rect(0, 129, SCENE_W, 23, "#4f3a2b")
    for x in range(0, SCENE_W, 32):
        cv.rect(x + 2, 131, 28, 18, "#573f2e")
        cv.rect(x + 3, 132, 26, 16, "#4a3426")
        cv.hline(x + 3, 132, 26, "#6a4c35")
        cv.vline(x + 3, 132, 16, "#634632")
        cv.hline(x + 3, 147, 26, "#38281d")
        cv.vline(x, 129, 23, "#38281d")
        cv.vline(x + 1, 129, 23, "#6a4c35")
    cv.hline(0, 129, SCENE_W, "#6f5138")
    cv.ohline(0, 150, SCENE_W, "#241a15", 90)

    # 踢脚线
    cv.rect(0, 152, SCENE_W, 8, "#33251b")
    cv.hline(0, 152, SCENE_W, "#5c4030")
    cv.hline(0, 153, SCENE_W, "#4a3426")
    cv.hline(0, 159, SCENE_W, "#1d1712")

    # 窗洞：外圈深色阴影 + 挖空
    wx, wy, ww, wh = WINDOW["x"], WINDOW["y"], WINDOW["w"], WINDOW["h"]
    cv.rect(wx - 3, wy - 3, ww + 6, wh + 6, "#1d1712")
    cv.rect(wx - 2, wy - 2, ww + 4, wh + 4, "#2a211b")
    cv.punch(wx, wy, ww, wh)

    # 窗下墙面被窗台压暗
    cv.ohline(wx - 6, wy + wh + 2, ww + 12, "#1d1712", 70)
    return cv.save(out_path(SCENE_DIR, "wall.png"))


def build_floor() -> Image.Image:
    """384×96 地板（y=160 起）：宽窄不一的横向木板 + 低调板缝 + 木节。"""
    cv = Canvas(SCENE_W, SCENE_H - FLOOR_TOP)
    h = SCENE_H - FLOOR_TOP

    # 由远及近的暗度渐变（靠墙略亮，贴近镜头略暗，但不做强烈对比）
    for y in range(h):
        t = y / (h - 1)
        cv.hline(0, y, SCENE_W, mix("#7d5939", "#54402a", t))

    rnd = random.Random(97)
    rows = []
    y = 0
    heights = [13, 11, 15, 12, 14, 10, 16, 11]
    i = 0
    while y < h:
        ph = heights[i % len(heights)]
        rows.append((y, min(ph, h - y)))
        y += ph
        i += 1

    for idx, (py, ph) in enumerate(rows):
        # 板缝：只有 1px 暗线 + 极弱下沿高光，不再像台阶
        if py > 0:
            cv.hline(0, py, SCENE_W, "#4a3222")
            cv.ohline(0, py + 1, SCENE_W, "#8a6242", 40)
        # 错缝竖线：每行错开，长度只到本行
        off = (idx * 53) % 96
        x = off
        while x < SCENE_W:
            cv.vline(x, py + 1, ph - 1, "#4d3524")
            cv.opx(x + 1, py + 2, "#7f5b3b", 70)
            x += 78 + (idx % 3) * 14
        # 木纹：贴本行底部的淡横向纹理
        for _ in range(4):
            gx = rnd.randrange(0, SCENE_W - 30)
            cv.ohline(gx, py + rnd.randrange(2, max(3, ph - 1)), rnd.randrange(12, 30), "#46301f", 45)

    # 木节
    for kx, ky in ((64, 22), (208, 48), (322, 74), (152, 88)):
        cv.ellipse(kx, ky, 4, 3, "#4a3122")
        cv.ellipse(kx + 1, ky + 1, 2, 1, "#3f2b1d")
        cv.opx(kx + 2, ky, "#8a6242", 90)

    # 左右墙脚与顶部的接触阴影
    for i in range(6):
        cv.ovline(i, 0, h, "#241a15", 22 - i * 3)
        cv.ovline(SCENE_W - 1 - i, 0, h, "#241a15", 22 - i * 3)
    cv.ohline(0, 0, SCENE_W, "#241a15", 90)
    cv.ohline(0, 1, SCENE_W, "#241a15", 50)
    return cv.save(out_path(SCENE_DIR, "floor.png"))


def build_window_frame() -> Image.Image:
    """140×110 窗框 + 窗台；玻璃区域透明只留窗棂与反光。"""
    hx = WINDOW["x"] - FRAME["x"]
    hy = WINDOW["y"] - FRAME["y"]
    hw, hh = WINDOW["w"], WINDOW["h"]
    cv = Canvas(FRAME["w"], FRAME["h"])

    # 框身（比墙更亮，保证窗框从墙面上跳出来）
    cv.rect(hx - 6, hy - 6, hw + 12, hh + 12, "#8a5f3e")
    cv.rect(hx - 6, hy - 6, hw + 12, 3, "#b97a4b")  # 外沿高光
    cv.rect(hx - 6, hy - 6, 3, hh + 12, "#a87a52")
    cv.rect(hx - 6, hy + hh + 3, hw + 12, 3, "#5c3f2c")  # 下沿暗
    cv.rect(hx + hw + 3, hy - 6, 3, hh + 12, "#6b4a30")
    # 内框深槽（窗洞比框身低一层）
    cv.rect(hx - 3, hy - 3, hw + 6, hh + 6, "#33251b")
    cv.rect(hx - 2, hy - 2, hw + 4, hh + 4, "#1d1712")
    cv.punch(hx, hy, hw, hh)

    # 窗棂（十字，3px）
    mid_x = hx + hw // 2 - 1
    mid_y = hy + hh // 2 - 1
    cv.rect(mid_x, hy, 3, hh, "#8a5f3e")
    cv.rect(mid_x, hy, 1, hh, "#b97a4b")
    cv.rect(hx, mid_y, hw, 3, "#8a5f3e")
    cv.hline(hx, mid_y, hw, "#b97a4b")
    cv.vline(mid_x + 2, hy, hh, "#5c3f2c")
    cv.hline(hx, mid_y + 2, hw, "#5c3f2c")

    # 玻璃内侧冷反光
    cv.ovline(hx, hy, hh, "#cfe8ff", 60)
    cv.ohline(hx, hy, hw, "#cfe8ff", 50)
    cv.ohline(hx, hy, hw, "#0d1016", 40)
    cv.ovline(hx, hy, hh, "#0d1016", 30)
    for i in range(5):
        cv.opx(hx + 7 + i * 3, hy + 5 + i * 4, "#ffffff", 26)
    cv.opoly(
        [(hx + 6, hy + hh - 3), (hx + 21, hy + 3), (hx + 26, hy + 3), (hx + 12, hy + hh - 3)],
        "#ffffff",
        13,
    )
    cv.opoly(
        [(hx + 50, hy + hh - 3), (hx + 68, hy + 3), (hx + 71, hy + 3), (hx + 53, hy + hh - 3)],
        "#ffffff",
        9,
    )

    # 窗台（比框宽 8px）：台面 / 立面 / 投影
    sill_top = hy + hh + 6
    cv.rect(0, sill_top, FRAME["w"], 3, "#b97a4b")
    cv.hline(0, sill_top, FRAME["w"], "#d9a76c")
    cv.rect(0, sill_top + 3, FRAME["w"], 5, "#8a5a3b")
    cv.rect(0, sill_top + 8, FRAME["w"], 1, "#4a3122")
    cv.ohline(0, sill_top + 9, FRAME["w"], "#1d1712", 70)
    cv.ohline(0, sill_top + 10, FRAME["w"], "#1d1712", 40)
    # 窗台两端小托块
    cv.rect(2, sill_top + 3, 4, 6, "#7a5338")
    cv.rect(FRAME["w"] - 6, sill_top + 3, 4, 6, "#7a5338")
    return cv.save(out_path(SCENE_DIR, "window-frame.png"))


def build_curtains() -> Image.Image:
    """168×128 窗帘：木杆 + 两片收腰褶皱帘 + 薄荷束带（SWAY 动画可按区域切开）。"""
    cv = Canvas(CURTAINS["w"], CURTAINS["h"])
    W = CURTAINS["w"]

    # 窗帘杆 + 杆头 + 挂钩
    cv.rect(0, 4, W, 3, "#8a5a3b")
    cv.hline(0, 4, W, "#b97a4b")
    cv.hline(0, 6, W, "#4a3122")
    cv.ellipse(0, 3, 6, 6, "#c98f2e")
    cv.ellipse(1, 4, 4, 4, "#f2c14e")
    cv.ellipse(W - 6, 3, 6, 6, "#c98f2e")
    cv.ellipse(W - 5, 4, 4, 4, "#f2c14e")
    for hx in (10, W - 12):
        cv.rect(hx, 6, 2, 3, "#3a2a20")

    def edges(y: int, px: int, width: int) -> tuple[int, int, int]:
        """返回 (x0, x1, 褶宽周期)：束带处收腰、下摆回落。"""
        tie_a, tie_b = 90, 100
        if y < tie_a - 10:
            inset = 0
        elif y < tie_a:
            inset = round((y - (tie_a - 10)) / 10 * 6)
        elif y < tie_b:
            inset = 6
        elif y < tie_b + 18:
            inset = max(0, 6 - round((y - tie_b) / 18 * 6))
        else:
            inset = 0
        return px + inset // 2, px + width - (inset - inset // 2), 7

    def panel(px: int, width: int, inner_face: str):
        top, bottom = 6, 126
        for y in range(top, bottom):
            x0, x1, period = edges(y, px, width)
            for x in range(x0, x1):
                k = (x - x0) % period
                if k == 0:
                    c = "#9b6156"
                elif k == period - 1:
                    c = "#5c3432"
                elif k == period - 2:
                    c = "#663b36"
                else:
                    c = "#7d4a44"
                # 布面纵向明暗：下摆更沉
                if y > 108:
                    c = mix(c, "#4a2b28", (y - 108) / 40)
                cv.px(x, y, c)
            # 杆袋
            if y < top + 3:
                for x in range(x0, x1):
                    cv.px(x, y, "#4a2b28" if y == top + 2 else "#9b6156")
            # 束带（收腰处 5px 宽的薄荷带 + 金扣）
            if 92 <= y < 97:
                for x in range(x0, x1):
                    cv.px(x, y, "#8fd3c7" if y in (93, 94) else "#5d9c93")
            # 帘脚
            if y >= bottom - 5:
                for x in range(x0, x1):
                    cv.px(x, y, "#4a2b28" if y >= bottom - 2 else "#5c3432")
            # 两侧：朝向窗户的一侧受光
            cv.px(x0, y, inner_face)
            cv.px(x1 - 1, y, "#5c3432" if inner_face == "#a86a5c" else inner_face)
        # 束带扣
        cx = px + width // 2
        cv.px(cx, 93, "#f2c14e")
        cv.px(cx, 94, "#c98f2e")
        # 底摆波痕
        for i, fx in enumerate(range(px + 3, px + width - 2, 5)):
            cv.px(fx, bottom - 1 + (i % 2), "#3a2020")

    panel(8, 26, "#a86a5c")
    panel(W - 34, 26, "#a86a5c")

    # 帘子在墙面上的软阴影
    cv.ovline(34, 8, 116, "#1d1712", 40)
    cv.ovline(W - 35, 8, 116, "#1d1712", 60)
    return cv.save(out_path(SCENE_DIR, "curtains.png"))


def build_beam() -> Image.Image:
    """384×18 顶梁（前景结构）：深胡桃木 + 梁下投影。"""
    cv = Canvas(BEAM["w"], BEAM["h"])
    cv.rect(0, 0, BEAM["w"], 3, "#241a15")
    cv.rect(0, 3, BEAM["w"], 9, "#33251d")
    for gy in (6, 9):
        cv.ohline(0, gy, BEAM["w"], "#241a15", 120)
    cv.hline(0, 12, BEAM["w"], "#4a3426")
    cv.hline(0, 13, BEAM["w"], "#6b4a30")
    # 金属加固片
    for bx in (64, 192, 320):
        cv.rect(bx, 2, 8, 11, "#3a2a20")
        cv.hline(bx, 2, 8, "#5c4636")
        cv.px(bx + 2, 5, "#5c4636")
        cv.px(bx + 5, 8, "#5c4636")
    # 梁下投影
    for i in range(5):
        cv.ohline(0, 14 + i, BEAM["w"], "#1d1712", 110 - i * 22)
    return cv.save(out_path(SCENE_DIR, "beam.png"))


def build_door() -> Image.Image:
    """64×112 木门（右侧入口）：门框 + 门板 + 上部小玻璃 + 黄铜把手。"""
    cv = Canvas(DOOR["w"], DOOR["h"])
    w, h = DOOR["w"], DOOR["h"]

    # 门框
    cv.rect(0, 0, w, h, "#6b4a30")
    cv.rect(0, 0, w, 2, "#a87a52")
    cv.rect(0, 0, 2, h, "#8a5a3b")
    cv.rect(w - 2, 0, 2, h, "#4a3122")
    cv.rect(2, h - 2, w - 4, 2, "#2a211b")

    # 门板
    leaf_x, leaf_y, leaf_w, leaf_h = 6, 5, w - 12, h - 5
    cv.rect(leaf_x, leaf_y, leaf_w, leaf_h, "#5a4030")
    cv.rect(leaf_x, leaf_y, leaf_w, 1, "#6f5138")
    for i, dx in enumerate(range(leaf_x + 8, leaf_x + leaf_w, 9)):
        cv.vline(dx, leaf_y, leaf_h - 3, "#4a3226")
        cv.vline(dx + 1, leaf_y, leaf_h - 3, "#6b4a30")

    # 上部小玻璃（磨砂 + 十字棂）
    gx, gy, gw, gh = leaf_x + 10, leaf_y + 9, leaf_w - 20, 30
    cv.rect(gx - 2, gy - 2, gw + 4, gh + 4, "#3f2c20")
    cv.rect(gx, gy, gw, gh, "#3f5470")
    cv.grad_v(gx, gy, gw, gh, "#5b7b9e", "#2a3a56")
    cv.rect(gx + gw // 2 - 1, gy, 2, gh, "#7a5338")
    cv.rect(gx, gy + gh // 2 - 1, gw, 2, "#7a5338")
    cv.ohline(gx, gy, gw, "#cfe8ff", 70)
    cv.opx(gx + 3, gy + 5, "#ffffff", 60)

    # 下部两块凹板
    for (py, ph) in ((leaf_y + 47, 20), (leaf_y + 72, 26)):
        cv.rect(leaf_x + 9, py, leaf_w - 18, ph, "#4a3226")
        cv.hline(leaf_x + 9, py, leaf_w - 18, "#3a2a20")
        cv.vline(leaf_x + 9, py, ph, "#3a2a20")
        cv.hline(leaf_x + 10, py + ph - 1, leaf_w - 18, "#6b4a30")

    # 把手 / 铰链 / 门槛
    cv.rect(leaf_x + leaf_w - 9, leaf_y + 58, 4, 4, "#c98f2e")
    cv.rect(leaf_x + leaf_w - 8, leaf_y + 59, 2, 2, "#f2c14e")
    cv.rect(leaf_x + leaf_w - 7, leaf_y + 64, 1, 2, "#2a211b")
    for hy in (14, 52, 92):
        cv.rect(leaf_x, hy, 2, 5, "#2a211b")
    cv.rect(3, h - 5, w - 6, 3, "#2a211b")
    cv.hline(4, h - 5, w - 8, "#4a3122")

    # 门缝透光（夜间由 LIGHTING 加强，这里只留暖色细线）
    cv.ohline(3, h - 3, w - 6, "#f2c14e", 60)
    cv.ovline(leaf_x + leaf_w, leaf_y, leaf_h - 4, "#1d1712", 60)
    return cv.save(out_path(SCENE_DIR, "door.png"))


def build_foreground() -> Image.Image:
    """384×256 前景遮挡：垂枝 + 左右下角剪影，压出纵深；中央留空放家具。

    前景元素比室内家具更大、更暗（近镜头 + 背光剪影），只保留 1px 薄荷/暖色边缘光。
    """
    cv = Canvas(SCENE_W, SCENE_H)

    def leaf(x, y, w, h, fill, rim):
        cv.ellipse(x, y, w, h, fill)
        cv.px(x + 1, y + 1, rim)
        cv.px(x + w - 2, y + h - 2, fill)

    # 左上垂枝（从梁底垂下）
    cv.polyline([(3, 18), (7, 32), (12, 46), (18, 60), (24, 74), (30, 90)], "#24331f")
    cv.polyline([(12, 46), (22, 52), (30, 58)], "#24331f")
    for lx, ly, lw, lh in (
        (-2, 22, 11, 8), (6, 34, 12, 8), (0, 44, 11, 7),
        (10, 50, 12, 8), (4, 62, 11, 7), (16, 66, 13, 8),
        (10, 78, 11, 7), (22, 82, 12, 8), (17, 94, 11, 7),
        (26, 56, 10, 6), (30, 64, 9, 6),
    ):
        leaf(lx, ly, lw, lh, "#2a3d2b", "#3f5a34")
    for gx, gy in ((8, 30), (14, 54), (26, 70), (18, 86)):
        cv.px(gx, gy, "#8fd3c7")

    # 右上垂枝（短一些，别挡挂钟）
    cv.polyline([(SCENE_W - 1, 18), (SCENE_W - 8, 32), (SCENE_W - 16, 46), (SCENE_W - 24, 60)], "#24331f")
    for lx, ly, lw, lh in (
        (SCENE_W - 12, 24, 11, 8), (SCENE_W - 22, 36, 12, 8),
        (SCENE_W - 16, 50, 11, 7), (SCENE_W - 30, 54, 11, 7),
        (SCENE_W - 24, 66, 10, 6),
    ):
        leaf(lx, ly, lw, lh, "#2a3d2b", "#3f5a34")
    for gx, gy in ((SCENE_W - 18, 40), (SCENE_W - 28, 58)):
        cv.px(gx, gy, "#8fd3c7")

    # 左下角叶片簇（压住角落，不侵入家具区）
    cv.poly([(0, 256), (0, 204), (10, 212), (26, 226), (36, 246), (36, 256)], "#1b2617")
    cv.poly([(0, 256), (0, 226), (12, 234), (24, 248), (24, 256)], "#22301b")
    for lx, ly, lw, lh in ((0, 206, 16, 10), (8, 220, 18, 11), (0, 230, 15, 10)):
        leaf(lx, ly, lw, lh, "#2a3a22", "#3a4f2c")
    cv.px(5, 210, "#8fd3c7")
    cv.px(14, 226, "#8fd3c7")

    # 右下角：叠放的书 + 杯子剪影（暖色轮廓，暗示室内光）
    cv.rect(340, 232, 44, 12, "#2a1d15")
    cv.rect(342, 230, 40, 3, "#4a3628")
    cv.rect(346, 222, 34, 9, "#33251b")
    cv.rect(348, 220, 30, 3, "#5c4636")
    cv.rect(354, 210, 12, 11, "#3f2c20")
    cv.rect(355, 210, 10, 2, "#6b4a30")
    cv.px(358, 208, "#5c4636")
    cv.px(362, 212, "#c98f2e")
    cv.hline(342, 243, 42, "#1d1712")
    cv.ohline(340, 244, 44, "#f2c14e", 34)

    # 底部压边
    for i in range(3):
        cv.ohline(0, SCENE_H - 1 - i, SCENE_W, "#1d1712", 80 - i * 22)
    return cv.save(out_path(SCENE_DIR, "foreground.png"))




# --------------------------------------------------------------------------- 窗外天空


def build_sky(mode: str) -> Image.Image:
    """窗洞内容区 112×88：只有天空 / 天气 / 远景（山丘、树、月亮、雨幕）。"""
    w, h = WINDOW["w"], WINDOW["h"]
    cv = Canvas(w, h)
    rnd = random.Random(406 + len(mode))

    if mode == "day":
        cv.grad_v3(0, 0, w, h, "#6fa8c4", "#9cc9d4", "#dbe8e0")
        # 太阳
        cv.ellipse(w - 34, 10, 14, 14, "#ffd27a")
        cv.ellipse(w - 32, 12, 10, 10, "#ffe9b0")
        cv.ellipse(w - 30, 14, 6, 6, "#fff6d8")
        cv.oellipse(w - 43, 2, 30, 30, "#ffe9b0", 16)
        cv.oellipse(w - 40, 5, 24, 24, "#ffe9b0", 20)
        cv.oellipse(w - 37, 8, 18, 18, "#ffe9b0", 26)
        # 云
        for cx, cy, cw in ((8, 20, 34), (48, 30, 30), (86, 16, 26)):
            cv.ellipse(cx, cy, cw, 9, "#f4f1e8")
            cv.ellipse(cx + 6, cy - 4, cw - 12, 9, "#fbf8f0")
            cv.ohline(cx + 2, cy + 8, cw - 4, "#b9c9c9", 160)
        # 远山 / 中景山 / 树篱
        cv.poly([(0, 56), (26, 44), (52, 56), (74, 42), (98, 54), (w, 46), (w, h), (0, h)], "#5d8a6a")
        cv.hline(0, 56, w, "#6f9a68")
        cv.poly([(0, 66), (30, 58), (60, 70), (88, 60), (w, 68), (w, h), (0, h)], "#3f6b57")
        # 树
        for tx, ty, s in ((20, 60, 1.0), (86, 56, 0.9)):
            cv.rect(tx, ty, 2, 14, "#4a3122")
            cv.ellipse(tx - 5, ty - 8, 13, 12, "#3f6b45")
            cv.ellipse(tx - 3, ty - 10, 9, 8, "#517d52")
            cv.px(tx - 1, ty - 9, "#6f9a68")
        cv.poly([(0, 78), (18, 74), (40, 79), (62, 75), (84, 80), (w, 76), (w, h), (0, h)], "#2c4c3f")
        # 鸟
        for bx, by in ((30, 26), (40, 30), (58, 22)):
            cv.px(bx, by, "#2c4c3f")
            cv.px(bx + 1, by + 1, "#2c4c3f")
            cv.px(bx + 2, by, "#2c4c3f")

    elif mode == "dusk":
        cv.grad_v3(0, 0, w, h, "#3f3457", "#a95a5c", "#f2a866")
        # 落日（压在远山后）
        cv.oellipse(8, 36, 52, 52, "#f2836b", 18)
        cv.oellipse(12, 40, 46, 46, "#f2836b", 24)
        cv.oellipse(16, 44, 38, 38, "#f2836b", 30)
        cv.ellipse(20, 48, 22, 22, "#ffd08a")
        cv.ellipse(24, 52, 14, 14, "#ffe6a3")
        # 云带
        for cy, cw, cxx in ((16, 50, 6), (26, 62, 30), (36, 40, 68)):
            cv.ohline(cxx, cy, cw, "#7a4a5e", 200)
            cv.ohline(cxx + 4, cy + 1, cw - 8, "#c96a5a", 170)
            cv.ohline(cxx + 8, cy + 2, cw - 16, "#f0a878", 130)
        # 远山
        cv.poly([(0, 58), (24, 48), (48, 60), (72, 46), (96, 58), (w, 52), (w, h), (0, h)], "#4a3a44")
        cv.hline(0, 58, w, "#8a5a4a")
        cv.poly([(0, 68), (28, 60), (54, 72), (80, 62), (w, 70), (w, h), (0, h)], "#332b33")
        # 树剪影
        for tx, ty in ((18, 62), (90, 58)):
            cv.rect(tx, ty, 2, 12, "#251f2a")
            cv.ellipse(tx - 5, ty - 8, 12, 11, "#251f2a")
        cv.poly([(0, 80), (20, 76), (44, 81), (70, 77), (w, 82), (w, h), (0, h)], "#1e1a22")
        # 早星
        for sx, sy in ((14, 12), (30, 8), (52, 14), (76, 6)):
            cv.opx(sx, sy, "#f4f1e8", 150)

    elif mode == "night":
        cv.grad_v3(0, 0, w, h, "#0b1322", "#16233c", "#2b3f5c")
        # 月亮
        cv.oellipse(w - 46, 2, 40, 40, "#f4e7c0", 14)
        cv.oellipse(w - 43, 5, 34, 34, "#f4e7c0", 18)
        cv.oellipse(w - 40, 8, 28, 28, "#f4e7c0", 22)
        cv.ellipse(w - 38, 10, 24, 24, "#f4e7c0")
        cv.ellipse(w - 35, 13, 18, 18, "#fbf2d6")
        for cx, cy in ((w - 30, 18), (w - 24, 24), (w - 33, 26)):
            cv.ellipse(cx, cy, 3, 3, "#e0cda0")
        # 星
        stars = [
            (8, 8), (18, 16), (28, 6), (36, 22), (44, 12), (54, 20), (62, 8),
            (70, 26), (80, 16), (90, 10), (100, 22), (12, 30), (24, 36), (58, 32),
            (96, 34), (6, 42), (40, 40), (72, 40),
        ]
        for i, (sx, sy) in enumerate(stars):
            cv.px(sx, sy, "#f4f1e8" if i % 3 else "#cfe0ff")
            if i % 5 == 0:
                cv.px(sx - 1, sy, "#9fb4d8")
                cv.px(sx + 1, sy, "#9fb4d8")
                cv.px(sx, sy - 1, "#9fb4d8")
                cv.px(sx, sy + 1, "#9fb4d8")
        # 薄云
        cv.ohline(6, 30, 40, "#24344e", 120)
        cv.ohline(16, 31, 30, "#2b3f5c", 100)
        cv.ohline(64, 36, 36, "#24344e", 90)
        # 远山
        cv.poly([(0, 60), (24, 48), (50, 62), (76, 46), (98, 58), (w, 52), (w, h), (0, h)], "#101b2d")
        cv.hline(0, 60, w, "#22304a")
        cv.poly([(0, 70), (28, 62), (56, 74), (84, 64), (w, 72), (w, h), (0, h)], "#0a1220")
        # 树剪影
        for tx, ty in ((16, 64), (92, 60)):
            cv.rect(tx, ty, 2, 10, "#070d18")
            cv.ellipse(tx - 5, ty - 8, 12, 11, "#070d18")
        cv.poly([(0, 82), (20, 78), (44, 83), (70, 79), (w, 84), (w, h), (0, h)], "#050a12")

    else:  # rain
        cv.grad_v3(0, 0, w, h, "#4c5f70", "#71879a", "#a3b6ba")
        # 云层（三层）
        for cx, cy, cw, cc in (
            (2, 8, 60, "#3f4f5c"),
            (40, 4, 66, "#4e6270"),
            (8, 18, 50, "#5e7482"),
            (62, 16, 48, "#6a8190"),
        ):
            cv.rect(cx, cy, cw, 10, cc)
            cv.hline(cx, cy, cw, "#7f96a2")
            cv.hline(cx, cy + 9, cw, "#33424e")
        # 远山（雾中）
        cv.poly([(0, 56), (24, 44), (48, 58), (74, 42), (96, 54), (w, 48), (w, h), (0, h)], "#3f544c")
        cv.poly([(0, 66), (28, 58), (54, 70), (80, 60), (w, 68), (w, h), (0, h)], "#33453f")
        cv.oellipse(0, 46, w, 26, "#a3b6ba", 70)  # 雾带
        cv.poly([(0, 78), (20, 74), (44, 80), (70, 76), (w, 81), (w, h), (0, h)], "#2b3b36")
        # 树
        for tx, ty in ((22, 62), (86, 58)):
            cv.rect(tx, ty, 2, 10, "#2a3a35")
            cv.ellipse(tx - 5, ty - 8, 12, 11, "#33453f")
        # 雨幕
        for _ in range(70):
            rx = rnd.randrange(0, w)
            ry = rnd.randrange(0, h - 6)
            length = rnd.choice((3, 4, 4, 5))
            alpha = rnd.choice((70, 90, 110, 140))
            for k in range(length):
                cv.opx(rx + k // 3, ry + k, "#cfe0e6", alpha)
        # 水面反光
        for px_, py_ in ((12, 84), (34, 82), (58, 85), (80, 83), (98, 85), (24, 86)):
            cv.ohline(px_, py_, 5, "#cfe0e6", 80)
            cv.ohline(px_ + 1, py_ - 1, 3, "#dfeef2", 60)

    return cv.save(out_path(SCENE_DIR, f"sky-{mode}.png"))


def string_bulb_points() -> list[tuple[int, int]]:
    """串灯灯泡绝对坐标（PNG 与 layers.json 灯光数据共用）。"""
    count = 11
    x0, x1 = STRINGS["x"] + 4, STRINGS["x"] + STRINGS["w"] - 4
    y_base = STRINGS["y"] + 4
    sag = 11
    pts = []
    for i in range(count + 1):
        t = i / count
        x = round(x0 + (x1 - x0) * t)
        y = round(y_base + sag * math.sin(math.pi * t) + 3)
        pts.append((x, y))
    return pts


def build_string_lights() -> Image.Image:
    """300×36 串灯：从梁底垂下的细电线 + 乳白玻璃灯泡（点亮靠 layers.json 的加色光斑）。"""
    w, h = STRINGS["w"], STRINGS["h"]
    cv = Canvas(w, h)
    x0, x1 = 4, w - 4
    y_base, sag = 4, 11
    prev = None
    for i in range(121):
        t = i / 120
        x = x0 + (x1 - x0) * t
        y = y_base + sag * math.sin(math.pi * t)
        if prev is not None:
            cv.line([(round(prev[0]), round(prev[1])), (round(x), round(y))], "#2a211b")
        prev = (x, y)

    for idx, (bx, by) in enumerate(string_bulb_points()):
        lx, ly = bx - STRINGS["x"], by - STRINGS["y"]
        cv.vline(lx, ly - 3, 3, "#2a211b")  # 吊线
        cv.rect(lx - 1, ly, 3, 1, "#3a2a20")  # 灯座
        # 灯泡：3px 宽，底部收成 1px
        cv.rect(lx - 1, ly + 1, 3, 2, "#d8cfa8")
        cv.px(lx - 1, ly + 3, "#d8cfa8")
        cv.px(lx + 1, ly + 3, "#d8cfa8")
        cv.px(lx, ly + 4, "#b9ae98")
        cv.px(lx, ly + 2, "#f4ecd0")
        if idx % 4 == 2:
            cv.px(lx, ly + 3, "#8fd3c7")
        cv.rect(lx - 1, ly + 5, 3, 1, "#3a2a20")
    return cv.save(out_path(SCENE_DIR, "string-lights.png"))




SCENE_LAYERS_BUILT: dict[str, Image.Image] = {}


def build_scene_layers() -> dict[str, Image.Image]:
    """构建并缓存所有场景图层。"""
    if SCENE_LAYERS_BUILT:
        return SCENE_LAYERS_BUILT
    SCENE_LAYERS_BUILT.update(
        {
            "wall": build_wall(),
            "floor": build_floor(),
            "windowFrame": build_window_frame(),
            "curtains": build_curtains(),
            "beam": build_beam(),
            "door": build_door(),
            "foreground": build_foreground(),
            "strings": build_string_lights(),
            "sky-day": build_sky("day"),
            "sky-dusk": build_sky("dusk"),
            "sky-night": build_sky("night"),
            "sky-rain": build_sky("rain"),
        }
    )
    return SCENE_LAYERS_BUILT


# --------------------------------------------------------------------------- 重绘版种子家具
#
# 约定：8–32 px、palette[0] 透明、总体 palette ≤16 色、1px 深色外描边（ink），
# 木色 3 级 + 奶白 + 薄荷点缀 + 金色高光，与 A+C 场景同一色板。

CLAY = "#c97b5a"
CLAY_DARK = "#9a5540"
RUG_FIELD = "#8a5148"
RUG_LIGHT = "#a8614f"


def comp_bed() -> dict:
    """木床 32×32（侧视）：床头板靠左墙 + 奶白床垫 + 垂下的薄荷毯 + 床脚。

    侧视比俯视更好认：床头板 + 水平床垫 + 床脚是“床”的固定剪影，
    缩到 16px 甚至 8px 也不会读成柜子。
    """
    s = Sprite(32, 32)
    ink, wd, w, wl, ww = P["ink"], P["wood_dark"], P["wood"], P["wood_light"], P["wood_warm"]
    cream, cream_hi, cream_dim = P["cream"], P["cream_hi"], P["cream_dim"]
    mint, mint_mid, mint_deep = P["mint"], P["mint_mid"], P["mint_deep"]

    # 床头板（左侧：顶帽 + 立柱，靠墙一侧）
    s.rect(1, 2, 7, 3, wl)
    s.hline(1, 2, 7, P["wood_hi"])
    s.px(1, 2, 0)
    s.px(7, 2, 0)
    s.rect(1, 5, 6, 17, ww)
    s.vline(1, 5, 17, wl)
    s.vline(6, 5, 17, wd)
    s.rect(3, 7, 3, 13, w)
    s.hline(3, 7, 3, wl)
    s.hline(3, 12, 3, wd)
    s.hline(3, 17, 3, wd)

    # 床板 + 床脚
    s.rect(6, 20, 25, 3, w)
    s.hline(6, 20, 25, wl)
    s.hline(7, 22, 23, wd)
    for lx in (7, 27):
        s.rect(lx, 23, 3, 4, wd)
        s.vline(lx, 23, 4, w)
        s.hline(lx - 1, 26, 4, wd)

    # 床垫（侧视：横向奶白块 + 底部阴影）
    s.rect(7, 13, 24, 8, cream)
    s.hline(7, 13, 24, cream_hi)
    s.rect(7, 19, 24, 2, cream_dim)
    s.hline(7, 13, 24, "#ffffff")

    # 枕头（斜靠床头板，圆角 + 压痕）
    s.rect(7, 9, 8, 6, cream_hi)
    s.px(7, 9, 0)
    s.px(14, 9, 0)
    s.px(7, 14, 0)
    s.px(14, 14, 0)
    s.hline(8, 9, 6, "#ffffff")
    s.hline(8, 14, 6, cream_dim)
    s.vline(14, 10, 4, cream_dim)
    s.vline(10, 11, 2, cream_dim)
    s.px(12, 13, cream_dim)

    # 毯子：从床尾垂下来，盖住床垫右 2/3
    s.rect(14, 11, 16, 7, mint)
    s.hline(14, 11, 16, mint_mid)
    # 毯子垂边（波浪下摆）
    s.rect(15, 18, 15, 4, mint)
    for i, bx in enumerate(range(15, 30, 3)):
        s.rect(bx, 22, 2 + (i % 2), 2, mint_deep)
    # 翻边 + 折痕
    s.rect(14, 11, 3, 7, cream_dim)
    s.hline(14, 11, 3, "#ffffff")
    s.vline(14, 11, 7, cream_dim)
    for fx in (19, 23, 27):
        s.vline(fx, 12, 5, mint_mid)
        s.vline(fx + 1, 13, 4, mint_deep)
    s.px(17, 20, mint_mid)
    s.px(21, 21, mint_mid)
    s.px(25, 20, mint_deep)

    s.outline(ink)
    return {
        "key": "wood-bed",
        "name": "木床",
        "category": "FURNITURE",
        "layer": 3,
        "footprintW": 2,
        "footprintH": 2,
        "tags": ["官方", "家具", "卧室", "暖木", "种子"],
        "sprite": s,
        "note": "M1b 重绘：侧视床（床头板朝左墙），剪影最稳；毯子垂边压住床垫前沿",
    }


def comp_desk() -> dict:
    """木桌 32×24：桌面 + 两条桌腿 + 横撑，桌面留了本子/书/铅笔。"""
    s = Sprite(32, 24)
    ink, wd, w, wl, ww = P["ink"], P["wood_dark"], P["wood"], P["wood_light"], P["wood_warm"]
    cream, cream_dim = P["cream"], P["cream_dim"]
    mint, mint_deep = P["mint"], P["mint_deep"]
    gold = P["gold"]

    # 桌面（台面 / 前沿）
    s.rect(1, 7, 30, 6, w)
    s.rect(1, 7, 30, 3, wl)
    s.hline(1, 7, 30, P["wood_hi"])
    s.rect(1, 10, 30, 3, ww)
    s.hline(1, 12, 30, wd)

    # 桌腿
    for lx in (3, 26):
        s.rect(lx, 13, 4, 9, w)
        s.vline(lx, 13, 9, wl)
        s.vline(lx + 3, 13, 9, wd)
    # 横撑
    s.rect(6, 18, 21, 2, wd)
    s.hline(6, 18, 21, w)

    # 本子（左）
    s.rect(4, 4, 10, 3, cream)
    s.hline(4, 4, 10, "#ffffff")
    s.hline(4, 6, 10, cream_dim)
    s.vline(4, 4, 3, wd)
    s.px(12, 4, cream_dim)
    # 一摞书（右）
    s.rect(20, 5, 9, 2, mint)
    s.hline(20, 5, 9, mint_deep)
    s.rect(21, 3, 8, 2, P["coral"])
    s.px(28, 3, P["gold_hi"])
    # 铅笔
    s.hline(15, 5, 4, gold)
    s.px(19, 5, wl)
    s.px(14, 5, P["gold_hi"])

    s.outline(ink)
    return {
        "key": "wood-desk",
        "name": "木桌",
        "category": "FURNITURE",
        "layer": 3,
        "footprintW": 2,
        "footprintH": 1,
        "tags": ["官方", "家具", "书桌", "暖木", "种子"],
        "sprite": s,
        "note": "M1b 重绘：桌面道具可被水杯等小件叠放",
    }


def comp_chair() -> dict:
    """木椅 16×20：竖条靠背 + 薄荷坐垫 + 四条腿。"""
    s = Sprite(16, 20)
    ink, wd, w, wl, ww = P["ink"], P["wood_dark"], P["wood"], P["wood_light"], P["wood_warm"]
    mint, mint_mid, mint_deep = P["mint"], P["mint_mid"], P["mint_deep"]

    # 靠背：两侧立柱 + 两道横档（中间透空，椅背才立得住）
    s.rect(3, 1, 10, 2, ww)
    s.hline(3, 1, 10, wl)
    s.rect(3, 3, 2, 9, w)
    s.rect(11, 3, 2, 9, w)
    s.vline(3, 3, 9, wl)
    s.vline(11, 3, 9, wd)
    s.rect(5, 4, 6, 2, w)
    s.hline(5, 4, 6, wl)
    s.rect(5, 8, 6, 2, w)
    s.hline(5, 8, 6, wl)
    s.px(8, 10, wd)
    # 坐垫
    s.rect(2, 11, 12, 3, mint)
    s.hline(2, 11, 12, mint_mid)
    s.hline(2, 13, 12, mint_deep)
    s.px(4, 12, "#ffffff")
    # 座沿
    s.rect(2, 14, 12, 2, ww)
    s.hline(2, 14, 12, wl)
    # 腿
    for lx in (3, 11):
        s.rect(lx, 16, 2, 3, wd)
        s.vline(lx, 16, 3, w)
    # 横撑
    s.rect(5, 17, 6, 1, wd)
    s.outline(ink)
    return {
        "key": "wood-chair",
        "name": "木椅",
        "category": "FURNITURE",
        "layer": 3,
        "footprintW": 1,
        "footprintH": 1,
        "tags": ["官方", "家具", "椅子", "暖木", "种子"],
        "sprite": s,
        "note": "M1b 重绘：薄荷坐垫与场景点缀同色",
    }


def comp_shelf() -> dict:
    """书架 24×32：四层格 + 书脊/小物，背面留暗腔做纵深。"""
    s = Sprite(24, 32)
    ink, wd, w, wl, ww = P["ink"], P["wood_dark"], P["wood"], P["wood_light"], P["wood_warm"]
    cream, cream_dim = P["cream"], P["cream_dim"]
    mint, mint_deep = P["mint"], P["mint_deep"]
    gold, coral = P["gold"], P["coral"]

    # 外框 + 顶板
    s.rect(1, 1, 22, 29, w)
    s.rect(1, 1, 22, 3, wl)
    s.hline(1, 1, 22, P["wood_hi"])
    s.rect(1, 3, 22, 1, wd)
    s.vline(1, 4, 25, wd)
    s.vline(22, 4, 25, wd)
    s.rect(2, 4, 20, 25, "#3a2a20")  # 暗腔

    # 隔板
    for sy in (11, 18, 25):
        s.rect(2, sy, 20, 2, wl)
        s.hline(2, sy + 1, 20, wd)

    # 第一格：书
    for bx, bc, bh in ((3, mint, 6), (5, cream, 5), (7, gold, 6), (9, coral, 5), (11, mint_deep, 6)):
        s.rect(bx, 11 - bh, 2, bh, bc)
        s.px(bx, 11 - bh, "#ffffff")
    # 斜放的书
    for i in range(5):
        s.px(14 + i // 2, 10 - i, cream_dim)
    s.px(13, 10, ww)

    # 第二格：书 + 小罐
    for bx, bc, bh in ((3, cream, 5), (5, mint, 4), (7, ww, 5)):
        s.rect(bx, 18 - bh, 2, bh, bc)
    s.rect(11, 15, 4, 3, mint_deep)
    s.rect(12, 13, 2, 3, mint)
    s.hline(11, 15, 4, mint_deep)

    # 第三格：书 + 横放两本
    for bx, bc, bh in ((3, gold, 4), (5, cream_dim, 5), (7, coral, 4)):
        s.rect(bx, 25 - bh, 2, bh, bc)
    s.rect(12, 23, 7, 2, mint_deep)
    s.rect(13, 21, 6, 2, cream_dim)
    s.hline(12, 23, 7, "#ffffff")

    # 第四格：收纳篮 + 折毯
    s.rect(3, 27, 7, 4, wl)
    s.hline(3, 27, 7, P["wood_hi"])
    s.hline(4, 29, 5, wd)
    s.rect(12, 27, 8, 3, mint)
    s.hline(12, 27, 8, mint_deep)

    # 顶板小盆栽
    s.rect(17, 0, 3, 1, CLAY)
    s.px(18, 0, mint)
    s.outline(ink)
    return {
        "key": "wood-shelf",
        "name": "书架",
        "category": "FURNITURE",
        "layer": 3,
        "footprintW": 2,
        "footprintH": 2,
        "tags": ["官方", "家具", "收纳", "暖木", "种子"],
        "sprite": s,
        "note": "M1b 重绘：书脊用薄荷/奶白/金/珊瑚四色点缀",
    }


def comp_lamp() -> dict:
    """落地灯 16×32：黄铜灯杆 + 奶白灯罩 + 金色内衬（夜间由灯光数据点亮）。"""
    s = Sprite(16, 32)
    ink, gold, gold_deep = P["ink"], P["gold"], P["gold_deep"]
    cream, cream_dim, cream_shadow = P["cream"], P["cream_dim"], P["cream_shadow"]
    wd, w = P["wood_dark"], P["wood"]

    # 灯罩（梯形）
    s.poly([(5, 2), (11, 2), (14, 11), (2, 11)], cream)
    s.poly([(5, 2), (8, 2), (8, 11), (2, 11)], "#ffffff")
    s.poly([(11, 3), (13, 11), (10, 11), (10, 3)], cream_dim)
    s.hline(5, 2, 6, cream_shadow)
    s.hline(2, 11, 12, gold)
    s.hline(3, 10, 10, gold_deep)
    s.px(4, 4, cream_dim)
    # 灯杆
    s.rect(7, 12, 2, 15, gold_deep)
    s.vline(7, 12, 15, gold)
    s.px(7, 14, P["gold_hi"])
    # 拉绳
    s.vline(12, 12, 3, gold_deep)
    s.px(12, 15, gold)
    # 底座
    s.ellipse(2, 26, 12, 4, wd)
    s.ellipse(3, 26, 10, 2, w)
    s.hline(4, 27, 8, gold_deep)
    s.rect(4, 29, 8, 1, wd)
    s.outline(ink)
    return {
        "key": "floor-lamp",
        "name": "落地灯",
        "category": "FURNITURE",
        "layer": 3,
        "footprintW": 1,
        "footprintH": 1,
        "tags": ["官方", "家具", "灯光", "夜晚", "种子"],
        "sprite": s,
        "note": "灯罩中心是 layers.json 中 pointLight 的锚点",
    }


def comp_plant() -> dict:
    """绿植 16×24：陶盆 + 扇形叶 + 薄荷冷光叶尖。"""
    s = Sprite(16, 24)
    ink = P["ink"]
    leaf, leaf_light, leaf_deep, mint = P["leaf"], P["leaf_light"], P["leaf_deep"], P["mint"]

    # 盆
    s.rect(3, 16, 10, 7, CLAY)
    s.rect(3, 16, 10, 2, P["wood_light"])
    s.hline(3, 18, 10, CLAY_DARK)
    s.rect(4, 19, 8, 4, CLAY)
    s.rect(10, 19, 2, 4, CLAY_DARK)
    s.hline(4, 22, 8, CLAY_DARK)
    # 土
    s.rect(4, 18, 8, 1, "#3a2a20")

    # 茎
    s.vline(7, 8, 10, leaf_deep)
    s.px(8, 9, leaf_deep)
    s.polyline([(6, 16), (4, 11), (3, 8)], leaf_deep)
    s.polyline([(9, 16), (11, 12), (12, 9)], leaf_deep)

    # 叶
    for lx, ly, lw, lh, lc in (
        (1, 8, 6, 5, leaf),
        (9, 7, 6, 5, leaf_light),
        (3, 4, 7, 6, leaf_light),
        (7, 3, 7, 5, leaf),
        (5, 10, 6, 4, leaf_deep),
    ):
        s.ellipse(lx, ly, lw, lh, lc)
    s.px(3, 6, "#ffffff")
    s.px(10, 4, "#ffffff")
    s.px(8, 8, mint)
    s.px(2, 10, mint)
    s.px(12, 10, mint)
    s.px(11, 7, "#ffffff")
    s.outline(ink)
    return {
        "key": "green-plant",
        "name": "绿植",
        "category": "FURNITURE",
        "layer": 3,
        "footprintW": 1,
        "footprintH": 1,
        "tags": ["官方", "家具", "植物", "自然", "种子"],
        "sprite": s,
        "note": "叶片用 3 级绿 + 薄荷冷光，避免和暖木糊在一起",
    }


def comp_rug() -> dict:
    """圆地毯 32×20：卵石红环纹 + 奶白细环 + 薄荷中心徽章。"""
    s = Sprite(32, 20)
    mint, mint_mid = P["mint"], P["mint_mid"]
    gold, gold_deep = P["gold"], P["gold_deep"]

    # 同心环（由外向内）
    for ex, ey, ew, eh, c in (
        (0, 0, 32, 20, P["rose_dark"]),
        (1, 1, 30, 18, RUG_FIELD),
        (2, 2, 28, 16, RUG_LIGHT),
        (3, 3, 26, 14, RUG_FIELD),
        (5, 4, 22, 12, P["cream_dim"]),
        (6, 5, 20, 10, RUG_FIELD),
        (8, 6, 16, 8, mint_mid),
        (9, 6, 14, 8, mint),
    ):
        s.ellipse(ex, ey, ew, eh, c)

    # 环上的金色小点
    for dx, dy in ((6, 8), (10, 5), (16, 4), (22, 5), (26, 8), (16, 15), (9, 13), (23, 13)):
        s.px(dx, dy, gold)
    # 中心钻石
    s.poly([(16, 8), (19, 10), (16, 12), (13, 10)], RUG_FIELD)
    s.px(16, 10, gold_deep)
    # 边缘流苏
    for x in range(2, 31, 3):
        s.px(x, 19, P["rose_dark"])
        s.px(x + 1, 0, P["rose_dark"])
    s.outline(P["rose_dark"])
    return {
        "key": "round-rug",
        "name": "圆地毯",
        "category": "FLOOR",
        "layer": 1,
        "footprintW": 2,
        "footprintH": 1,
        "tags": ["官方", "地面", "软装", "种子"],
        "sprite": s,
        "note": "layer=1，先于墙饰与家具绘制",
    }


def comp_clock() -> dict:
    """挂钟 16×16：木框 + 奶白表盘 + 金色指针，10:10。"""
    s = Sprite(16, 16)
    ink, w, wl, wd = P["ink"], P["wood"], P["wood_light"], P["wood_dark"]
    cream, cream_dim = P["cream"], P["cream_dim"]
    gold_deep, gold = P["gold_deep"], P["gold"]

    s.ellipse(0, 0, 16, 16, wd)
    s.ellipse(1, 1, 14, 14, w)
    s.ellipse(2, 1, 12, 14, wl)
    s.ellipse(3, 3, 10, 10, cream)
    s.ellipse(4, 3, 8, 10, "#ffffff")
    # 刻度
    for tx, ty in ((7, 3), (12, 7), (7, 12), (3, 7)):
        s.px(tx, ty, ink)
    for tx, ty in ((5, 4), (10, 4), (5, 11), (10, 11)):
        s.px(tx, ty, cream_dim)
    # 指针
    s.vline(7, 4, 3, gold_deep)
    s.hline(8, 7, 3, gold_deep)
    s.px(7, 7, ink)
    s.px(6, 6, gold)
    # 挂钉 + 玻璃反光
    s.px(7, 0, P["gold_hi"])
    s.px(5, 5, "#ffffff")
    s.outline(ink)
    return {
        "key": "wall-clock",
        "name": "挂钟",
        "category": "WALL",
        "layer": 2,
        "footprintW": 1,
        "footprintH": 1,
        "tags": ["官方", "墙饰", "时间", "种子"],
        "sprite": s,
        "note": "WALL 类，layer=2，挂在墙上不占地面",
    }


def comp_photo_wall() -> dict:
    """照片墙 24×20：木框 / 夜蓝框 / 薄荷框三张，挂线可见。"""
    s = Sprite(24, 20)
    ink = P["ink"]
    w, wl = P["wood"], P["wood_light"]
    cream, cream_dim = P["cream"], P["cream_dim"]
    mint, mint_deep = P["mint"], P["mint_deep"]
    night, night_deep, night_light = P["night"], P["night_deep"], P["night_mid"]
    gold = P["gold"]

    # 挂线 + 钉子
    for fx in (5, 16, 19):
        s.px(fx, 0, P["gold_hi"])
        s.polyline([(fx, 1), (fx - 2, 3)], ink)
        s.polyline([(fx, 1), (fx + 2, 3)], ink)

    # 大木框 + 庭院小景
    s.rect(1, 3, 11, 10, w)
    s.hline(1, 3, 11, wl)
    s.rect(2, 4, 9, 8, cream)
    s.poly([(2, 12), (5, 8), (8, 12)], mint_deep)
    s.poly([(6, 12), (9, 9), (11, 12)], mint)
    s.px(9, 5, gold)
    s.px(3, 5, "#ffffff")
    s.hline(2, 11, 9, cream_dim)

    # 夜蓝框 + 月亮
    s.rect(13, 4, 9, 8, night)
    s.rect(14, 5, 7, 6, night_deep)
    s.rect(15, 6, 2, 2, gold)
    s.px(15, 6, "#ffffff")
    for sx, sy in ((18, 6), (19, 9), (16, 9), (20, 7)):
        s.px(sx, sy, night_light)

    # 薄荷框 + 叶子
    s.rect(14, 13, 9, 6, mint_deep)
    s.rect(15, 14, 7, 4, cream)
    s.ellipse(17, 14, 3, 3, mint)
    s.px(18, 15, mint_deep)
    s.hline(16, 16, 5, cream_dim)

    s.outline(ink)
    return {
        "key": "photo-wall",
        "name": "照片墙",
        "category": "WALL",
        "layer": 2,
        "footprintW": 2,
        "footprintH": 1,
        "tags": ["官方", "墙饰", "回忆", "种子"],
        "sprite": s,
        "note": "WALL 类，可挂床头上方；三框用木/夜蓝/薄荷呼应 A+C",
    }


def comp_cup() -> dict:
    """水杯 8×8：奶白杯身 + 薄荷水 + 小金勺。"""
    s = Sprite(8, 8)
    ink = P["ink"]
    cream, cream_hi, cream_dim, cream_shadow = (
        P["cream"],
        P["cream_hi"],
        P["cream_dim"],
        P["cream_shadow"],
    )
    mint, mint_deep = P["mint"], P["mint_deep"]
    gold, gold_hi = P["gold"], P["gold_hi"]

    s.rect(1, 2, 6, 4, cream)
    s.hline(1, 2, 6, cream_hi)
    s.rect(2, 3, 4, 3, mint)
    s.hline(2, 3, 4, mint_deep)
    s.px(2, 3, "#ffffff")
    s.rect(2, 6, 4, 1, cream_shadow)
    s.px(7, 3, cream_dim)
    s.px(7, 4, cream_dim)
    s.vline(5, 0, 2, gold)
    s.px(5, 2, gold_hi)
    s.px(1, 5, cream_dim)
    s.outline(ink)
    return {
        "key": "water-cup",
        "name": "水杯",
        "category": "FURNITURE",
        "layer": 3,
        "footprintW": 1,
        "footprintH": 1,
        "tags": ["官方", "小件", "桌面", "种子"],
        "sprite": s,
        "note": "8×8 小件，允许放在桌面上（与木桌同格叠放）",
    }


COMPONENT_BUILDERS = (
    comp_bed,
    comp_desk,
    comp_chair,
    comp_shelf,
    comp_lamp,
    comp_plant,
    comp_rug,
    comp_clock,
    comp_photo_wall,
    comp_cup,
)


def build_components() -> list[dict]:
    """生成 components.json 的数据（与 pixel_component 字段对齐）。"""
    out = []
    for builder in COMPONENT_BUILDERS:
        item = builder()
        sprite: Sprite = item.pop("sprite")
        item["width"] = sprite.w
        item["height"] = sprite.h
        item["anchorX"] = 0
        item["anchorY"] = 0
        item["palette"] = list(sprite.palette)
        item["data"] = list(sprite.data)
        out.append(item)
    return out


def sprite_image(item: dict) -> Image.Image:
    """components.json 数据 → RGBA 图（预览合成用，同时验证数据可渲染）。"""
    w, h = item["width"], item["height"]
    palette = item["palette"]
    data = item["data"]
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    pix = img.load()
    for i, v in enumerate(data):
        if v == 0:
            continue
        pix[i % w, i // w] = rgba(palette[v])
    return img



# --------------------------------------------------------------------------- 种子布局 / 图层契约


def build_layout() -> list[dict]:
    """参考构图（layers.json.seedLayout）：服务端 V18 种子可照此排，预览也用它。

    x / y 为逻辑格坐标（16 vpx/格）；z 只用于同层内的绘制先后（越小越后画）。
    """
    return [
        {"key": "photo-wall", "component": "photo-wall", "x": 2, "y": 2, "layer": 2, "z": 0},
        {"key": "wall-clock", "component": "wall-clock", "x": 17, "y": 3, "layer": 2, "z": 0},
        {"key": "bed", "component": "wood-bed", "x": 1, "y": 11, "layer": 3, "z": 0},
        {"key": "reading-lamp", "component": "floor-lamp", "x": 3, "y": 10, "layer": 3, "z": 0},
        {"key": "reading-chair", "component": "wood-chair", "x": 3, "y": 13, "layer": 3, "z": 0},
        {"key": "plant-corner", "component": "green-plant", "x": 2, "y": 14, "layer": 3, "z": 0},
        {"key": "plant-window", "component": "green-plant", "x": 13, "y": 10, "layer": 3, "z": 0},
        {"key": "plant-floor", "component": "green-plant", "x": 9, "y": 14, "layer": 3, "z": 0},
        {"key": "rug", "component": "round-rug", "x": 11, "y": 13, "layer": 1, "z": 0},
        {"key": "desk", "component": "wood-desk", "x": 14, "y": 12, "layer": 3, "z": 0},
        {"key": "cup", "component": "water-cup", "x": 15, "y": 12, "layer": 3, "z": 1},
        {"key": "desk-chair", "component": "wood-chair", "x": 15, "y": 13, "layer": 3, "z": 0},
        {"key": "desk-lamp", "component": "floor-lamp", "x": 16, "y": 12, "layer": 3, "z": 0},
        {"key": "shelf", "component": "wood-shelf", "x": 17, "y": 10, "layer": 3, "z": 0},
        {"key": "plant-door", "component": "green-plant", "x": 18, "y": 13, "layer": 3, "z": 0},
    ]


PHASES = ["DAWN", "DAY", "DUSK", "NIGHT"]
MODES = ["day", "dusk", "night", "rain"]

PHASE_BANDS = [
    {"phase": "DAWN", "fromHour": 5.0, "toHour": 7.0, "mode": "day"},
    {"phase": "DAY", "fromHour": 7.0, "toHour": 17.0, "mode": "day"},
    {"phase": "DUSK", "fromHour": 17.0, "toHour": 20.0, "mode": "dusk"},
    {"phase": "NIGHT", "fromHour": 20.0, "toHour": 5.0, "mode": "night"},
]

SKY_RULES = [
    {
        "id": "rain",
        "when": {"weather": ["RAIN", "SNOW"], "phases": PHASES},
        "asset": "sky-rain.png",
        "priority": 100,
        "note": "雨/雪共用同一张阴雨天空，雪粒走 M2 的粒子层叠加",
    },
    {
        "id": "night",
        "when": {"weather": ["CLEAR", "CLOUDY", "WIND", "FOG", "METEOR"], "phases": ["NIGHT"]},
        "asset": "sky-night.png",
        "priority": 50,
        "note": "METEOR 在星空图上叠流星粒子",
    },
    {
        "id": "dusk",
        "when": {"weather": ["CLEAR", "CLOUDY", "WIND", "FOG"], "phases": ["DUSK"]},
        "asset": "sky-dusk.png",
        "priority": 40,
        "note": "DAWN 复用 day 天空，由色板暖化（EnvironmentRuntime）",
    },
    {
        "id": "day",
        "when": {"weather": ["CLEAR", "CLOUDY", "WIND", "FOG"], "phases": ["DAWN", "DAY"]},
        "asset": "sky-day.png",
        "priority": 10,
        "note": "默认兜底",
    },
]

AMBIENT = {
    "day": {"color": "#ffe3b8", "alpha": 0.08, "note": "午后暖光，整体提亮偏黄"},
    "dusk": {"color": "#ff9a66", "alpha": 0.12, "note": "黄昏橙光，压低冷色"},
    "night": {"color": "#1a2440", "alpha": 0.46, "note": "夜蓝罩色，压暗但不死黑"},
    "rain": {"color": "#7d97ab", "alpha": 0.26, "note": "雨天冷灰，饱和度下降"},
}

VIGNETTE = {
    "day": {"color": "#2a211b", "alpha": 0.07},
    "dusk": {"color": "#2a1c26", "alpha": 0.14},
    "night": {"color": "#0b1220", "alpha": 0.28},
    "rain": {"color": "#1d2a33", "alpha": 0.20},
}


def build_lights() -> list[dict]:
    """夜间/黄昏灯光：位置、半径、颜色、强度、闪烁参数都在这里（写进 layers.json）。"""
    return [
        {
            "id": "window-spill",
            "kind": "AREA",
            "shape": "rect",
            "x": WINDOW["x"],
            "y": WINDOW["y"],
            "width": WINDOW["w"],
            "height": WINDOW["h"],
            "radius": 120,
            "color": {"day": "#ffe6b0", "dusk": "#ffb066", "night": "#9fb4d8", "rain": "#b8c9d4"},
            "intensity": {"day": 0.42, "dusk": 0.30, "night": 0.20, "rain": 0.18},
            "flicker": None,
            "note": "窗口溢光，只影响窗洞附近墙面/窗台",
        },
        {
            "id": "window-shaft",
            "kind": "SHAFT",
            "polygon": [[148, 160], [244, 160], [300, 256], [92, 256]],
            "radius": 0,
            "color": {"day": "#ffe6b0", "dusk": "#ffb066", "night": "#9fb4d8", "rain": "#b8c9d4"},
            "intensity": {"day": 0.46, "dusk": 0.34, "night": 0.12, "rain": 0.12},
            "shaftPattern": {
                "type": "window-cross",
                "mullionWidth": 3,
                "shadowRatio": 0.72,
                "horizontalBandAt": 0.42,
                "note": "光带里保留窗棂十字暗影，读起来才像“从这扇窗照进来”",
            },
            "flicker": None,
            "note": "从窗口落到地面的光带，按 y 线性衰减；随云影整体做 ±15% 慢抖动",
        },
        {
            "id": "floor-lamp-bedside",
            "kind": "POINT",
            "x": 56,
            "y": 170,
            "radius": 80,
            "color": {"day": "#f2c14e", "dusk": "#f2c14e", "night": "#f2c14e", "rain": "#f2c14e"},
            "intensity": {"day": 0.0, "dusk": 0.50, "night": 0.95, "rain": 0.78},
            "flicker": {"type": "breath", "periodMs": 3400, "amplitude": 0.06, "phase": 0.0},
            "note": "左床侧落地灯，17:00 后开灯，夜间最亮",
        },
        {
            "id": "floor-lamp-desk",
            "kind": "POINT",
            "x": 264,
            "y": 202,
            "radius": 80,
            "color": {"day": "#f2c14e", "dusk": "#f2c14e", "night": "#f2c14e", "rain": "#f2c14e"},
            "intensity": {"day": 0.0, "dusk": 0.55, "night": 1.00, "rain": 0.82},
            "flicker": {"type": "breath", "periodMs": 3100, "amplitude": 0.05, "phase": 0.35},
            "note": "书桌侧落地灯，与左侧灯错开相位避免同步呼吸",
        },
        {
            "id": "door-leak",
            "kind": "LEAK",
            "x": 312,
            "y": 154,
            "width": 56,
            "height": 5,
            "radius": 0,
            "color": {"day": "#f2c14e", "dusk": "#f2c14e", "night": "#ffd27a", "rain": "#ffd27a"},
            "intensity": {"day": 0.0, "dusk": 0.20, "night": 0.55, "rain": 0.40},
            "flicker": {"type": "flicker", "periodMs": 1900, "amplitude": 0.12, "phase": 0.5},
            "note": "门缝暖光，门口地面有一小片光，暗示门外还有人",
        },
        {
            "id": "rug-bounce",
            "kind": "POINT",
            "x": 192,
            "y": 220,
            "radius": 96,
            "color": {"day": "#ffcf8a", "dusk": "#ffcf8a", "night": "#ffcf8a", "rain": "#ffd8a0"},
            "intensity": {"day": 0.10, "dusk": 0.14, "night": 0.10, "rain": 0.08},
            "flicker": None,
            "note": "地毯区域的暖反弹光，避免夜间中央死黑",
        },
    ]


def build_manifest(components: list[dict]) -> dict:
    """layers.json：图层清单 / 坐标 / 窗洞 / 相机 / 天空映射 / 灯光 / 组件兼容策略。"""
    bulbs = string_bulb_points()
    bulb_lights = []
    for i, (bx, by) in enumerate(bulbs):
        mint_bulb = i % 4 == 2
        bulb_lights.append(
            {
                "index": i,
                "x": bx,
                "y": by + 2,
                "color": "#8fd3c7" if mint_bulb else "#ffe6a3",
                "radius": 22,
                "intensity": {"day": 0.0, "dusk": 0.45, "night": 0.85, "rain": 0.60},
                "flicker": {
                    "type": "twinkle",
                    "periodMs": 2400 + (i % 3) * 260,
                    "amplitude": 0.22,
                    "phase": round((i * 0.37) % 1.0, 3),
                },
            }
        )

    def layer(**kw):
        return kw

    return {
        "version": 1,
        "scene": "HOME",
        "style": "A+C",
        "styleName": "暖木花园窗 + 星夜灯光",
        "generatedBy": "frontend/scripts/assets/home_scene/generate.py",
        "unit": "vpx",
        "size": {"width": SCENE_W, "height": SCENE_H},
        "grid": {
            "cols": GRID_W,
            "rows": GRID_H,
            "cellVpx": CELL,
            "floorTopRow": FLOOR_TOP // CELL,
            "wallRows": [0, FLOOR_TOP // CELL - 1],
            "floorRows": [FLOOR_TOP // CELL, GRID_H - 1],
        },
        "logic": {
            "entry": {"x": 22, "y": 11},
            "portals": [{"scene": "GARDEN", "x": 23, "y": 11}],
            "note": "逻辑格由服务端权威；本文件只做视觉表现，入口/门户坐标与 HomeLayoutProvider 对齐",
        },
        "floorLine": {"y": FLOOR_TOP, "wallBottom": FLOOR_TOP, "note": "墙上沿 y=0，地板从 y=160 起"},
        "windowOpening": {
            "x": WINDOW["x"],
            "y": WINDOW["y"],
            "width": WINDOW["w"],
            "height": WINDOW["h"],
            "note": "窗洞内容区 = 天空图尺寸；墙层在此矩形内 alpha=0",
        },
        "camera": {
            "viewport": {"width": 320, "height": 224},
            "default": {"x": (SCENE_W - 320) // 2, "y": (SCENE_H - 224) // 2},
            "bounds": {"minX": 0, "minY": 0, "maxX": SCENE_W - 320, "maxY": SCENE_H - 224},
            "scales": [2, 3, 4],
            "defaultScale": 3,
            "snap": "integer",
            "note": "320×224 居中取景（左右各可平移 32，上下各 16）；只允许整数倍缩放",
        },
        "layerOrder": [
            {"name": "SKY", "z": 0},
            {"name": "PARALLAX", "z": 5, "note": "M2 远景视差预留，当前未使用"},
            {"name": "BACKDROP", "z": 10},
            {"name": "BACKDROP_DECOR", "z": 12},
            {"name": "FLOOR", "z": 20},
            {"name": "RUG", "z": 30, "note": "component.layer=1"},
            {"name": "WALL_DECOR", "z": 35, "note": "component.layer=2"},
            {"name": "WINDOW_DRESSING", "z": 45, "note": "窗帘：动态 SWAY，但固定在窗面平面，位于家具之后"},
            {"name": "STRING_LIGHTS", "z": 46},
            {"name": "STATIC_FURNITURE", "z": 50, "note": "component.layer=3；同层按 y 排序"},
            {"name": "DYNAMIC_FURNITURE", "z": 70, "note": "M3 可动部件（吊灯/抽屉等）"},
            {"name": "ACTOR", "z": 80},
            {"name": "EFFECTS", "z": 85, "note": "雨/雪/尘埃/萤火粒子"},
            {"name": "FOREGROUND", "z": 90, "note": "顶梁与前景遮挡"},
            {"name": "LIGHTING", "z": 100, "note": "非图片层：环境色 + 加色灯光，见 lighting"},
            {"name": "DOM_OVERLAY", "z": 110, "note": "Vue 覆盖层：HUD/抽屉/气泡"},
        ],
        "layers": [
            layer(
                id="sky",
                layer="SKY",
                z=0,
                src="sky-day.png",
                x=WINDOW["x"],
                y=WINDOW["y"],
                width=WINDOW["w"],
                height=WINDOW["h"],
                anchor="top-left",
                blend="normal",
                opacity=1.0,
                animation=None,
                description="窗外天空/天气/远景，尺寸=窗洞内容区；具体图由 sky.resolve 决定",
            ),
            layer(
                id="wall",
                layer="BACKDROP",
                z=10,
                src="wall.png",
                x=0,
                y=0,
                width=SCENE_W,
                height=WALL_H,
                anchor="top-left",
                blend="normal",
                opacity=1.0,
                animation=None,
                transparency={"windowOpening": True},
                description="暖棕灰泥墙 + 木质护墙板 + 踢脚线；窗洞处 alpha=0",
            ),
            layer(
                id="door",
                layer="BACKDROP_DECOR",
                z=12,
                src="door.png",
                x=DOOR["x"],
                y=DOOR["y"],
                width=DOOR["w"],
                height=DOOR["h"],
                anchor="top-left",
                blend="normal",
                opacity=1.0,
                animation=None,
                description="右侧入口木门；门缝暖光由 lighting.door-leak 叠加",
            ),
            layer(
                id="window-frame",
                layer="BACKDROP_DECOR",
                z=13,
                src="window-frame.png",
                x=FRAME["x"],
                y=FRAME["y"],
                width=FRAME["w"],
                height=FRAME["h"],
                anchor="top-left",
                blend="normal",
                opacity=1.0,
                animation=None,
                description="窗框 + 十字窗棂 + 窗台；玻璃区域透明，仅留窗棂与反光",
            ),
            layer(
                id="floor",
                layer="FLOOR",
                z=20,
                src="floor.png",
                x=0,
                y=FLOOR_TOP,
                width=SCENE_W,
                height=SCENE_H - FLOOR_TOP,
                anchor="top-left",
                blend="normal",
                opacity=1.0,
                animation=None,
                description="横向木地板，靠墙更亮；木节/错缝固定随机种子",
            ),
            layer(
                id="curtains",
                layer="WINDOW_DRESSING",
                z=45,
                src="curtains.png",
                x=CURTAINS["x"],
                y=CURTAINS["y"],
                width=CURTAINS["w"],
                height=CURTAINS["h"],
                anchor="top-center",
                blend="normal",
                opacity=1.0,
                animation={
                    "type": "SWAY",
                    "axis": "bottom",
                    "amplitudePx": 2,
                    "periodMs": 5200,
                    "phase": 0.0,
                    "regions": {
                        "left": {"x": 8, "y": 4, "width": 26, "height": 124},
                        "right": {"x": CURTAINS["w"] - 34, "y": 4, "width": 26, "height": 124},
                        "rod": {"x": 0, "y": 0, "width": CURTAINS["w"], "height": 12},
                    },
                    "note": "两片帘子独立摆动；rod 区域不动",
                },
                description="木杆 + 两片褶皱帘 + 薄荷束带；夜间被灯光染色",
            ),
            layer(
                id="string-lights",
                layer="STRING_LIGHTS",
                z=46,
                src="string-lights.png",
                x=STRINGS["x"],
                y=STRINGS["y"],
                width=STRINGS["w"],
                height=STRINGS["h"],
                anchor="top-left",
                blend="normal",
                opacityByMode={"day": 0.55, "dusk": 0.85, "night": 1.0, "rain": 1.0},
                animation={
                    "type": "TWINKLE",
                    "assetTimes": ["dusk", "night", "rain"],
                    "note": "灯泡本体是乳白玻璃，点亮靠 lighting.stringLights 的加色光斑",
                },
                description="梁下串灯（C 方向纳入 A 房），12 颗灯泡，含薄荷冷暖交替",
            ),
            layer(
                id="beam",
                layer="FOREGROUND",
                z=90,
                src="beam.png",
                x=BEAM["x"],
                y=BEAM["y"],
                width=BEAM["w"],
                height=BEAM["h"],
                anchor="top-left",
                blend="normal",
                opacity=1.0,
                animation=None,
                description="顶部横梁（前景结构），梁下带投影，压出纵深",
            ),
            layer(
                id="foreground",
                layer="FOREGROUND",
                z=95,
                src="foreground.png",
                x=0,
                y=0,
                width=SCENE_W,
                height=SCENE_H,
                anchor="top-left",
                blend="normal",
                opacity=1.0,
                animation=None,
                description="垂藤 + 左右下角剪影，只压边缘，中央保持通透",
            ),
        ],
        "sky": {
            "assetSize": {"width": WINDOW["w"], "height": WINDOW["h"]},
            "assets": {
                "day": {
                    "src": "sky-day.png",
                    "phase": ["DAWN", "DAY"],
                    "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                    "description": "晴日：太阳、云、绿丘、树、飞鸟",
                },
                "dusk": {
                    "src": "sky-dusk.png",
                    "phase": ["DUSK"],
                    "weather": ["CLEAR", "CLOUDY", "WIND", "FOG"],
                    "description": "黄昏：低日、橙云带、紫褐山脊、早星",
                },
                "night": {
                    "src": "sky-night.png",
                    "phase": ["NIGHT"],
                    "weather": ["CLEAR", "CLOUDY", "WIND", "FOG", "METEOR"],
                    "description": "星夜：月亮、星点、深蓝山脊、树影",
                },
                "rain": {
                    "src": "sky-rain.png",
                    "phase": PHASES,
                    "weather": ["RAIN", "SNOW"],
                    "description": "阴雨：三层雨云、雾带、斜雨幕、地面反光",
                },
            },
            "resolve": SKY_RULES,
            "resolveOrder": "priority 降序取第一个命中；全部不命中用 fallback",
            "fallback": "sky-night.png",
            "byMode": {
                "day": "sky-day.png",
                "dusk": "sky-dusk.png",
                "night": "sky-night.png",
                "rain": "sky-rain.png",
            },
            "note": "天气只负责选图；云量/雨量/流星等动态叠加放 EFFECTS 粒子层（M2）",
        },
        "phases": {
            "bands": PHASE_BANDS,
            "modes": MODES,
            "note": "连续插值由 EnvironmentRuntime 在相邻 band 之间做颜色插值；mode 是 4 个视觉基线档",
        },
        "lighting": {
            "model": "additive",
            "composite": "ambient 先做一次整体罩色(over)，灯光用加色(add)叠在 LIGHTING 层",
            "ambient": AMBIENT,
            "vignette": VIGNETTE,
            "lights": build_lights(),
            "stringLights": {
                "asset": "string-lights.png",
                "layer": "STRING_LIGHTS",
                "wireColor": "#2a211b",
                "curve": "sine",
                "bulbs": bulb_lights,
                "flickerCurve": "1 + amplitude * sin(2π * (t / periodMs + phase))",
                "note": "灯泡不单独出图：加色光斑 + PNG 里的乳白灯珠合成为“点亮”",
            },
            "contactShadow": {
                "color": "#1a120e",
                "alpha": 0.30,
                "heightRatio": 0.24,
                "widthScale": 1.05,
                "offsetY": -2,
                "note": "家具落地阴影，随 sprite 一起画，让每件家具“坐”在地板上",
            },
            "previewTimeMs": 900,
        },
        "componentCompat": {
            "userPaletteMode": "preserve",
            "outline": {
                "color": "#241a15",
                "mode": "none",
                "note": "用户组件不强制加描边；只在色板对比过低时提示",
            },
            "tintByMode": {
                "day": {"color": "#ffe3b8", "alpha": 0.06},
                "dusk": {"color": "#ff9a66", "alpha": 0.12},
                "night": {"color": "#2a3a56", "alpha": 0.30},
                "rain": {"color": "#7d97ab", "alpha": 0.18},
            },
            "maxPalette": 16,
            "minContrast": 0.10,
            "note": "用户自绘组件保持原始像素与色板，只叠加上面的模式色罩与灯光，不做重绘/换色",
        },
        "seedLayout": {
            "note": "参考构图，服务端 V18 种子可照此排；坐标是逻辑格（左上锚点）",
            "placements": build_layout(),
        },
        "components": {
            "src": "components.json",
            "count": len(components),
            "keys": [c["key"] for c in components],
            "note": "10 件重绘版种子家具；字段与 pixel_component 对齐",
        },
    }


# --------------------------------------------------------------------------- 合成与灯光（预览用，验证契约可渲染）


_LIGHT_CACHE: dict[tuple, Image.Image] = {}


def _radial_patch(radius: int, color: str, intensity: float, power: float = 1.8) -> Image.Image:
    """2r×2r 的加色光斑；逐 vpx 计算，无插值、无抗锯齿。"""
    key = (radius, color, round(intensity, 3), power)
    if key in _LIGHT_CACHE:
        return _LIGHT_CACHE[key]
    size = radius * 2
    patch = Image.new("RGB", (size, size), (0, 0, 0))
    px = patch.load()
    r, g, b = rgba(color)[:3]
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
    """把 patch 以加色方式贴到 img（自动裁剪越界部分）。"""
    pw, ph = patch.size
    left, top = max(0, x0), max(0, y0)
    right, bottom = min(img.width, x0 + pw), min(img.height, y0 + ph)
    if right <= left or bottom <= top:
        return img
    sub = patch.crop((left - x0, top - y0, right - x0, bottom - y0))
    region = img.crop((left, top, right, bottom))
    out = ImageChops.add(region, sub)
    img.paste(out, (left, top))
    return img


def add_light(
    img: Image.Image,
    cx: float,
    cy: float,
    radius: int,
    color: str,
    intensity: float,
    power: float = 1.8,
    mask: tuple[int, int, int, int] | None = None,
) -> Image.Image:
    """圆形加色光；mask 是 (x,y,w,h) 挖空区（例如窗洞，别把天空再照亮）。"""
    if intensity <= 0 or radius <= 0:
        return img
    patch = _radial_patch(radius, color, intensity, power)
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


def add_shaft(
    img: Image.Image,
    polygon: list[list[int]],
    color: str,
    intensity: float,
    feather: int = 16,
    pattern: dict | None = None,
) -> Image.Image:
    """梯形光斑：水平方向 16px 羽化 + 垂直方向线性衰减，避免“投影灯”硬边。"""
    if intensity <= 0:
        return img
    xs = [p[0] for p in polygon]
    ys = [p[1] for p in polygon]
    x0, y0, x1, y1 = min(xs), min(ys), max(xs), max(ys)
    patch = Image.new("RGB", (x1 - x0, y1 - y0), (0, 0, 0))
    px = patch.load()
    r, g, b = rgba(color)[:3]
    for y in range(y0, y1):
        yc = y + 0.5
        hits = []
        for i in range(len(polygon)):
            ax, ay = polygon[i]
            bx, by = polygon[(i + 1) % len(polygon)]
            if (ay <= yc < by) or (by <= yc < ay):
                hits.append(ax + (yc - ay) / (by - ay) * (bx - ax))
        hits.sort()
        if len(hits) < 2:
            continue
        t = (y - y0) / max(1, y1 - y0)
        vfade = (1.0 - t) ** 1.4 * intensity
        hband = -1
        if pattern:
            hband = int(y0 + (y1 - y0) * float(pattern.get("horizontalBandAt", 0.42)))
        for i in range(0, len(hits) - 1, 2):
            xa, xb = hits[i], hits[i + 1]
            mid = (xa + xb) / 2
            half_mull = (pattern or {}).get("mullionWidth", 3) / 2
            for x in range(int(math.ceil(xa - 0.5)), int(math.ceil(xb - 0.5))):
                edge = min(x + 0.5 - xa, xb - (x + 0.5))
                ef = min(1.0, max(0.0, edge / feather)) ** 0.7
                f = vfade * ef
                if pattern:
                    if abs(x + 0.5 - mid) <= half_mull:
                        f *= float(pattern.get("shadowRatio", 0.72))
                    if hband >= 0 and abs(y - hband) <= 1:
                        f *= 0.86
                if f <= 0:
                    continue
                px[x - x0, y - y0] = (int(r * f), int(g * f), int(b * f))
    return add_patch(img, patch, x0, y0)


def flicker_factor(flicker: dict | None, time_ms: float) -> float:
    """闪烁：1 + amplitude * sin(2π * (t/period + phase))。"""
    if not flicker:
        return 1.0
    period = max(1.0, float(flicker.get("periodMs", 3000)))
    phase = float(flicker.get("phase", 0.0))
    amp = float(flicker.get("amplitude", 0.0))
    return 1.0 + amp * math.sin(2 * math.pi * (time_ms / period + phase))


def apply_ambient(scene: Image.Image, mode: str, manifest: dict) -> Image.Image:
    amb = manifest["lighting"]["ambient"][mode]
    tint = Image.new("RGB", scene.size, rgba(amb["color"])[:3])
    return Image.blend(scene, tint, float(amb["alpha"]))


def apply_vignette(scene: Image.Image, mode: str, manifest: dict) -> Image.Image:
    v = manifest["lighting"]["vignette"][mode]
    if v["alpha"] <= 0:
        return scene
    ov = Image.new("RGBA", scene.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    steps = 30
    w, h = scene.size
    for i in range(steps):
        a = int(255 * float(v["alpha"]) * (1 - i / steps) ** 2.2)
        d.rectangle([i, i, w - 1 - i, h - 1 - i], outline=rgba(v["color"], a))
    return Image.alpha_composite(scene.convert("RGBA"), ov).convert("RGB")


def apply_lights(scene: Image.Image, mode: str, manifest: dict) -> Image.Image:
    t_ms = float(manifest["lighting"].get("previewTimeMs", 0))
    win_mask = (WINDOW["x"], WINDOW["y"], WINDOW["w"], WINDOW["h"])
    for light in manifest["lighting"]["lights"]:
        intensity = float(light["intensity"][mode]) * flicker_factor(light.get("flicker"), t_ms)
        color = light["color"][mode]
        kind = light["kind"]
        if kind == "POINT":
            scene = add_light(scene, light["x"], light["y"], light["radius"], color, intensity)
        elif kind == "AREA":
            cx = light["x"] + light["width"] / 2
            cy = light["y"] + light["height"] / 2
            scene = add_light(
                scene, cx, cy, light["radius"], color, intensity * 0.9, mask=win_mask
            )
            # 窗台下方的小范围柔光（别把整面下墙照亮）
            scene = add_light(
                scene,
                cx,
                light["y"] + light["height"] + 14,
                56,
                color,
                intensity * 0.34,
                mask=win_mask,
            )
        elif kind == "SHAFT":
            scene = add_shaft(
                scene, light["polygon"], color, intensity, pattern=light.get("shaftPattern")
            )
        elif kind == "LEAK":
            leak = Image.new("RGB", (light["width"], light["height"]), (0, 0, 0))
            r, g, b = rgba(color)[:3]
            px = leak.load()
            for y in range(light["height"]):
                f = intensity * (1 - y / max(1, light["height"]))
                for x in range(light["width"]):
                    px[x, y] = (int(r * f), int(g * f), int(b * f))
            scene = add_patch(scene, leak, light["x"], light["y"])
    # 串灯
    strings = manifest["lighting"]["stringLights"]
    for bulb in strings["bulbs"]:
        inten = float(bulb["intensity"][mode]) * flicker_factor(bulb["flicker"], t_ms + bulb["index"] * 37)
        scene = add_light(scene, bulb["x"], bulb["y"], bulb["radius"], bulb["color"], inten, power=2.0)
    return scene


def _with_opacity(img: Image.Image, opacity: float) -> Image.Image:
    if opacity >= 1.0:
        return img
    out = img.copy()
    out.putalpha(img.getchannel("A").point(lambda v: int(v * opacity)))
    return out


def paste_contact_shadow(
    canvas: Image.Image, sprite: Image.Image, x: int, y: int, manifest: dict, on_wall: bool = False
) -> None:
    sh = manifest["lighting"]["contactShadow"]
    w, h = sprite.size
    if on_wall:
        alpha = sprite.getchannel("A").point(lambda v: int(v * 0.45))
        shadow = Image.new("RGBA", sprite.size, rgba(sh["color"]))
        shadow.putalpha(alpha)
        canvas.alpha_composite(shadow, (x + 2, y + 2))
        return
    sw = max(8, int(w * float(sh["widthScale"])))
    shh = max(3, int(w * float(sh["heightRatio"])))
    patch = Image.new("RGBA", (sw + 6, shh + 6), (0, 0, 0, 0))
    d = ImageDraw.Draw(patch)
    base = float(sh["alpha"])
    d.ellipse([0, 0, sw + 5, shh + 5], fill=rgba(sh["color"], int(255 * base * 0.5)))
    d.ellipse([3, 2, sw + 2, shh + 3], fill=rgba(sh["color"], int(255 * base * 0.8)))
    canvas.alpha_composite(patch, (int(x + w / 2 - sw / 2 - 3), int(y + h - shh - 4)))


def compose_scene(
    mode: str, comps: dict[str, dict], layout: list[dict], manifest: dict
) -> Image.Image:
    """按 layers.json 的 z 序合成 384×256 场景，再叠环境色与灯光（输出 RGB，1 px = 1 vpx）。"""
    layers = build_scene_layers()
    canvas = Image.new("RGBA", (SCENE_W, SCENE_H), rgba("#06080c"))
    ops: list[tuple] = []

    def op(z, sub, img, x, y, kind="img", extra=None):
        ops.append((z, sub, kind, img, x, y, extra))

    sky_src = manifest["sky"]["byMode"][mode]
    op(0, 0, layers[sky_src.split(".")[0]], WINDOW["x"], WINDOW["y"])
    op(10, 0, layers["wall"], 0, 0)
    op(12, 0, layers["door"], DOOR["x"], DOOR["y"])
    op(13, 0, layers["windowFrame"], FRAME["x"], FRAME["y"])
    op(20, 0, layers["floor"], 0, FLOOR_TOP)
    for placement in layout:
        comp = comps[placement["component"]]
        z = {1: 30, 2: 35, 3: 50}[placement["layer"]]
        sub = placement["y"] * 10 + placement["z"]
        op(z, sub, sprite_image(comp), placement["x"] * CELL, placement["y"] * CELL, "sprite", comp)
    curtains = layers["curtains"]
    op(45, 0, curtains, CURTAINS["x"], CURTAINS["y"])
    strings_layer = next(l for l in manifest["layers"] if l["id"] == "string-lights")
    op(
        46,
        0,
        _with_opacity(layers["strings"], float(strings_layer["opacityByMode"][mode])),
        STRINGS["x"],
        STRINGS["y"],
    )
    op(90, 0, layers["beam"], 0, 0)
    op(95, 0, layers["foreground"], 0, 0)

    ops.sort(key=lambda o: (o[0], o[1]))
    for z, sub, kind, img, x, y, extra in ops:
        if kind == "sprite":
            paste_contact_shadow(canvas, img, x, y, manifest, on_wall=extra["category"] == "WALL")
        canvas.alpha_composite(img, (x, y))

    scene = apply_ambient(canvas.convert("RGB"), mode, manifest)
    scene = apply_lights(scene, mode, manifest)
    scene = apply_vignette(scene, mode, manifest)
    return scene


# --------------------------------------------------------------------------- 校验


def validate(components: list[dict], manifest: dict) -> list[str]:
    """硬校验数据契约；返回问题列表（空 = 通过）。"""
    problems: list[str] = []
    categories = {"FURNITURE", "WALL", "FLOOR", "TOY"}
    keys = set()
    for c in components:
        k = c["key"]
        w, h = c["width"], c["height"]
        if k in keys:
            problems.append(f"{k}: key 重复")
        keys.add(k)
        if not (8 <= w <= 32 and 8 <= h <= 32):
            problems.append(f"{k}: 尺寸 {w}x{h} 超出 8..32")
        if c["category"] not in categories:
            problems.append(f"{k}: category {c['category']} 非法")
        if not (0 <= c["layer"] <= 3):
            problems.append(f"{k}: layer {c['layer']} 超出 0..3")
        if not (1 <= c["footprintW"] <= 4 and 1 <= c["footprintH"] <= 4):
            problems.append(f"{k}: footprint 超出 1..4")
        if len(c["name"]) > 20:
            problems.append(f"{k}: name 超过 VARCHAR(20)")
        if not (2 <= len(c["palette"]) <= 16):
            problems.append(f"{k}: palette {len(c['palette'])} 色，要求 2..16")
        if c["palette"][0] != "#00000000":
            problems.append(f"{k}: palette[0] 必须是 #00000000")
        if len(c["data"]) != w * h:
            problems.append(f"{k}: data 长度 {len(c['data'])} != {w*h}")
        bad = [v for v in c["data"] if v < 0 or v >= len(c["palette"])]
        if bad:
            problems.append(f"{k}: data 含越界索引 {bad[:3]}")
        if 0 not in c["data"]:
            problems.append(f"{k}: data 没有透明像素（疑似画满整格）")
        if not isinstance(c["tags"], list) or not all(isinstance(t, str) for t in c["tags"]):
            problems.append(f"{k}: tags 必须是字符串数组")
        elif len(c["tags"]) > 5 or any(len(t) > 12 for t in c["tags"]):
            problems.append(f"{k}: tags 超过 5 个或单项超过 12 字（ComponentValidator 限制）")
        for color in c["palette"][1:]:
            if not (len(color) == 7 or len(color) == 9) or not color.startswith("#"):
                problems.append(f"{k}: 颜色格式不合法 {color}")

    # 图层尺寸与文件一致
    layers = build_scene_layers()
    by_src = {
        "wall.png": "wall",
        "floor.png": "floor",
        "window-frame.png": "windowFrame",
        "curtains.png": "curtains",
        "beam.png": "beam",
        "door.png": "door",
        "foreground.png": "foreground",
        "string-lights.png": "strings",
        "sky-day.png": "sky-day",
        "sky-dusk.png": "sky-dusk",
        "sky-night.png": "sky-night",
        "sky-rain.png": "sky-rain",
    }
    for layer in manifest["layers"]:
        src = layer["src"]
        if src not in by_src:
            if not src.startswith("sky-"):
                problems.append(f"layer {layer['id']}: 未知 src {src}")
            continue
        img = layers[by_src[src]]
        if (layer["width"], layer["height"]) != img.size:
            problems.append(
                f"layer {layer['id']}: manifest {layer['width']}x{layer['height']} != png {img.size}"
            )
    for mode in MODES:
        src = manifest["sky"]["byMode"][mode]
        if src not in by_src:
            problems.append(f"sky byMode[{mode}] = {src} 无对应图层")
        else:
            img = layers[by_src[src]]
            if img.size != (WINDOW["w"], WINDOW["h"]):
                problems.append(f"{src} 尺寸 {img.size} != 窗洞 ({WINDOW['w']}, {WINDOW['h']})")

    if manifest["windowOpening"]["x"] + WINDOW["w"] > SCENE_W:
        problems.append("窗洞超出场景宽度")
    cam = manifest["camera"]
    if cam["default"]["x"] + cam["viewport"]["width"] > SCENE_W:
        problems.append("相机默认取景超出场景")
    for light in manifest["lighting"]["lights"]:
        if "x" in light and not (-32 <= light["x"] <= SCENE_W + 32):
            problems.append(f"light {light['id']} x 越界")
    for mode in MODES:
        if mode not in manifest["lighting"]["ambient"]:
            problems.append(f"ambient 缺少 {mode}")
    for placement in manifest["seedLayout"]["placements"]:
        comp = next((c for c in components if c["key"] == placement["component"]), None)
        if comp is None:
            problems.append(f"seedLayout {placement['key']}: 未知 component")
            continue
        if comp["category"] == "WALL" and placement["y"] + comp["footprintH"] > FLOOR_TOP // CELL:
            problems.append(f"seedLayout {placement['key']}: 墙饰压到地板")
    return problems


# --------------------------------------------------------------------------- 输出


def reorder_component(c: dict) -> dict:
    order = [
        "key",
        "name",
        "category",
        "width",
        "height",
        "palette",
        "data",
        "anchorX",
        "anchorY",
        "footprintW",
        "footprintH",
        "layer",
        "tags",
        "note",
    ]
    return {k: c[k] for k in order if k in c}


def write_json(path: str, data) -> None:
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(data, fh, ensure_ascii=False, indent=2)
        fh.write("\n")


def main() -> None:
    print("== 生成场景图层 ==")
    layers = build_scene_layers()
    for name, img in layers.items():
        print(f"  {name:12s} {img.width:>3}x{img.height:<3}")

    print("== 生成组件 ==")
    components = build_components()
    manifest = build_manifest(components)

    comp_doc = {
        "version": 1,
        "scene": "HOME",
        "style": "A+C",
        "unit": "vpx",
        "schema": "pixel_component/v1",
        "note": "字段与 pixel_component 表对齐；note 为设计备注，入库时可忽略",
        "sharedPalette": P,
        "components": [reorder_component(c) for c in components],
    }
    write_json(out_path(SCENE_DIR, "layers.json"), manifest)
    write_json(out_path(SCENE_DIR, "components.json"), comp_doc)
    print(f"  components.json   {len(components)} 件")
    print(f"  layers.json       {len(manifest['layers'])} 个图片图层 / {len(manifest['lighting']['lights'])} 盏灯")

    problems = validate(components, manifest)
    if problems:
        print("== 校验失败 ==")
        for p in problems:
            print("  !", p)
        raise SystemExit(1)
    print("== 校验通过 ==")

    print("== 合成预览 ==")
    comps = {c["key"]: c for c in components}
    layout = manifest["seedLayout"]["placements"]
    os.makedirs(os.path.join(ROOT, PREVIEW_DIR), exist_ok=True)
    for mode in MODES:
        scene = compose_scene(mode, comps, layout, manifest)
        big = scene.resize((SCENE_W * 4, SCENE_H * 4), Image.NEAREST)
        path = out_path(PREVIEW_DIR, f"home-{mode}.png")
        big.save(path)
        print(f"  home-{mode}.png  {big.width}x{big.height}")

    print("完成：")
    print(f"  场景素材  {os.path.join(ROOT, SCENE_DIR)}")
    print(f"  预览图    {os.path.join(ROOT, PREVIEW_DIR)}")


if __name__ == "__main__":
    main()
