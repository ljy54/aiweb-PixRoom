"""M1 小屋视觉方向概念稿：用程序化像素画生成 3 个全景方向（384×256 vpx，4x 放大）。

仅用于方向评审，不是最终素材。运行：
  python frontend/scripts/assets/mockups/home_directions.py
输出：docs/assets/2026-11-05-home-directions/{a,b,c}.png
"""

from __future__ import annotations

import os
from PIL import Image, ImageDraw, ImageFont

S = 4  # 放大倍数；1 vpx -> 4 px
W, H = 384, 256  # 24x16 格 x 16 vpx
GRID = 16

OUT_DIR = os.path.join(
    "docs", "assets", "2026-11-05-home-directions"
)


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
        """半透明光晕：画在独立 RGBA 层，最后与底图合成。"""
        self.od.ellipse(self._box(x, y, w, h), fill=(*hex_rgb(color), alpha))

    def glow_rect(self, x, y, w, h, color, alpha):
        self.od.rectangle(self._box(x, y, w, h), fill=(*hex_rgb(color), alpha))

    def glow_poly(self, points, color, alpha):
        self.od.polygon([(x * S, y * S) for x, y in points], fill=(*hex_rgb(color), alpha))

    def composite(self) -> Image.Image:
        return Image.alpha_composite(self.img.convert("RGBA"), self.overlay).convert("RGB")

    def text(self, x, y, text, color, size=8, font_path="C:/Windows/Fonts/msyh.ttc"):
        try:
            font = ImageFont.truetype(font_path, size * S)
        except OSError:
            font = ImageFont.load_default()
        self.d.text((x * S, y * S), text, fill=color, font=font)


def hex_rgb(color: str) -> tuple[int, int, int]:
    color = color.lstrip("#")
    return int(color[0:2], 16), int(color[2:4], 16), int(color[4:6], 16)


def wall_planks(p: Px, x, y, w, h, base, line, step=12):
    p.rect(x, y, w, h, base)
    for yy in range(y + step, y + h, step):
        p.hline(x, yy, w, line)
    for xx in range(x + step, x + w, step * 2):
        p.vline(xx, y, h, line)


def floor_planks(p: Px, x, y, w, h, base, line, light, step=10):
    p.rect(x, y, w, h, base)
    for yy in range(y + step, y + h, step):
        p.hline(x, yy, w, line)
    for i, yy in enumerate(range(y, y + h, step)):
        offset = 0 if i % 2 == 0 else 22
        for xx in range(x + offset, x + w, 44):
            p.vline(xx, yy, min(step, y + h - yy), line)
            p.hline(xx + 2, yy + 2, 18, light, 1)


def base_room(p: Px, wall, wall_line, floor, floor_line, floor_light, wall_ratio=0.62):
    wall_h = int(H * wall_ratio)
    wall_planks(p, 0, 0, W, wall_h, wall, wall_line)
    p.rect(0, wall_h - 4, W, 4, wall_line)
    p.hline(0, wall_h - 4, W, "#0f1218")
    floor_planks(p, 0, wall_h, W, H - wall_h, floor, floor_line, floor_light)
    return wall_h


def window(p: Px, x, y, w, h, frame, inner, view):
    p.rect(x - 4, y - 4, w + 8, h + 8, frame)
    p.rect(x - 2, y - 2, w + 4, h + 4, "#0d1016")
    p.rect(x, y, w, h, inner)
    view(p, x, y, w, h)
    # 窗框十字
    p.vline(x + w // 2, y, h, frame, 3)
    p.hline(x, y + h // 2, w, frame, 3)
    # 玻璃反光
    p.glow_rect(x + 3, y + 3, w // 3, 2, "#ffffff", 70)


def garden_view(p, x, y, w, h):
    p.rect(x, y, w, h, "#7fb7c9")
    for i in range(h):
        t = i / max(1, h - 1)
        color = (int(127 + 30 * (1 - t)), int(183 - 20 * t), int(201 - 10 * t))
        p.hline(x, y + i, w, color)
    # 远山
    p.poly([(x, y + h * 0.55), (x + w * 0.3, y + h * 0.3), (x + w * 0.62, y + h * 0.6),
            (x + w * 0.82, y + h * 0.4), (x + w, y + h * 0.62), (x + w, y + h), (x, y + h)], "#3f6b57")
    p.poly([(x, y + h * 0.72), (x + w * 0.25, y + h * 0.6), (x + w * 0.55, y + h * 0.78),
            (x + w, y + h * 0.66), (x + w, y + h), (x, y + h)], "#2c4c3f")
    # 树
    for tx, ty, scale in ((x + 18, y + h * 0.55, 1.0), (x + w - 26, y + h * 0.52, 1.15)):
        tw = int(10 * scale)
        th = int(14 * scale)
        p.rect(int(tx), int(ty), 3, th, "#5d4330")
        p.rect(int(tx - tw // 2), int(ty - th // 3), tw, th // 2, "#4d7a57")
        p.rect(int(tx - tw // 2 + 2), int(ty - th // 2), tw - 4, th // 3, "#6f9a68")
    # 阳光
    p.glow_rect(x + 4, y + 6, w // 4, 2, "#ffe9b0", 80)
    p.glow_rect(x + 10, y + 18, w // 5, 2, "#ffe9b0", 60)


def beach_view(p, x, y, w, h):
    p.rect(x, y, w, h, "#8fc6d6")
    for i in range(h):
        t = i / max(1, h - 1)
        color = (int(143 + 30 * (1 - t)), int(198 - 10 * t), int(214 - 20 * t))
        p.hline(x, y + i, w, color)
    # 海
    sea_y = y + int(h * 0.52)
    p.rect(x, sea_y, w, h - int(h * 0.52), "#396f7d")
    for i in range(sea_y, y + h, 6):
        p.hline(x, i, w, "#5e949a", 1)
        p.hline(x + 6, i + 2, max(4, w // 3), "#77aaa4", 1)
    # 浪花
    p.poly([(x, y + h - 10), (x + w * 0.25, y + h - 16), (x + w * 0.6, y + h - 8),
            (x + w, y + h - 14), (x + w, y + h), (x, y + h)], "#c7d9c8")
    # 太阳/月亮
    p.ellipse(x + w - 26, y + 8, 14, 14, "#ffe1a0")
    p.hline(x + 2, y + h - 2, w, "#a8bd9a", 2)


def star_view(p, x, y, w, h):
    p.rect(x, y, w, h, "#0b1122")
    stars = [(x + 7, y + 8), (x + 19, y + 5), (x + 32, y + 14), (x + 45, y + 6),
             (x + 58, y + 18), (x + 70, y + 9), (x + 83, y + 22), (x + 96, y + 12),
             (x + 108, y + 6), (x + 118, y + 20), (x + 26, y + 28), (x + 62, y + 32),
             (x + 92, y + 34), (x + 112, y + 30), (x + 16, y + 38), (x + 48, y + 42)]
    for i, (sx, sy) in enumerate(stars):
        p.px(sx, sy, "#f4f1e8")
        if i % 3 == 0:
            p.hline(sx - 1, sy, 3, "#9fb4d8", 1)
            p.vline(sx, sy - 1, 3, "#9fb4d8", 1)
    # 月亮
    p.ellipse(x + w - 36, y + 10, 18, 18, "#f2d98a")
    p.ellipse(x + w - 31, y + 8, 14, 14, "#0b1122")
    # 远山剪影
    p.poly([(x, y + h * 0.7), (x + w * 0.3, y + h * 0.45), (x + w * 0.55, y + h * 0.72),
            (x + w * 0.8, y + h * 0.5), (x + w, y + h * 0.7), (x + w, y + h), (x, y + h)], "#111a2c")


def plant(p: Px, x, y, scale=1.0, pot="#b06a4e", leaf="#5f8f5a", leaf2="#7fae6f"):
    pw = int(10 * scale)
    ph = int(8 * scale)
    p.rect(x, y + 6, pw, ph, pot)
    p.rect(x + 2, y + 6, pw - 4, 2, "#d08a63")
    p.rect(x + 3, y, 3, 7, "#3f6b45")
    p.rect(x, y - 3, 5, 5, leaf2)
    p.rect(x + 5, y - 5, 5, 6, leaf)
    p.rect(x + 2, y - 1, 4, 4, leaf)


def rug(p: Px, x, y, w, h, base, line, accent):
    p.ellipse(x, y, w, h, line)
    p.ellipse(x + 2, y + 2, w - 4, h - 4, base)
    p.ellipse(x + 6, y + 5, w - 12, h - 10, accent)
    p.hline(x + w // 3, y + h // 2, w // 3, line)


def bed(p: Px, x, y, w, h, frame="#8a5a3c", frame_light="#b07a50", sheet="#e8e0d0", pillow="#f4f1e8", blanket="#8fb5b0"):
    p.rect(x, y, w, h, frame)
    p.hline(x, y, w, frame_light, 2)
    p.rect(x + 2, y + 3, w - 4, h - 4, sheet)
    p.rect(x + 2, y + h - h // 3, w - 4, h // 3 - 2, blanket)
    p.rect(x + 4, y + 5, w // 3, max(3, h // 5), pillow)
    p.vline(x, y + h, 3, "#3a2a20")
    p.vline(x + w - 3, y + h, 3, "#3a2a20")


def desk(p: Px, x, y, w, h, top="#8a5a3c", top_light="#c08a5c", leg="#5c3f2c"):
    p.rect(x, y, w, 3, top_light)
    p.rect(x, y + 3, w, h - 3, top)
    p.rect(x + 2, y + h, 3, 10, leg)
    p.rect(x + w - 5, y + h, 3, 10, leg)


def shelf(p: Px, x, y, w, h, wood="#7a5338", wood_light="#a87a52"):
    p.rect(x, y, w, h, wood)
    for yy in range(y + 6, y + h, 10):
        p.hline(x + 1, yy, w - 2, "#3d2b20", 2)
        p.hline(x + 1, yy + 2, w - 2, wood_light, 1)


def books(p: Px, x, y, w, colors):
    xx = x
    for i, c in enumerate(colors):
        bw = 3 + (i % 2)
        p.rect(xx, y - 6, bw, 6, c)
        xx += bw + 1
        if xx > x + w - 3:
            break


def lamp(p: Px, x, y, glow="#f2c14e", shade="#e0a83c", pole="#6b5136"):
    p.rect(x + 6, y + 8, 2, 10, pole)
    p.rect(x + 2, y + 5, 10, 4, shade)
    p.rect(x + 1, y + 3, 12, 3, "#f6d98a")
    p.glow(x - 4, y - 8, 26, 24, "#f2c14e", 70)


def chair(p: Px, x, y, w=10, h=12, wood="#7a5338", wood_light="#a87a52", pad="#89a9a0"):
    p.rect(x, y, w, h, wood)
    p.rect(x + 2, y + 2, w - 4, h - 6, pad)
    p.rect(x, y + h, 2, 6, "#4a3426")
    p.rect(x + w - 2, y + h, 2, 6, "#4a3426")
    p.hline(x, y, w, wood_light, 2)


def string_lights(p: Px, x0, y0, x1, y1, count=10):
    for i in range(count + 1):
        t = i / count
        x = int(x0 + (x1 - x0) * t)
        y = int(y0 + (y1 - y0) * t + 8 * ((t * 3) % 1))
        p.px(x, y, "#3a2a20")
        if i % 2 == 0:
            p.rect(x - 1, y + 1, 3, 3, "#f2c14e")
            p.px(x, y + 2, "#fff3c4")


# ---------------------------------------------------------------- A 暖木小屋
def direction_a() -> Image.Image:
    img = Image.new("RGB", (W * S, H * S), "#221c1a")
    p = Px(img)
    wall_h = base_room(p, "#40342c", "#2c231d", "#6b4a30", "#4a3222", "#8a5f3e")
    # 大窗（花园）
    window(p, 150, 34, 108, 84, "#6b5136", "#8fd3c7", garden_view)
    # 窗台
    p.rect(146, 118, 116, 6, "#8a5f3e")
    p.rect(146, 118, 116, 2, "#b07a50")
    plant(p, 138, 104, 0.9)
    plant(p, 266, 104, 0.9)
    # 窗帘
    for yy in range(30, 122, 4):
        p.rect(132, yy, 10, 4, "#7d4a44")
        p.rect(268, yy, 10, 4, "#7d4a44")
    # 墙饰
    shelf(p, 22, 52, 44, 18)
    books(p, 24, 52, 40, ["#8fd3c7", "#f2c14e", "#e05a7a", "#7aa7ff"])
    p.rect(300, 46, 22, 16, "#5c3f2c")
    p.rect(303, 49, 16, 10, "#8fd3c7")
    # 地板
    rug(p, 120, 186, 150, 54, "#8a4f4a", "#5c3432", "#b07163")
    # 床
    bed(p, 20, 160, 84, 44)
    # 书桌 + 灯 + 椅子
    desk(p, 262, 142, 76, 8)
    lamp(p, 306, 120)
    chair(p, 276, 166, 12, 14)
    # 落地灯 + 植物 + 小书架
    lamp(p, 30, 110)
    shelf(p, 330, 96, 34, 42)
    books(p, 332, 108, 30, ["#e1b463", "#8fd3c7", "#7aa7ff", "#e05a7a"])
    plant(p, 336, 176, 1.0)
    # 前景横梁
    p.rect(0, 0, W, 6, "#2a211c")
    p.rect(0, 6, W, 2, "#3b2d25")
    # 暖光
    p.glow(60, 0, 280, 170, "#f2c14e", 26)
    return p.composite()


# ---------------------------------------------------------------- B 海风阁楼
def direction_b() -> Image.Image:
    img = Image.new("RGB", (W * S, H * S), "#1e2a33")
    p = Px(img)
    wall_h = base_room(p, "#3c4c52", "#2a373c", "#7a6450", "#564634", "#9a7c5e")
    # 整面海景落地窗
    window(p, 40, 22, 200, 128, "#d8d2c0", "#8fc6d6", beach_view)
    # 推拉玻璃门
    window(p, 268, 46, 78, 118, "#c8c2b0", "#8fc6d6", beach_view)
    p.vline(306, 46, 118, "#c8c2b0", 3)
    # 窗台植物/贝壳
    p.rect(38, 150, 204, 5, "#b8b09c")
    for sx, sy in ((60, 140), (84, 142), (150, 139), (186, 141), (214, 143)):
        p.rect(sx, sy, 5, 5, "#e7c5ad")
        p.rect(sx + 1, sy + 1, 3, 3, "#d98773")
    plant(p, 248, 142, 1.0)
    # 吊床/矮床
    bed(p, 26, 168, 96, 40, "#6b5136", "#8a6a4a", "#efe8da", "#f4f1e8", "#8fb5b0")
    # 漂木桌 + 椅子
    desk(p, 150, 158, 92, 8, "#7a6a58", "#a89578", "#5a4a3c")
    chair(p, 176, 182, 12, 12, "#7a6a58", "#a89578", "#8aa9a0")
    # 矮柜 + 照片
    p.rect(290, 168, 70, 34, "#6b5a48")
    p.rect(292, 170, 66, 2, "#9a8060")
    p.rect(296, 178, 20, 14, "#b88b59")
    p.rect(299, 181, 14, 8, "#dfba77")
    p.rect(322, 176, 24, 18, "#5c6f7a")
    p.rect(325, 179, 18, 10, "#9fc6cf")
    # 串灯与海风窗帘
    string_lights(p, 20, 16, 360, 10, 16)
    for i, xx in enumerate((16, 24, 32)):
        for yy in range(20, 90, 4):
            p.rect(xx + i, yy, 5, 4, "#c8d8d0")
    # 地毯
    rug(p, 150, 200, 130, 44, "#5f8f8a", "#3f6b68", "#8fb5b0")
    # 冷色海光
    p.glow(30, 0, 300, 170, "#8fc6d6", 30)
    p.rect(0, 0, W, 5, "#26333a")
    return p.composite()


# ---------------------------------------------------------------- C 星夜阁楼
def direction_c() -> Image.Image:
    img = Image.new("RGB", (W * S, H * S), "#141a26")
    p = Px(img)
    wall_h = base_room(p, "#232c3d", "#161d2a", "#3f2e24", "#2b1f18", "#5c4430")
    # 天窗 + 星空
    window(p, 96, 10, 120, 62, "#4a3a2e", "#0b1122", star_view)
    p.poly([(96, 72), (216, 72), (220, 80), (92, 80)], "#6b5136")
    # 背景墙星点
    for sx, sy in ((30, 30), (52, 48), (250, 26), (300, 66), (330, 30), (352, 88), (70, 96), (286, 110)):
        p.px(sx, sy, "#4a5a78")
    # 壁炉
    p.rect(20, 116, 62, 42, "#4a3a30")
    p.rect(26, 124, 50, 34, "#1c1614")
    p.rect(38, 146, 26, 8, "#f2c14e")
    p.rect(44, 136, 14, 10, "#e05a7a")
    p.glow(20, 98, 66, 44, "#f2c14e", 55)
    # 书架
    shelf(p, 300, 100, 54, 58)
    books(p, 302, 100, 50, ["#8fd3c7", "#f2c14e", "#e05a7a", "#7aa7ff", "#b07cf0"])
    books(p, 302, 124, 50, ["#f6d98a", "#6ac06a", "#e4938b", "#9fb4d8"])
    # 单人沙发 + 小桌
    # 小沙发：靠背 + 坐垫 + 扶手 + 木脚
    p.rect(190, 160, 64, 26, "#7a5338")
    p.rect(194, 176, 56, 14, "#8fb5b0")
    p.rect(190, 178, 64, 10, "#5c3f2c")
    p.rect(186, 170, 6, 26, "#8a6a4a")
    p.rect(252, 170, 6, 26, "#8a6a4a")
    p.rect(194, 188, 5, 10, "#3a2a20")
    p.rect(246, 188, 5, 10, "#3a2a20")
    desk(p, 262, 152, 34, 6, "#6b5136", "#8a6a4a", "#3a2a20")
    lamp(p, 278, 140, "#f2c14e")
    # 床
    bed(p, 88, 176, 84, 42, "#6b5136", "#8a6a4a", "#efe8da", "#f4f1e8", "#7a9fb5")
    # 地毯
    rug(p, 104, 200, 150, 48, "#7a5338", "#5c3f2c", "#9a7c5e")
    # 串灯 + 星星
    string_lights(p, 14, 104, 270, 88, 16)
    # 前景吊灯
    p.rect(166, 82, 2, 18, "#3a2a20")
    p.ellipse(156, 98, 22, 14, "#f2c14e")
    p.ellipse(160, 102, 14, 8, "#f6d98a")
    p.glow(140, 84, 54, 36, "#f2c14e", 40)
    # 月光
    p.glow_poly([(96, 72), (140, 256), (220, 256), (216, 72)], "#8fb5b0", 22)
    p.rect(0, 0, W, 5, "#10151f")
    return p.composite()


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    for name, builder in (("a", direction_a), ("b", direction_b), ("c", direction_c)):
        image = builder()
        path = os.path.join(OUT_DIR, f"home-direction-{name}.png")
        image.save(path)
        print("saved", path, image.size)


if __name__ == "__main__":
    main()
