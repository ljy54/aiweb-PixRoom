"""方向 A 的时间/天气变化概念稿：清晨 / 晴日 / 黄昏 / 雨夜 四格。

复用 home_directions.py 的绘制函数，验证“同一房间 + 时间天气系统”的视觉跨度。
输出：docs/assets/2026-11-05-home-directions/home-direction-a-times.png
"""

from __future__ import annotations

import os

from PIL import Image, ImageDraw, ImageFont

import home_directions as hd
from home_directions import (
    W,
    H,
    S,
    Px,
    base_room,
    bed,
    books,
    chair,
    desk,
    garden_view,
    lamp,
    plant,
    rug,
    shelf,
    star_view,
    window,
)

OUT_DIR = os.path.join(
    "docs", "assets", "2026-11-05-home-directions"
)

# mode -> (wall, wall_line, floor, floor_line, floor_light, window view, 光照类型)
MODES = {
    "morning": ("#4a443f", "#332f2b", "#75543a", "#523a28", "#94704c", "dawn", "morning"),
    "day": ("#40342c", "#2c231d", "#6b4a30", "#4a3222", "#8a5f3e", "garden", "day"),
    "dusk": ("#4a342f", "#33241f", "#6b4630", "#4a3022", "#8a5638", "dusk", "dusk"),
    "rain-night": ("#222b3a", "#161c27", "#3f322a", "#2a211b", "#5c4636", "night", "rain"),
}


def dawn_view(p: Px, x, y, w, h):
    p.rect(x, y, w, h, "#c9b8c4")
    for i in range(h):
        t = i / max(1, h - 1)
        p.hline(x, y + i, w, (int(201 - 30 * t), int(184 - 40 * t), int(196 - 30 * t)))
    p.poly([(x, y + h * 0.55), (x + w * 0.35, y + h * 0.3), (x + w * 0.7, y + h * 0.6),
            (x + w, y + h * 0.42), (x + w, y + h), (x, y + h)], "#4a6a58")
    p.poly([(x, y + h * 0.72), (x + w * 0.3, y + h * 0.6), (x + w * 0.65, y + h * 0.78),
            (x + w, y + h * 0.66), (x + w, y + h), (x, y + h)], "#334d40")
    p.glow(x + 4, y + 40, w - 20, 22, "#f4d8c8", 60)


def dusk_view(p: Px, x, y, w, h):
    p.rect(x, y, w, h, "#7a4f4a")
    for i in range(h):
        t = i / max(1, h - 1)
        p.hline(x, y + i, w, (int(146 + 70 * (1 - t)), int(90 + 60 * (1 - t)), int(84 + 30 * (1 - t))))
    p.ellipse(x + w - 40, y + h - 40, 22, 22, "#f2c14e")
    p.poly([(x, y + h * 0.62), (x + w * 0.3, y + h * 0.45), (x + w * 0.6, y + h * 0.7),
            (x + w, y + h * 0.5), (x + w, y + h), (x, y + h)], "#4a3a34")
    p.poly([(x, y + h * 0.78), (x + w * 0.3, y + h * 0.68), (x + w * 0.65, y + h * 0.84),
            (x + w, y + h * 0.72), (x + w, y + h), (x, y + h)], "#332722")


def render(mode: str) -> Image.Image:
    wall, wall_line, floor, floor_line, floor_light, view, light = MODES[mode]
    img = Image.new("RGB", (W * S, H * S), "#1b1b20")
    p = Px(img)
    base_room(p, wall, wall_line, floor, floor_line, floor_light)
    views = {"dawn": dawn_view, "garden": garden_view, "dusk": dusk_view, "night": star_view}
    window(p, 150, 34, 108, 84, "#5c4636", "#8fd3c7", views[view])
    p.rect(146, 118, 116, 6, floor_light)
    p.rect(146, 118, 116, 2, "#b07a50")
    plant(p, 138, 104, 0.9)
    plant(p, 266, 104, 0.9)
    for yy in range(30, 122, 4):
        p.rect(132, yy, 10, 4, "#7d4a44")
        p.rect(268, yy, 10, 4, "#7d4a44")
    shelf(p, 22, 52, 44, 18)
    books(p, 24, 52, 40, ["#8fd3c7", "#f2c14e", "#e05a7a", "#7aa7ff"])
    p.rect(300, 46, 22, 16, "#5c3f2c")
    p.rect(303, 49, 16, 10, "#8fd3c7")
    rug(p, 120, 186, 150, 54, "#8a4f4a", "#5c3432", "#b07163")
    bed(p, 20, 160, 84, 44)
    desk(p, 262, 142, 76, 8)
    chair(p, 276, 166, 12, 14)
    shelf(p, 330, 96, 34, 42)
    books(p, 332, 108, 30, ["#e1b463", "#8fd3c7", "#7aa7ff", "#e05a7a"])
    plant(p, 336, 176, 1.0)
    lamp(p, 30, 110)
    p.rect(0, 0, W, 6, "#241d19")
    p.rect(0, 6, W, 2, "#33261f")

    if mode == "morning":
        p.glow(40, 0, 320, 190, "#bcd4e6", 42)
        p.glow(120, 60, 200, 120, "#f4d8c8", 26)
    if mode == "dusk":
        p.glow(60, 0, 300, 190, "#f2836b", 52)
        p.glow(140, 90, 160, 90, "#f2c14e", 34)
    if mode == "rain-night":
        p.glow(60, 0, 300, 190, "#2a3d5c", 70)
        p.glow(140, 84, 160, 80, "#f2c14e", 40)
        p.glow(20, 100, 70, 60, "#f2c14e", 55)
        for rx in range(8, W, 13):
            for ry in range(24, H, 47):
                p.glow_rect(rx + (ry % 7), ry, 1, 9, "#9fc6d6", 70)
        # 窗玻璃水痕
        for rx in range(154, 254, 9):
            p.glow_rect(rx, 38, 1, 70, "#dfeef2", 46)
    if mode == "morning":
        p.glow_rect(0, 0, W, H, "#dbe7f0", 10)
    return p.composite()


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    order = ["morning", "day", "dusk", "rain-night"]
    labels = {
        "morning": ("06:00", "清晨 · 薄雾"),
        "day": ("14:00", "晴日 · 暖光"),
        "dusk": ("19:30", "黄昏 · 落日"),
        "rain-night": ("22:00", "雨夜 · 暖灯"),
    }
    panel_w, panel_h, gap, header, footer = 768, 512, 20, 70, 54
    sheet = Image.new("RGB", (panel_w * 2 + gap * 3, header + (panel_h + footer) * 2 + gap), "#15191f")
    d = ImageDraw.Draw(sheet)
    font_title = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 32)
    font_label = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 22)
    d.text((gap, 14), "方向 A · 同一房间的时间与天气变化（概念稿）", fill="#f4f1e8", font=font_title)
    for i, mode in enumerate(order):
        col, row = i % 2, i // 2
        x = gap + col * (panel_w + gap)
        y = header + row * (panel_h + footer + gap)
        sheet.paste(render(mode).resize((panel_w, panel_h), Image.NEAREST), (x, y))
        d.rectangle([x, y, x + panel_w - 1, y + panel_h - 1], outline="#2c3542", width=3)
        clock, label = labels[mode]
        d.text((x + 6, y + panel_h + 10), clock, fill="#f2c14e", font=font_label)
        d.text((x + 92, y + panel_h + 10), label, fill="#cfd8e3", font=font_label)
    out = os.path.join(OUT_DIR, "home-direction-a-times.png")
    sheet.save(out)
    print("saved", out, sheet.size)


if __name__ == "__main__":
    main()
