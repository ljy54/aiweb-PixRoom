"""M4-0 人形宠物方向稿生成器：三视图 + 立绘样张 + 方向对比图。

运行（仓库根目录，可重复运行，输出逐字节一致）：
  python frontend/scripts/assets/pet/humanoid_directions.py

输出：
  docs/assets/2026-11-06-m4-humanoid/humanoid-directions-overview.png
  docs/assets/2026-11-06-m4-humanoid/humanoid-direction-{a,b,c}.png

图源：humanoid_art.py（32×48 像素地图 + 调色板）。只用于方向选稿；正式图集在
M4-2 按选定方向生成。
"""

from __future__ import annotations

import os
import sys

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import humanoid_art as art  # noqa: E402


def find_root(start: str) -> str:
    cur = os.path.abspath(start)
    while True:
        if os.path.isdir(os.path.join(cur, "frontend")) and os.path.isdir(os.path.join(cur, "docs")):
            return cur
        parent = os.path.dirname(cur)
        if parent == cur:
            raise SystemExit("找不到仓库根目录")
        cur = parent


ROOT = find_root(HERE)
OUT_DIR = os.path.join(ROOT, "docs", "assets", "2026-11-06-m4-humanoid")
os.makedirs(OUT_DIR, exist_ok=True)

FONT_CANDIDATES = [
    "C:/Windows/Fonts/msyh.ttc",
    "C:/Windows/Fonts/simhei.ttf",
]
FONT_PATH = next((p for p in FONT_CANDIDATES if os.path.exists(p)), None)

PAPER = (244, 238, 226, 255)
PAPER_DARK = (233, 224, 208, 255)
INK = (38, 40, 52, 255)
INK_SOFT = (96, 95, 108, 255)
CARD = (250, 246, 237, 255)
CARD_EDGE = (208, 196, 176, 255)
ACCENT = {("a"): (63, 94, 166), ("b"): (74, 108, 180), ("c"): (43, 63, 116)}


def font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    if FONT_PATH:
        return ImageFont.truetype(FONT_PATH, size)
    return ImageFont.load_default()


def text(draw: ImageDraw.ImageDraw, xy, s, size=20, fill=INK, anchor="la"):
    draw.text(xy, s, font=font(size), fill=fill, anchor=anchor)


def big(img: Image.Image, scale: int) -> Image.Image:
    return img.resize((img.width * scale, img.height * scale), Image.NEAREST)


def paste_card(canvas: Image.Image, img: Image.Image, x: int, y: int, label: str = "") -> None:
    """带描边卡片地贴入一张像素图（x,y 为图像左上角）。"""
    draw = ImageDraw.Draw(canvas)
    pad = 10
    draw.rounded_rectangle(
        [x - pad, y - pad, x + img.width + pad, y + img.height + pad + (26 if label else 0)],
        radius=6,
        fill=CARD,
        outline=CARD_EDGE,
        width=2,
    )
    canvas.alpha_composite(img, (x, y))
    if label:
        text(draw, (x + img.width / 2, y + img.height + 16), label, size=18, fill=INK_SOFT, anchor="ma")


def palette_row(canvas: Image.Image, look: art.Look, x: int, y: int) -> int:
    keys = [
        ("发色深", "hair_d"),
        ("发色中", "hair_m"),
        ("发色浅", "hair_l"),
        ("主裙", "dress"),
        ("白/蕾丝", "white"),
        ("金/点缀", "gold"),
        ("蓝宝石", "gem"),
        ("耳鳍", "fin"),
        ("鲸尾", "tail"),
        ("皮肤", "skin"),
    ]
    draw = ImageDraw.Draw(canvas)
    sw = 34
    gap = 14
    for i, (label, key) in enumerate(keys):
        cx = x + i * (sw + gap)
        draw.rounded_rectangle([cx, y, cx + sw, y + sw], radius=4, fill=look.p(key), outline=(60, 60, 72, 255), width=1)
        text(draw, (cx + sw / 2, y + sw + 11), label, size=13, fill=INK_SOFT, anchor="ma")
    return x + len(keys) * (sw + gap)


def direction_sheet(look: art.Look) -> Image.Image:
    views = [("front", "正面 · 下"), ("back", "背面 · 上"), ("side", "侧面 · 右（镜像得到左）")]
    sprite_w, sprite_h = art.FRAME_W * 8, art.FRAME_H * 8  # 256 x 384
    portrait = big(art.render_portrait(look), 4)  # 256 x 384
    margin = 56
    gap = 24
    width = margin * 2 + len(views) * sprite_w + (len(views) - 1) * gap + 28 + portrait.width
    height = 188 + sprite_h + 60 + 110 + 180
    canvas = Image.new("RGBA", (width, height), PAPER)
    draw = ImageDraw.Draw(canvas)
    # 顶部渐变色块 + 标题
    draw.rectangle([0, 0, width, 148], fill=PAPER_DARK)
    accent = ACCENT[look.key]
    draw.rectangle([0, 0, 10, 148], fill=accent)
    text(draw, (margin, 30), f"方向 {look.key.upper()} · {look.name}", size=38, fill=INK)
    text(draw, (margin, 82), look.tagline, size=20, fill=INK_SOFT)
    text(draw, (width - margin, 34), "M4-0 人形方向稿（非最终素材）", size=18, fill=INK_SOFT, anchor="ra")

    x = margin
    top = 178
    for view, label in views:
        img = big(art.render_sprite(look, view), 8)
        paste_card(canvas, img, x, top, label)
        x += sprite_w + gap
    paste_card(canvas, portrait, x + 28, top, "立绘样张 · 同源 8x")

    # 调色板
    py = top + sprite_h + 96
    text(draw, (margin, py - 34), "调色板（A+C 冷蓝/白/薄荷同族）", size=20, fill=INK)
    palette_row(canvas, look, margin, py)

    # 设计说明
    notes = [
        f"比例：Q 版约 3 头身，场景 sprite 32×48 vpx，脚底锚点；{look.key.upper()} 方向整体{'更轻快' if look.key == 'b' else ('更优雅' if look.key == 'c' else '最贴参考图')}。",
        "发型：蓝→浅蓝渐变长发 + 月牙呆毛；" + {"a": "白色蕾丝女仆头饰", "b": "白色发带 + 小鲸鱼发夹", "c": "珍珠小冠 + 侧编发"}[look.key] + "。",
        "服装：" + {
            "a": "深蓝短袖女仆裙 + 白围裙/蝴蝶结 + 蓝宝石胸针 + 黑皮鞋白袜",
            "b": "浅蓝水手裙 + 白色水手领/泡袖 + 薄荷蝴蝶结与裙边 + 白袜深蓝鞋",
            "c": "深海长裙 + 白色蕾丝内衬 + 金边 + 小披肩 + 珍珠发饰",
        }[look.key] + "。",
        "共同特征（参考图辨识点）：鲸耳鳍、鲸尾、蓝宝石/珍珠、Q 版大眼；像素化为 3–5 级明暗 + 1px 描边，原创重绘。",
        "用途：场景内用 32×48 图集；PetPage/头像用同源 256×384 立绘。动画集 idle/walk/sit/swing/swim/look_up/talk/sleep/wave 在 M4-2 生成。",
    ]
    ny = py + 84
    for line in notes:
        text(draw, (margin, ny), "· " + line, size=17, fill=INK)
        ny += 30
    return canvas.convert("RGB")


def overview_sheet() -> Image.Image:
    scale = 6
    sprite_w, sprite_h = art.FRAME_W * scale, art.FRAME_H * scale
    portrait_w, portrait_h = 128, 192
    col_w = sprite_w + 28 + portrait_w
    margin = 52
    gap = 40
    width = margin * 2 + 3 * col_w + 2 * gap
    height = 170 + sprite_h + 130
    canvas = Image.new("RGBA", (width, height), PAPER)
    draw = ImageDraw.Draw(canvas)
    draw.rectangle([0, 0, width, 130], fill=PAPER_DARK)
    text(draw, (margin, 26), "M4-0 · 人形宠物三个方向（待你选稿）", size=36, fill=INK)
    text(draw, (margin, 76), "场景 sprite 32×48 vpx；每个方向均为同一 rig 换发型/裙装/头饰/调色板；像素化重绘、非最终素材。", size=18, fill=INK_SOFT)
    for i, key in enumerate(("a", "b", "c")):
        look = art.LOOKS[key]
        x = margin + i * (col_w + gap)
        top = 160
        img = big(art.render_sprite(look, "front"), scale)
        draw.rounded_rectangle(
            [x - 8, top - 8, x + col_w + 8, top + sprite_h + 82],
            radius=8,
            fill=CARD,
            outline=CARD_EDGE,
            width=2,
        )
        canvas.alpha_composite(img, (x, top))
        por = big(art.render_portrait(look), 2).resize((portrait_w, portrait_h), Image.NEAREST)
        canvas.alpha_composite(por, (x + sprite_w + 20, top + 60))
        text(draw, (x + 4, top + sprite_h + 26), f"{key.upper()} · {look.name}", size=26, fill=INK)
        hint = {"a": "最贴参考图 · 推荐", "b": "更轻快活泼", "c": "更优雅高挑"}[key]
        text(draw, (x + 4, top + sprite_h + 62), hint, size=17, fill=INK_SOFT)
    return canvas.convert("RGB")


def scene_scale_sheet() -> Image.Image:
    """把三个方向的 4x sprite 放回现小屋预览里，看场景内比例/配色融入。"""
    scene_path = os.path.join(
        ROOT, "docs", "assets", "2026-11-06-m1b", "home-day.png"
    )
    if os.path.exists(scene_path):
        scene = Image.open(scene_path).convert("RGBA")
    else:  # 兜底：不依赖预览图也能出图
        scene = Image.new("RGBA", (1536, 1024), (120, 96, 70, 255))
    width = scene.width
    header = 100
    canvas = Image.new("RGBA", (width, scene.height + header + 56), PAPER)
    draw = ImageDraw.Draw(canvas)
    draw.rectangle([0, 0, width, header], fill=PAPER_DARK)
    text(draw, (48, 24), "场景内比例参考 · 现小屋晴日（4x，非最终效果）", size=32, fill=INK)
    text(draw, (48, 66), "人形 32×48 vpx，与 16 vpx 家具/格子同密度；只用于看比例与配色是否融入。", size=17, fill=INK_SOFT)
    canvas.alpha_composite(scene, (0, header))
    spots = [(250, 944), (690, 944), (1130, 944)]
    names = {"a": "A 经典女仆", "b": "B 海风双马尾", "c": "C 深海小礼服"}
    for (x, feet_y), key in zip(spots, ("a", "b", "c")):
        look = art.LOOKS[key]
        img = big(art.render_sprite(look, "front"), 4)  # 128 x 192
        canvas.alpha_composite(img, (x, feet_y - img.height))
        draw = ImageDraw.Draw(canvas)
        draw.rounded_rectangle(
            [x - 6, feet_y + 6, x + img.width + 6, feet_y + 42],
            radius=5,
            fill=CARD,
            outline=CARD_EDGE,
            width=2,
        )
        text(draw, (x + img.width / 2, feet_y + 16), names[key], size=17, fill=INK, anchor="ma")
    return canvas.convert("RGB")


SELECTED = "a"  # 2026-11-06 用户选定方向 A（经典女仆）

ATLAS_SPEC = {
    "form": "HUMANOID",
    "selectedDirection": "A",
    "frameWidth": 32,
    "frameHeight": 48,
    "anchor": {"x": 16, "y": 45},
    "directions": ["down", "up", "side"],
    "sideMirror": True,
    "fps": 10,
    "clips": [
        {"name": "idle", "frames": 4, "loop": True},
        {"name": "walk", "frames": 6, "loop": True},
        {"name": "sit", "frames": 2, "loop": False},
        {"name": "swing", "frames": 2, "loop": True},
        {"name": "swim", "frames": 4, "loop": True},
        {"name": "look_up", "frames": 2, "loop": False},
        {"name": "talk", "frames": 2, "loop": True},
        {"name": "sleep", "frames": 2, "loop": True},
        {"name": "wave", "frames": 3, "loop": False},
    ],
    "portrait": {"width": 256, "height": 384, "usage": ["pet-page", "avatar"]},
    "sceneUsage": "humanoid sprite only; portrait not used in scene",
    "palette": "palette.json",
}


def export_baseline() -> None:
    """导出已选定方向 A 的「设计基线」素材包（供实现/验收对照）。"""
    import json

    look = art.LOOKS[SELECTED]
    out = os.path.join(OUT_DIR, "selected-a")
    os.makedirs(out, exist_ok=True)
    for view in ("front", "back", "side"):
        img = art.render_sprite(look, view)
        img.save(os.path.join(out, f"{view}.png"), optimize=True)
        big(img, 8).save(os.path.join(out, f"{view}@8x.png"), optimize=True)
    portrait = big(art.render_portrait(look), 4)  # 256 x 384
    portrait.save(os.path.join(out, "portrait-256x384.png"), optimize=True)
    with open(os.path.join(out, "palette.json"), "w", encoding="utf-8") as fh:
        json.dump(dict(sorted(look.palette.items())), fh, ensure_ascii=False, indent=2)
        fh.write("\n")
    with open(os.path.join(out, "atlas-spec.json"), "w", encoding="utf-8") as fh:
        json.dump(ATLAS_SPEC, fh, ensure_ascii=False, indent=2)
        fh.write("\n")
    with open(os.path.join(out, "README.md"), "w", encoding="utf-8") as fh:
        fh.write(
            "# M4 人形宠物 · 已选定方向 A 设计基线\n\n"
            "2026-11-06 用户选定方向 A（经典女仆）。本目录是**设计基线**，不是最终游戏素材：\n"
            "正式 32×48 帧图集与 256×384 立绘由 M4-2 按本基线（palette.json / atlas-spec.json）生成，\n"
            "生成脚本：`frontend/scripts/assets/pet/humanoid_directions.py`（可重跑，输出逐字节一致）。\n\n"
            "- `front.png` / `back.png` / `side.png`：32×48 1x 三视图（透明底）\n"
            "- `*@8x.png`：8x nearest 预览（256×384）\n"
            "- `portrait-256x384.png`：立绘样张（PetPage / 头像用）\n"
            "- `palette.json`：逐色板（字母 → hex）\n"
            "- `atlas-spec.json`：帧尺寸 / 锚点 / 方向 / clip / fps / 立绘规格\n\n"
            "约束：不得改变发型、裙装、头饰、配色与比例；动画帧可从本 rig 派生（附加姿态层），\n"
            "改设计需回到设计侧确认。第三方参考图不入库（仅风格讨论）。\n"
        )
    print(out)


def main() -> None:
    for key in ("a", "b", "c"):
        look = art.LOOKS[key]
        path = os.path.join(OUT_DIR, f"humanoid-direction-{key}.png")
        direction_sheet(look).save(path, optimize=True)
        print(path)
    overview = os.path.join(OUT_DIR, "humanoid-directions-overview.png")
    overview_sheet().save(overview, optimize=True)
    print(overview)
    scale = os.path.join(OUT_DIR, "humanoid-scene-scale.png")
    scene_scale_sheet().save(scale, optimize=True)
    print(scale)
    export_baseline()


if __name__ == "__main__":
    main()
