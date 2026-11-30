"""M4 人形宠物的程序化像素 rig（方向稿 + 正式图集共用）。

- 像素图源：``humanoid_maps.py``（手绘 32×48 像素地图，三视图 + 方向覆盖层）；
- 本模块负责：调色板、字母→颜色映射、覆盖层合成、自动描边、立绘背景。

规格（见 docs/archive/scene-engine/2026-11-06-m4-humanoid-directions.md）：
- 场景 sprite：32×48 vpx 一帧，锚点底边中心（脚底 y=45，46-47 留描边边距）；
- 立绘：同图源以 2 倍像素密度重绘（64×96），再 nearest 放大为 256×384；
- 1px 自动外描边、整数倍 nearest 放大、无抗锯齿；A+C 同族冷蓝/白/薄荷配色。
"""

from __future__ import annotations

from PIL import Image, ImageChops, ImageDraw, ImageFilter

import humanoid_maps as maps
import humanoid_maps_back as maps_back
import humanoid_maps_side as maps_side

FRAME_W, FRAME_H = 32, 48

# --------------------------------------------------------------------------- 调色板

PALETTE_A = {
    "ink": "#242a3c",
    "skin": "#ffe6d6",
    "skin_sh": "#f0c2ad",
    "skin_d": "#dc9f8e",
    "blush": "#f5a3a3",
    "mouth": "#c06a72",
    # 蓝 → 浅蓝渐变
    "hair_d": "#3f5ea6",
    "hair_m": "#6689c8",
    "hair_l": "#a0c1e8",
    "hair_hi": "#d6e8fa",
    # 深蓝裙装
    "dress_d": "#232c54",
    "dress": "#31406f",
    "dress_l": "#4c5c97",
    "dress_hi": "#6677b2",
    # 白（围裙 / 蕾丝 / 袜）
    "white": "#f8f5ee",
    "white_sh": "#dddae6",
    "white_d": "#b9b7c9",
    # 金 / 蓝宝石
    "gold": "#d9b067",
    "gold_hi": "#f2d99e",
    "gem": "#2f6fc4",
    "gem_hi": "#a9d9ff",
    # 鞋袜
    "sock": "#f1eef2",
    "sock_sh": "#d6d3de",
    "shoe": "#332f3e",
    "shoe_hi": "#5a5468",
    # 鲸耳鳍 / 鲸尾（青蓝同族）
    "fin": "#8fc3e6",
    "fin_l": "#c9ebfa",
    "fin_d": "#5f93bd",
    "tail": "#7ab9dd",
    "tail_l": "#bee6f6",
    "tail_d": "#5489ac",
    "tail_belly": "#f0f9fd",
    # 眼睛
    "eye_out": "#1b2133",
    "eye_d": "#2b5ca8",
    "eye_m": "#4f8ad8",
    "eye_l": "#9ccbf2",
    "pupil": "#16254d",
    "spark": "#ffffff",
}

PALETTE_B = {
    "ink": "#28314b",
    "skin": "#ffe8d8",
    "skin_sh": "#f2c8b2",
    "skin_d": "#dda694",
    "blush": "#f8aab4",
    "mouth": "#c46e7e",
    "hair_d": "#4a6cb4",
    "hair_m": "#7fa5dd",
    "hair_l": "#b8d7f4",
    "hair_hi": "#dff0ff",
    "dress_d": "#2c4d76",
    "dress": "#3f6a96",
    "dress_l": "#5b8cb6",
    "dress_hi": "#7aa9cc",
    "white": "#f9f8f3",
    "white_sh": "#dce6ef",
    "white_d": "#b9c9d9",
    "gold": "#e2c07a",
    "gold_hi": "#f7e2ad",
    "gem": "#3a86d4",
    "gem_hi": "#b6e4ff",
    "sock": "#f4f4f6",
    "sock_sh": "#d8dbe4",
    "shoe": "#2e3350",
    "shoe_hi": "#555c7e",
    "fin": "#8fcbd8",
    "fin_l": "#c9ecf2",
    "fin_d": "#68a6b6",
    "tail": "#96cbe7",
    "tail_l": "#d0ecfb",
    "tail_d": "#6ea9ca",
    "tail_belly": "#f3fcff",
    "mint": "#a6e0cd",
    "mint_d": "#7ac5b1",
    "eye_out": "#1c2438",
    "eye_d": "#2c64a8",
    "eye_m": "#57a0d8",
    "eye_l": "#a9ddf2",
    "pupil": "#172a44",
    "spark": "#ffffff",
}

PALETTE_C = {
    "ink": "#1e2634",
    "skin": "#ffe5d4",
    "skin_sh": "#efc3ae",
    "skin_d": "#d69b88",
    "blush": "#f3a4a2",
    "mouth": "#b8636f",
    "hair_d": "#2b3f74",
    "hair_m": "#4d6ba6",
    "hair_l": "#8aacd4",
    "hair_hi": "#c4dcef",
    "dress_d": "#182636",
    "dress": "#243a50",
    "dress_l": "#3b5674",
    "dress_hi": "#557490",
    "white": "#f7f3ea",
    "white_sh": "#ded9cf",
    "white_d": "#bfb9ae",
    "gold": "#c9a45c",
    "gold_hi": "#ecd39a",
    "gem": "#2a63b4",
    "gem_hi": "#9fd0f8",
    "sock": "#efece4",
    "sock_sh": "#d3cfc6",
    "shoe": "#24222b",
    "shoe_hi": "#4a4450",
    "fin": "#6d9bc4",
    "fin_l": "#a9cce2",
    "fin_d": "#4f789e",
    "tail": "#6fa4cc",
    "tail_l": "#b4d6ea",
    "tail_d": "#4c7ca4",
    "tail_belly": "#eaf5f8",
    "pearl": "#f4eee2",
    "pearl_sh": "#d8cfbe",
    "eye_out": "#181f2b",
    "eye_d": "#2a5490",
    "eye_m": "#4c82b8",
    "eye_l": "#98bedb",
    "pupil": "#141f33",
    "spark": "#ffffff",
}

# --------------------------------------------------------------------------- 字母 → 调色板 key

CHAR_KEYS = {
    "H": "hair_d",
    "h": "hair_m",
    "l": "hair_l",
    "i": "hair_hi",
    "S": "skin",
    "s": "skin_sh",
    "d": "skin_d",
    "D": "dress_d",
    "m": "dress",
    "u": "dress_l",
    "v": "dress_hi",
    "W": "white",
    "w": "white_sh",
    "x": "white_d",
    "F": "fin",
    "f": "fin_l",
    "e": "fin_d",
    "T": "tail",
    "t": "tail_l",
    "r": "tail_d",
    "B": "tail_belly",
    "C": "sock",
    "c": "sock_sh",
    "K": "shoe",
    "k": "shoe_hi",
    "E": "eye_out",
    "I": "eye_d",
    "J": "eye_m",
    "L": "eye_l",
    "P": "pupil",
    "!": "spark",
    "R": "blush",
    "M": "mouth",
    "G": "gem",
    "g": "gem_hi",
    "Y": "gold",
    "y": "gold_hi",
    "O": "ink",
    "N": "pearl",
    "n": "pearl_sh",
    "Z": "mint",
    "z": "mint_d",
}

# --------------------------------------------------------------------------- 方向配置


class Look:
    def __init__(self, key, name, tagline, palette, views, facing_note=""):
        self.key = key
        self.name = name
        self.tagline = tagline
        self.palette = palette
        self.views = views  # {"front": (base, overlays), ...}
        self.facing_note = facing_note

    def p(self, key: str) -> str:
        return self.palette[key]


LOOKS = {
    "a": Look(
        "a",
        "经典女仆",
        "最贴参考图的一套：蓝发女仆 + 白围裙 + 鲸耳鳍鲸尾，Q 版约 3 头身",
        PALETTE_A,
        {
            "front": (maps.FRONT_A, [maps.FRONT_A_OVERLAY]),
            "back": (maps_back.BACK_A, [maps_back.BACK_A_OVERLAY]),
            "side": (maps_side.SIDE_A, [maps_side.SIDE_A_OVERLAY]),
        },
    ),
    "b": Look(
        "b",
        "海风双马尾",
        "冰蓝双马尾 + 水手领 + 薄荷点缀，比例更 Q、跑动更轻快",
        PALETTE_B,
        {
            "front": (maps.FRONT_A, [maps.FRONT_A_OVERLAY, maps.FRONT_B]),
            "back": (maps_back.BACK_A, [maps_back.BACK_A_OVERLAY, maps_back.BACK_B]),
            "side": (maps_side.SIDE_A, [maps_side.SIDE_A_OVERLAY, maps_side.SIDE_B]),
        },
    ),
    "c": Look(
        "c",
        "深海小礼服",
        "侧编发 + 珍珠发饰 + 深海长裙 + 金边，更优雅、略高挑",
        PALETTE_C,
        {
            "front": (maps.FRONT_A, [maps.FRONT_A_OVERLAY, maps.FRONT_C]),
            "back": (maps_back.BACK_A, [maps_back.BACK_A_OVERLAY, maps_back.BACK_C]),
            "side": (maps_side.SIDE_A, [maps_side.SIDE_A_OVERLAY, maps_side.SIDE_C]),
        },
    ),
}

# --------------------------------------------------------------------------- 像素合成


def _grid(rows) -> list[list[str]]:
    """[(x0,x1,ch)...] 行 → 32×48 的字符网格。"""
    out = [["." for _ in range(FRAME_W)] for _ in range(FRAME_H)]
    for y, runs in enumerate(rows):
        if y >= FRAME_H:
            break
        for x0, x1, ch in runs:
            for x in range(max(0, int(x0)), min(FRAME_W - 1, int(x1)) + 1):
                out[y][x] = ch
    return out


def _apply_overlay(grid: list[list[str]], rows) -> list[list[str]]:
    """覆盖层：'.' 保留底图，' ' 清空，其它字母覆盖。"""
    for y, runs in enumerate(rows):
        if y >= FRAME_H:
            break
        for x0, x1, ch in runs:
            for x in range(max(0, int(x0)), min(FRAME_W - 1, int(x1)) + 1):
                grid[y][x] = ch
    return grid


def compose(look: Look, view: str) -> list[list[str]]:
    base, overlays = look.views[view]
    grid = _grid(base)
    if overlays:
        if not isinstance(overlays, (list, tuple)):
            overlays = [overlays]
        for overlay in overlays:
            if overlay:
                grid = _apply_overlay(grid, overlay)
    return grid


def render_pixels(grid, palette: dict, s: int = 1, mirror: bool = False) -> Image.Image:
    img = Image.new("RGBA", (FRAME_W * s, FRAME_H * s), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    for y in range(FRAME_H):
        row = grid[y]
        for x in range(FRAME_W):
            ch = row[x]
            if ch in (".", " "):
                continue
            key = CHAR_KEYS.get(ch)
            if key is None or key not in palette:
                raise KeyError(f"未知像素字母 {ch!r}（{x},{y}）")
            color = palette[key]
            px = (FRAME_W - 1 - x) if mirror else x
            draw.rectangle(
                [px * s, y * s, px * s + s - 1, y * s + s - 1],
                fill=_rgba(color),
            )
    return img


def _rgb(color: str) -> tuple[int, int, int]:
    color = color.lstrip("#")
    return int(color[0:2], 16), int(color[2:4], 16), int(color[4:6], 16)


def _rgba(color: str, alpha: int = 255) -> tuple[int, int, int, int]:
    return _rgb(color) + (alpha,)


def add_outline(img: Image.Image, color: str, width: int = 1) -> Image.Image:
    alpha = img.getchannel("A")
    mask = alpha.point(lambda v: 255 if v > 8 else 0)
    grow = mask.filter(ImageFilter.MaxFilter(width * 2 + 1))
    ring = ImageChops.subtract(grow, mask)
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    layer.paste(Image.new("RGBA", img.size, _rgba(color)), (0, 0), ring)
    return Image.alpha_composite(layer, img)


# --------------------------------------------------------------------------- 对外接口


def render_view(look: Look, view: str, s: int = 1, mirror: bool = False) -> Image.Image:
    grid = compose(look, view)
    img = render_pixels(grid, look.palette, s=s, mirror=mirror)
    return add_outline(img, look.p("ink"), width=s)


def render_sprite(look: Look, view: str, mirror: bool = False) -> Image.Image:
    return render_view(look, view, s=1, mirror=mirror)


PORTRAIT_BG_STOPS = ["#eaf4fd", "#d3e8f8", "#b8d6f0", "#9fc0e2"]

PORTRAIT_BUBBLES = [
    (7, 30, 3),
    (52, 12, 2),
    (46, 26, 2),
    (12, 46, 2),
    (57, 54, 3),
    (6, 64, 2),
    (51, 70, 2),
    (28, 6, 2),
    (60, 38, 1),
    (22, 58, 3),
]


def _portrait_background(s: int) -> Image.Image:
    w, h = FRAME_W * s, FRAME_H * s
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    stops = PORTRAIT_BG_STOPS
    for y in range(h):
        t = y / (h - 1)
        idx = min(len(stops) - 2, int(t * (len(stops) - 1)))
        local = t * (len(stops) - 1) - idx
        c = _lerp(stops[idx], stops[idx + 1], local)
        draw.line([(0, y), (w, y)], fill=_rgba(c))
    draw.ellipse([-10 * s, -12 * s, 30 * s, 18 * s], fill=_rgba("#f6fbff"))
    draw.ellipse([34 * s, -16 * s, 62 * s, 16 * s], fill=_rgba("#eff9ff"))
    for bx, by, r in PORTRAIT_BUBBLES:
        x0, y0 = (bx - r) * s, (by - r) * s
        x1, y1 = (bx + r) * s, (by + r) * s
        draw.ellipse([x0, y0, x1, y1], fill=_rgba("#ddedfb"))
        draw.ellipse([x0 + s, y0 + s, x1 - s, y1 - s], fill=_rgba("#eaf5fe"))
    # 光柱
    draw.polygon([(8 * s, 0), (16 * s, 0), (27 * s, h), (17 * s, h)], fill=_rgba("#f2f9ff"))
    draw.polygon([(42 * s, 0), (48 * s, 0), (38 * s, h), (32 * s, h)], fill=_rgba("#edf6ff"))
    return img


def _lerp(a: str, b: str, t: float) -> str:
    ra, rb = _rgb(a), _rgb(b)
    return "#%02x%02x%02x" % tuple(round(ra[i] + (rb[i] - ra[i]) * t) for i in range(3))


def render_portrait(look: Look) -> Image.Image:
    """立绘：同图源 2 倍像素密度（64×96）+ 海洋感背景；调用方 nearest 放大。"""
    s = 2
    bg = _portrait_background(s)
    char = render_view(look, "front", s=s)
    img = Image.alpha_composite(bg, char)
    return img
