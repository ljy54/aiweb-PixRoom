#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""PixRoom 原创像素素材与种子数据生成器。

本脚本用程序化绘制（Pillow）生成项目所需的全部原创像素素材与 Flyway 种子 SQL：
  * 24 个 16x16 官方像素组件的 palette/pixels JSON
  * 3 张 800x600 房间封面（backend static/seed，供 media_asset 的 seed/ 路径读取）
  * 宠物鲸 4 帧 32x32 sprite sheet、logo、3 个头像、hero/og 主视觉、视频 poster
  * V2__seed_catalog.sql 与 V3__seed_demo_content.sql
  * 介绍视频 intro.mp4（需要脚本自带的 ffmpeg，见 scripts/.tools/）

设计约束：
  * 只使用品牌色板与由其派生的少量色阶，深色夜灯像素风；
  * 组件 sprite 固定 16x16，palette[0] 为透明，2-16 色；
  * 生成结果确定：固定随机种子、固定时间戳、不依赖网络与第三方素材。

用法：
    python scripts/generate_pixel_assets.py              # 生成图片 + SQL + 视频（若找到 ffmpeg）
    python scripts/generate_pixel_assets.py --no-video   # 只生成图片 + SQL
    python scripts/generate_pixel_assets.py --preview    # 额外输出 .tools/preview-*.png
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import os
import random
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
MIGRATION_DIR = ROOT / "backend/src/main/resources/db/migration"
SEED_STATIC_DIR = ROOT / "backend/src/main/resources/static/seed"
PUBLIC_IMAGES = ROOT / "frontend/public/images"
PUBLIC_SPRITES = ROOT / "frontend/public/sprites"
PUBLIC_MEDIA = ROOT / "frontend/public/media"
PUBLIC_VIDEOS = ROOT / "frontend/public/videos"
TOOLS_DIR = ROOT / "scripts/.tools"

# ---------------------------------------------------------------------------
# 品牌色板（与项目 token 一致）
# ---------------------------------------------------------------------------
TRANSPARENT = (0, 0, 0, 0)
INK = (0x17, 0x1A, 0x21, 255)        # 深底
PANEL = (0x21, 0x27, 0x34, 255)      # 面板
LAMP = (0xF2, 0xC1, 0x4E, 255)       # 暖灯
CORAL = (0xF2, 0x83, 0x6B, 255)      # 珊瑚
MINT = (0x8F, 0xD3, 0xC7, 255)       # 薄荷
BLUE = (0x7A, 0xA7, 0xFF, 255)       # 雾蓝
CREAM = (0xF4, 0xF1, 0xE8, 255)      # 文字/奶油
WOOD = (0x8A, 0x5A, 0x3B, 255)       # 木质中
WOOD_LIGHT = (0xB9, 0x7A, 0x4B, 255)  # 木质亮
WOOD_DARK = (0x5E, 0x3B, 0x2A, 255)  # 木质暗
LEAF_LIGHT = (0xA8, 0xC6, 0x86, 255)
LEAF_DARK = (0x5F, 0x8A, 0x5C, 255)
TAN = (0xC9, 0x8F, 0x5A, 255)
PURPLE = (0x4A, 0x3B, 0x5C, 255)
GOLD = (0xE8, 0xD4, 0x4D, 255)

# V6 草莓蛋糕专用色：由品牌珊瑚色派生的浅粉与草莓红（只在该组件调色板中出现）
CAKE_PINK = (0xF6, 0xB0, 0xAB, 255)
STRAWBERRY = (0xE0, 0x52, 0x5C, 255)

PALETTE = [
    TRANSPARENT, INK, PANEL, LAMP, CORAL, MINT, BLUE, CREAM,
    WOOD, WOOD_LIGHT, WOOD_DARK, LEAF_LIGHT, LEAF_DARK, TAN, PURPLE, GOLD,
]
PALETTE_HEX = [
    "#00000000", "#171a21", "#212734", "#f2c14e", "#f2836b", "#8fd3c7",
    "#7aa7ff", "#f4f1e8", "#8a5a3b", "#b97a4b", "#5e3b2a", "#a8c686",
    "#5f8a5c", "#c98f5a", "#4a3b5c", "#e8d44d",
]
_PALETTE_INDEX = {color: i for i, color in enumerate(PALETTE)}

# 场景背景派生色（只用于图片渲染，不进入组件 JSON）
BG_WALL = INK
BG_WALL_2 = (0x1B, 0x20, 0x2A, 255)
BG_WALL_3 = (0x25, 0x2C, 0x3A, 255)
BG_FLOOR = (0x6B, 0x46, 0x30, 255)
BG_FLOOR_2 = (0x7C, 0x51, 0x37, 255)
BG_FLOOR_3 = (0x4F, 0x33, 0x24, 255)
BG_GLOW = (0xF2, 0xC1, 0x4E, 0)  # 仅用于 alpha 光晕

# 固定时间戳：保证每次生成 SQL 的字节一致
SEED_TIME = "2026-11-01 09:00:00.000"
SEED_TIME_2 = "2026-11-02 20:30:00.000"
SEED_TIME_3 = "2026-11-03 21:00:00.000"


# ---------------------------------------------------------------------------
# 像素画布
# ---------------------------------------------------------------------------
class PixelCanvas:
    """限定调色板的像素画布：所有绘制颜色必须来自品牌色板。"""

    def __init__(self, width: int, height: int, extra_colors=()) -> None:
        self.width = width
        self.height = height
        self.image = Image.new("RGBA", (width, height), TRANSPARENT)
        self.draw = ImageDraw.Draw(self.image)
        self.extra_colors = set(extra_colors)

    # 基础图元 ------------------------------------------------------------
    def px(self, x: int, y: int, color) -> None:
        if 0 <= x < self.width and 0 <= y < self.height:
            self.image.putpixel((x, y), color)

    def rect(self, box, color) -> None:
        self.draw.rectangle(box, fill=color)

    def rounded(self, box, radius: int, color) -> None:
        self.draw.rounded_rectangle(box, radius=radius, fill=color)

    def ellipse(self, box, color) -> None:
        self.draw.ellipse(box, fill=color)

    def polygon(self, points, color) -> None:
        self.draw.polygon(points, fill=color)

    def line(self, points, color, width: int = 1) -> None:
        self.draw.line(points, fill=color, width=width)

    def hline(self, x0: int, x1: int, y: int, color) -> None:
        self.draw.rectangle((x0, y, x1, y), fill=color)

    def vline(self, x: int, y0: int, y1: int, color) -> None:
        self.draw.rectangle((x, y0, x, y1), fill=color)

    def dots(self, points, color) -> None:
        for x, y in points:
            self.px(x, y, color)

    # 输出 ----------------------------------------------------------------
    def to_pixel_json(self, name: str = "") -> dict:
        used = []
        data = []
        index_of = {TRANSPARENT: 0}
        for y in range(self.height):
            for x in range(self.width):
                color = self.image.getpixel((x, y))
                if color not in _PALETTE_INDEX and color not in self.extra_colors:
                    raise ValueError(f"{name}: 颜色 {color} 不在品牌色板或组件专属色中")
                if color not in index_of:
                    index_of[color] = len(used) + 1
                    used.append(color)
                data.append(index_of[color])
        if len(used) + 1 > 16:
            raise ValueError(f"{name}: 颜色数量超过 16")
        if len(used) + 1 < 2:
            raise ValueError(f"{name}: 至少需要 2 种颜色")
        palette = ["#00000000"] + [_hex_rgba(color) for color in used]
        return {
            "width": self.width,
            "height": self.height,
            "palette": palette,
            "data": data,
        }


def _hex_rgba(color) -> str:
    r, g, b, a = color
    if a == 255:
        return f"#{r:02x}{g:02x}{b:02x}"
    return f"#{r:02x}{g:02x}{b:02x}{a:02x}"


def star_points(cx: float, cy: float, outer: float, inner: float,
                points: int = 5, rotation: float = -90.0):
    result = []
    for i in range(points * 2):
        radius = outer if i % 2 == 0 else inner
        angle = math.radians(rotation + i * 180.0 / points)
        result.append((cx + radius * math.cos(angle), cy + radius * math.sin(angle)))
    return result


# ---------------------------------------------------------------------------
# 24 个官方组件 sprite（16x16，底部对齐地板）
# ---------------------------------------------------------------------------
def draw_round_bed() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 床架
    c.rounded((1, 6, 14, 15), 3, WOOD_DARK)
    c.rounded((2, 7, 13, 14), 2, WOOD)
    # 床头板
    c.rect((2, 3, 4, 9), WOOD_DARK)
    c.rect((3, 4, 3, 8), WOOD_LIGHT)
    # 床垫
    c.rounded((4, 7, 14, 12), 2, CREAM)
    # 枕头
    c.rounded((4, 7, 7, 10), 2, MINT)
    c.px(5, 8, CREAM)
    # 被子
    c.rounded((7, 8, 14, 12), 2, BLUE)
    c.rect((8, 8, 13, 8), CREAM)
    c.px(9, 9, CREAM)
    c.px(12, 10, CREAM)
    # 床腿
    c.rect((3, 14, 4, 15), INK)
    c.rect((12, 14, 13, 15), INK)
    return c


def draw_wood_table() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 桌腿
    c.rect((2, 8, 3, 15), WOOD_DARK)
    c.rect((12, 8, 13, 15), WOOD_DARK)
    # 横撑
    c.rect((3, 11, 12, 12), WOOD)
    # 桌面
    c.rounded((1, 5, 14, 8), 1, WOOD_LIGHT)
    c.rect((1, 8, 14, 8), WOOD)
    # 抽屉
    c.rect((5, 6, 10, 7), WOOD)
    c.rect((7, 7, 8, 7), GOLD)
    return c


def draw_wood_chair() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 靠背
    c.rect((4, 2, 11, 3), WOOD_LIGHT)
    c.rect((4, 4, 5, 9), WOOD)
    c.rect((10, 4, 11, 9), WOOD)
    c.rect((5, 6, 10, 7), WOOD_LIGHT)
    # 坐面
    c.rounded((3, 9, 12, 11), 1, WOOD_LIGHT)
    c.rect((3, 11, 12, 11), WOOD)
    # 椅腿
    c.rect((4, 12, 5, 15), WOOD_DARK)
    c.rect((10, 12, 11, 15), WOOD_DARK)
    return c


def draw_night_lamp() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 暖色光点
    c.dots([(2, 2), (13, 2), (1, 6), (14, 6), (3, 10), (12, 10)], GOLD)
    # 灯罩
    c.polygon([(4, 2), (11, 2), (13, 8), (2, 8)], LAMP)
    c.rect((2, 8, 13, 8), GOLD)
    # 灯罩高光
    c.rect((5, 4, 6, 6), CREAM)
    c.px(5, 7, CREAM)
    # 灯杆与底座
    c.rect((7, 9, 8, 13), WOOD_DARK)
    c.rounded((4, 13, 11, 15), 2, WOOD_DARK)
    c.rect((6, 13, 9, 13), WOOD_LIGHT)
    return c


def draw_bookshelf() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 外框
    c.rect((1, 0, 14, 15), WOOD_DARK)
    c.rect((2, 1, 13, 15), WOOD)
    c.rect((0, 0, 15, 1), WOOD_DARK)
    # 隔板
    for y in (5, 9, 13):
        c.rect((2, y, 13, y), WOOD_DARK)
    # 第一层：书
    books = [(2, MINT), (3, CORAL), (4, BLUE), (5, BLUE), (7, CREAM),
             (8, LAMP), (9, CORAL), (11, BLUE), (12, BLUE), (13, WOOD_LIGHT)]
    for x, color in books:
        c.rect((x, 2, x, 4), color)
    c.rect((6, 3, 6, 4), GOLD)
    # 第二层：盆栽 + 收纳盒
    c.rect((2, 6, 5, 8), WOOD_LIGHT)
    c.px(3, 6, LEAF_LIGHT)
    c.px(4, 6, LEAF_DARK)
    c.rect((4, 5, 5, 5), LEAF_LIGHT)
    c.rect((8, 7, 12, 8), CORAL)
    c.px(9, 8, CREAM)
    c.rect((7, 6, 7, 8), WOOD_DARK)
    # 第三层：篮子 + 书
    c.rect((2, 10, 7, 12), WOOD_LIGHT)
    c.rect((2, 11, 7, 11), WOOD_DARK)
    c.rect((9, 10, 10, 12), BLUE)
    c.rect((11, 10, 12, 12), MINT)
    c.rect((13, 10, 13, 12), CREAM)
    return c


def draw_sofa() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 靠背
    c.rounded((2, 3, 13, 9), 3, CORAL)
    c.rect((3, 5, 12, 5), CREAM)
    # 扶手
    c.rounded((1, 6, 3, 12), 2, CORAL)
    c.rounded((12, 6, 14, 12), 2, CORAL)
    # 坐垫
    c.rounded((2, 8, 13, 12), 2, CREAM)
    c.rect((3, 11, 12, 12), CORAL)
    # 抱枕
    c.rounded((4, 6, 6, 9), 1, MINT)
    c.rounded((10, 6, 12, 9), 1, BLUE)
    # 沙发脚
    c.rect((3, 13, 4, 15), INK)
    c.rect((11, 13, 12, 15), INK)
    return c


def draw_wardrobe() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 柜体
    c.rect((0, 1, 15, 2), WOOD_DARK)
    c.rect((1, 3, 14, 15), WOOD)
    # 双开门
    c.rect((2, 4, 7, 14), WOOD_LIGHT)
    c.rect((8, 4, 13, 14), WOOD_LIGHT)
    c.rect((7, 4, 7, 14), WOOD_DARK)
    # 门板凹槽
    c.rect((3, 6, 6, 11), WOOD)
    c.rect((9, 6, 12, 11), WOOD)
    # 把手
    c.rect((6, 8, 6, 10), GOLD)
    c.rect((9, 8, 9, 10), GOLD)
    # 柜脚
    c.rect((1, 15, 2, 15), WOOD_DARK)
    c.rect((13, 15, 14, 15), WOOD_DARK)
    return c


def draw_plant() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 叶子
    c.ellipse((2, 1, 10, 8), LEAF_DARK)
    c.ellipse((6, 0, 13, 7), LEAF_DARK)
    c.ellipse((3, 2, 7, 5), LEAF_LIGHT)
    c.ellipse((8, 1, 11, 4), LEAF_LIGHT)
    c.rect((7, 6, 8, 10), LEAF_DARK)
    c.px(6, 6, LEAF_LIGHT)
    c.px(9, 5, LEAF_LIGHT)
    # 花盆
    c.polygon([(4, 9), (11, 9), (10, 15), (5, 15)], CORAL)
    c.rect((3, 9, 12, 10), CORAL)
    c.rect((4, 10, 11, 10), WOOD_DARK)
    c.rect((4, 9, 5, 9), CREAM)
    c.px(6, 12, CREAM)
    return c


def draw_window() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 外框
    c.rect((0, 0, 15, 15), WOOD_DARK)
    c.rect((1, 1, 14, 1), WOOD_LIGHT)
    c.rect((1, 1, 1, 14), WOOD_LIGHT)
    # 夜空
    c.rect((2, 2, 13, 13), PANEL)
    # 窗格
    c.rect((7, 2, 8, 13), WOOD)
    c.rect((2, 7, 13, 8), WOOD)
    # 月亮与星星
    c.ellipse((9, 3, 12, 6), CREAM)
    c.dots([(4, 3), (5, 4), (3, 10), (11, 11), (12, 10), (4, 11)], GOLD)
    c.dots([(5, 2), (9, 10), (2, 5)], BLUE)
    # 窗台
    c.rect((0, 14, 15, 15), WOOD)
    c.rect((0, 14, 15, 14), WOOD_LIGHT)
    return c


def draw_poster() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 相框
    c.rect((1, 1, 14, 14), WOOD_DARK)
    c.rect((2, 2, 13, 13), CREAM)
    # 画面：夜海小鲸
    c.rect((3, 9, 12, 12), PANEL)
    c.rect((3, 12, 12, 12), BLUE)
    c.ellipse((4, 6, 11, 11), MINT)
    c.px(9, 8, INK)
    c.px(10, 8, INK)
    c.rect((5, 9, 8, 10), CREAM)
    c.ellipse((9, 3, 11, 5), LAMP)
    # 挂钉
    c.dots([(7, 0), (8, 0)], GOLD)
    return c


def draw_clock() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.ellipse((1, 1, 14, 14), WOOD_DARK)
    c.ellipse((2, 2, 13, 13), CREAM)
    # 刻度
    c.dots([(7, 3), (8, 3), (3, 7), (3, 8), (12, 7), (12, 8), (7, 12), (8, 12)], INK)
    # 指针
    c.rect((7, 4, 8, 7), INK)
    c.rect((8, 7, 11, 8), INK)
    c.px(7, 7, CORAL)
    c.px(8, 7, CORAL)
    # 挂钉
    c.px(7, 0, GOLD)
    return c


def draw_wall_lamp() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 光点
    c.dots([(2, 5), (1, 9), (13, 5), (14, 9), (4, 11), (11, 11)], GOLD)
    # 背板与支架
    c.rect((5, 12, 10, 13), WOOD_DARK)
    c.rect((6, 13, 9, 15), WOOD_DARK)
    c.rect((7, 9, 8, 12), WOOD_DARK)
    # 灯罩
    c.polygon([(3, 3), (12, 3), (10, 9), (5, 9)], LAMP)
    c.rect((4, 3, 11, 3), GOLD)
    c.rect((5, 9, 10, 9), GOLD)
    c.rect((7, 4, 8, 7), CREAM)
    return c


def draw_photo_wall() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 挂绳与钉子
    c.rect((1, 1, 14, 1), WOOD_DARK)
    c.dots([(3, 0), (8, 0), (13, 0)], GOLD)
    # 相框一：月亮
    c.rect((1, 2, 5, 9), CORAL)
    c.rect((2, 3, 4, 8), CREAM)
    c.rect((2, 4, 4, 7), PANEL)
    c.px(3, 5, LAMP)
    # 相框二：小鲸（更高）
    c.rect((6, 2, 10, 9), BLUE)
    c.rect((7, 3, 9, 8), CREAM)
    c.rect((7, 4, 9, 7), MINT)
    c.px(8, 5, INK)
    c.px(8, 6, CREAM)
    # 相框三：日落
    c.rect((11, 3, 14, 10), LAMP)
    c.rect((12, 4, 13, 9), CREAM)
    c.rect((12, 5, 13, 6), CORAL)
    c.rect((12, 8, 13, 9), BLUE)
    return c


def draw_shelf() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 层板
    c.rect((0, 9, 15, 10), WOOD_LIGHT)
    c.rect((0, 10, 15, 10), WOOD_DARK)
    # 支架
    c.rect((2, 10, 3, 14), WOOD_DARK)
    c.rect((12, 10, 13, 14), WOOD_DARK)
    # 小盆栽
    c.rect((2, 8, 4, 9), CORAL)
    c.px(3, 6, LEAF_LIGHT)
    c.px(2, 7, LEAF_DARK)
    c.px(4, 7, LEAF_DARK)
    # 书
    c.rect((6, 5, 7, 9), BLUE)
    c.rect((8, 4, 9, 9), CORAL)
    c.rect((10, 6, 11, 9), LAMP)
    # 小闹钟
    c.ellipse((12, 4, 14, 7), CREAM)
    c.px(13, 5, INK)
    c.px(13, 6, INK)
    return c


def draw_round_rug() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.ellipse((0, 2, 15, 15), CORAL)
    c.ellipse((1, 3, 14, 14), CREAM)
    c.ellipse((2, 4, 13, 13), CORAL)
    c.ellipse((4, 6, 11, 13), BLUE)
    c.ellipse((5, 7, 10, 12), CREAM)
    # 织纹
    c.dots([(3, 8), (12, 8), (7, 4), (8, 13)], GOLD)
    c.dots([(6, 9), (9, 9)], CORAL)
    return c


def draw_doormat() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.rounded((0, 4, 15, 14), 2, MINT)
    c.rounded((1, 5, 14, 13), 2, CREAM)
    c.rounded((2, 6, 13, 12), 1, MINT)
    # 简单纹理
    c.rect((4, 8, 6, 9), CORAL)
    c.rect((9, 8, 11, 9), CORAL)
    c.rect((6, 10, 9, 10), CORAL)
    # 流苏
    for x in range(2, 14, 2):
        c.px(x, 15, GOLD)
    return c


def draw_star_rug() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.ellipse((0, 2, 15, 15), PURPLE)
    c.ellipse((1, 3, 14, 14), PANEL)
    c.ellipse((2, 4, 13, 13), PURPLE)
    c.polygon(star_points(7.5, 8.5, 5.2, 2.4), GOLD)
    c.dots([(2, 5), (13, 6), (3, 13), (12, 13), (7, 3), (8, 13)], CREAM)
    c.dots([(5, 7), (10, 10)], LAMP)
    return c


def draw_grass_rug() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.ellipse((0, 2, 15, 15), LEAF_DARK)
    c.ellipse((1, 3, 14, 14), LEAF_LIGHT)
    # 草叶纹理
    c.dots([(4, 6), (5, 6), (9, 5), (12, 7), (3, 10), (11, 11), (7, 12)], LEAF_DARK)
    # 小花
    for x, y in ((5, 8), (10, 7), (6, 11), (11, 12)):
        c.px(x, y, CORAL)
        c.px(x, y - 1, CREAM)
    return c


def draw_ball() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.ellipse((2, 2, 13, 13), INK)
    c.ellipse((3, 3, 12, 12), CORAL)
    # 高光
    c.ellipse((5, 4, 7, 6), CREAM)
    # 缝线
    c.dots([(8, 3), (9, 4), (10, 6), (10, 7), (10, 8), (9, 10), (8, 11)], GOLD)
    c.dots([(4, 9), (5, 10), (6, 11)], GOLD)
    return c


def draw_teddy() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 耳朵
    c.ellipse((2, 1, 5, 4), TAN)
    c.ellipse((10, 1, 13, 4), TAN)
    c.ellipse((3, 2, 4, 3), CREAM)
    c.ellipse((11, 2, 12, 3), CREAM)
    # 头
    c.ellipse((3, 2, 12, 10), TAN)
    # 口鼻
    c.ellipse((5, 5, 10, 9), CREAM)
    c.rect((7, 7, 8, 7), INK)
    c.dots([(6, 5), (9, 5)], INK)
    # 身体
    c.ellipse((3, 9, 12, 15), TAN)
    c.ellipse((6, 10, 9, 14), CREAM)
    # 围巾
    c.rect((4, 9, 11, 10), CORAL)
    c.px(10, 11, CORAL)
    # 手臂
    c.ellipse((1, 9, 4, 13), TAN)
    c.ellipse((11, 9, 14, 13), TAN)
    # 脚
    c.rect((4, 14, 6, 15), TAN)
    c.rect((9, 14, 11, 15), TAN)
    return c


def draw_blocks() -> PixelCanvas:
    c = PixelCanvas(16, 16)

    def block(x0: int, y0: int, x1: int, y1: int, color) -> None:
        c.rect((x0 - 1, y0 - 1, x1 + 1, y1 + 1), INK)
        c.rect((x0, y0, x1, y1), color)
        c.rect((x0, y0, x1, y0), CREAM)

    block(2, 9, 7, 14, BLUE)
    block(9, 9, 13, 14, LAMP)
    block(5, 3, 10, 8, CORAL)
    # 字母积木
    c.dots([(6, 5), (9, 5), (5, 6), (9, 6), (6, 8), (9, 8)], CREAM)
    c.dots([(3, 11), (4, 12), (6, 11)], WOOD_DARK)
    return c


def draw_duck() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 身体
    c.ellipse((2, 6, 12, 14), LAMP)
    # 头
    c.ellipse((8, 2, 14, 9), LAMP)
    # 嘴
    c.polygon([(13, 5), (15, 6), (13, 8)], CORAL)
    # 眼睛
    c.dots([(11, 4), (11, 5)], INK)
    c.px(10, 4, CREAM)
    # 翅膀
    c.ellipse((4, 8, 8, 12), GOLD)
    c.px(5, 9, CREAM)
    # 尾巴
    c.polygon([(1, 7), (3, 9), (1, 10)], LAMP)
    # 脚
    c.rect((5, 14, 7, 15), CORAL)
    c.rect((9, 14, 11, 15), CORAL)
    return c


def draw_paper_plane() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 尾迹
    c.dots([(1, 9), (2, 7), (3, 5), (1, 12)], GOLD)
    # 机身
    c.polygon([(2, 11), (13, 2), (9, 13)], CREAM)
    # 阴影面
    c.polygon([(9, 13), (13, 2), (11, 9)], BLUE)
    # 折线
    c.line([(2, 11), (13, 2)], INK)
    c.line([(2, 11), (9, 13)], INK)
    return c


def draw_music_box() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    # 盒身
    c.rect((2, 8, 13, 15), WOOD)
    c.rect((2, 8, 13, 9), WOOD_LIGHT)
    c.rect((2, 8, 13, 8), GOLD)
    c.rect((3, 12, 12, 13), WOOD_DARK)
    # 发条
    c.rect((13, 11, 14, 12), GOLD)
    c.px(14, 10, GOLD)
    # 音符
    c.rect((10, 2, 10, 6), CREAM)
    c.rect((10, 2, 12, 3), CREAM)
    c.ellipse((8, 5, 10, 7), CREAM)
    c.px(7, 1, MINT)
    c.px(12, 0, MINT)
    return c


def draw_strawberry_cake() -> PixelCanvas:
    """V6 草莓蛋糕：粉色奶油 + 红色草莓 + 棕色蛋糕胚（16x16，底部对齐地板）。"""
    c = PixelCanvas(16, 16, extra_colors=(CAKE_PINK, STRAWBERRY))
    # 蛋糕胚（海绵）与夹层
    c.rect((3, 9, 12, 13), WOOD_LIGHT)
    c.rect((4, 11, 11, 11), WOOD)
    c.rect((4, 13, 11, 13), WOOD)
    c.rect((3, 10, 12, 10), CREAM)
    # 盘子
    c.ellipse((1, 13, 14, 15), CREAM)
    c.rect((2, 14, 13, 14), CREAM)
    c.rect((4, 14, 11, 14), MINT)
    # 草莓：先画果实与叶子，再用奶油盖住底部，形成"草莓坐在奶油上"的层次
    c.ellipse((6, 1, 10, 4), STRAWBERRY)
    c.rect((7, 0, 9, 0), LEAF_LIGHT)
    c.px(6, 1, LEAF_DARK)
    c.px(10, 1, LEAF_DARK)
    c.px(8, 0, LEAF_DARK)
    c.dots([(7, 2), (9, 3), (8, 4), (7, 4)], CREAM)
    # 粉色奶油顶（波浪边 + 滴落）
    c.rounded((2, 5, 13, 8), 2, CAKE_PINK)
    c.rect((3, 8, 12, 8), CAKE_PINK)
    for drip_x, drip_bottom in ((3, 10), (5, 9), (8, 10), (10, 9), (12, 10)):
        c.rect((drip_x, 9, drip_x, drip_bottom), CAKE_PINK)
    # 奶油高光
    c.rect((4, 5, 6, 5), CREAM)
    return c

# ---------------------------------------------------------------------------
# 组件元数据（名称、类别、图层、占地、标签必须与任务清单一致）
# ---------------------------------------------------------------------------
COMPONENTS = [
    {"id": 1, "key": "round_bed", "name": "小圆床", "category": "FURNITURE",
     "layer": 3, "fw": 2, "fh": 2, "draw": draw_round_bed,
     "tags": ["官方", "家具", "卧室", "暖色"]},
    {"id": 2, "key": "wood_table", "name": "木桌", "category": "FURNITURE",
     "layer": 3, "fw": 2, "fh": 1, "draw": draw_wood_table,
     "tags": ["官方", "家具", "木质", "书桌"]},
    {"id": 3, "key": "wood_chair", "name": "木椅", "category": "FURNITURE",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_wood_chair,
     "tags": ["官方", "家具", "木质", "椅子"]},
    {"id": 4, "key": "night_lamp", "name": "夜灯", "category": "FURNITURE",
     "layer": 3, "fw": 1, "fh": 2, "draw": draw_night_lamp,
     "tags": ["官方", "家具", "灯光", "夜晚", "暖色"]},
    {"id": 5, "key": "bookshelf", "name": "书架", "category": "FURNITURE",
     "layer": 3, "fw": 2, "fh": 2, "draw": draw_bookshelf,
     "tags": ["官方", "家具", "收纳", "木质"]},
    {"id": 6, "key": "sofa", "name": "沙发", "category": "FURNITURE",
     "layer": 3, "fw": 2, "fh": 1, "draw": draw_sofa,
     "tags": ["官方", "家具", "客厅", "软装"]},
    {"id": 7, "key": "wardrobe", "name": "衣柜", "category": "FURNITURE",
     "layer": 3, "fw": 2, "fh": 2, "draw": draw_wardrobe,
     "tags": ["官方", "家具", "收纳", "木质"]},
    {"id": 8, "key": "plant", "name": "绿植", "category": "FURNITURE",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_plant,
     "tags": ["官方", "家具", "植物", "自然"]},
    {"id": 9, "key": "window", "name": "窗户", "category": "WALL",
     "layer": 2, "fw": 2, "fh": 2, "draw": draw_window,
     "tags": ["官方", "墙饰", "夜晚", "星空"]},
    {"id": 10, "key": "poster", "name": "海报", "category": "WALL",
     "layer": 2, "fw": 1, "fh": 1, "draw": draw_poster,
     "tags": ["官方", "墙饰", "鲸鱼", "装饰"]},
    {"id": 11, "key": "clock", "name": "挂钟", "category": "WALL",
     "layer": 2, "fw": 1, "fh": 1, "draw": draw_clock,
     "tags": ["官方", "墙饰", "时间", "木质"]},
    {"id": 12, "key": "wall_lamp", "name": "壁灯", "category": "WALL",
     "layer": 2, "fw": 1, "fh": 1, "draw": draw_wall_lamp,
     "tags": ["官方", "墙饰", "灯光", "暖色"]},
    {"id": 13, "key": "photo_wall", "name": "照片墙", "category": "WALL",
     "layer": 2, "fw": 2, "fh": 1, "draw": draw_photo_wall,
     "tags": ["官方", "墙饰", "回忆", "装饰"]},
    {"id": 14, "key": "shelf", "name": "置物架", "category": "WALL",
     "layer": 2, "fw": 2, "fh": 1, "draw": draw_shelf,
     "tags": ["官方", "墙饰", "收纳", "木质"]},
    {"id": 15, "key": "round_rug", "name": "圆地毯", "category": "FLOOR",
     "layer": 1, "fw": 2, "fh": 2, "draw": draw_round_rug,
     "tags": ["官方", "地板", "圆形", "暖色"]},
    {"id": 16, "key": "doormat", "name": "地垫", "category": "FLOOR",
     "layer": 1, "fw": 2, "fh": 1, "draw": draw_doormat,
     "tags": ["官方", "地板", "入口", "薄荷"]},
    {"id": 17, "key": "star_rug", "name": "星星地毯", "category": "FLOOR",
     "layer": 1, "fw": 2, "fh": 2, "draw": draw_star_rug,
     "tags": ["官方", "地板", "星星", "夜晚"]},
    {"id": 18, "key": "grass_rug", "name": "草绿地毯", "category": "FLOOR",
     "layer": 1, "fw": 2, "fh": 2, "draw": draw_grass_rug,
     "tags": ["官方", "地板", "自然", "绿色"]},
    {"id": 19, "key": "ball", "name": "皮球", "category": "TOY",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_ball,
     "tags": ["官方", "玩具", "游戏", "珊瑚"]},
    {"id": 20, "key": "teddy", "name": "小熊玩偶", "category": "TOY",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_teddy,
     "tags": ["官方", "玩具", "玩偶", "陪伴"]},
    {"id": 21, "key": "blocks", "name": "积木", "category": "TOY",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_blocks,
     "tags": ["官方", "玩具", "益智", "色彩"]},
    {"id": 22, "key": "duck", "name": "小黄鸭", "category": "TOY",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_duck,
     "tags": ["官方", "玩具", "洗澡", "黄色"]},
    {"id": 23, "key": "paper_plane", "name": "纸飞机", "category": "TOY",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_paper_plane,
     "tags": ["官方", "玩具", "纸艺", "雾蓝"]},
    {"id": 24, "key": "music_box", "name": "音乐盒", "category": "TOY",
     "layer": 3, "fw": 1, "fh": 1, "draw": draw_music_box,
     "tags": ["官方", "玩具", "音乐", "木质"]},
]
COMPONENT_BY_ID = {item["id"]: item for item in COMPONENTS}

# --- V6 草莓蛋糕（id=25，独立于 V2 的 24 个官方组件，避免重跑时改动 V2） ---
CAKE_COMPONENT = {
    "id": 25,
    "key": "strawberry_cake",
    "name": "草莓蛋糕",
    "category": "FURNITURE",
    "layer": 3,
    "fw": 1,
    "fh": 1,
    "draw": draw_strawberry_cake,
    "tags": ["官方", "甜点", "蛋糕", "食物"],
}
CAKE_USER_COMPONENT = {"id": 33, "user_id": 2, "component_id": 25, "source": "IMPORTED",
                       "created_at": "2026-11-04 10:01:00.000"}
CAKE_PLACEMENT = {"id": 18, "room_id": 1, "component_id": 25, "x": 10, "y": 10,
                  "layer": 3, "rotation": 0, "z_index": 0,
                  "created_at": "2026-11-04 10:02:00.000"}



def build_sprites() -> dict[int, Image.Image]:
    """绘制全部官方组件，返回 id -> RGBA 图像。"""
    sprites = {}
    for item in COMPONENTS:
        canvas = item["draw"]()
        canvas.to_pixel_json(item["name"])  # 校验颜色/色数
        sprites[item["id"]] = canvas.image
    return sprites


# ---------------------------------------------------------------------------
# 宠物鲸 sprite（4 帧 x 32x32）、logo、头像
# ---------------------------------------------------------------------------
def draw_whale_frame(bob: int, tail: int, blink: bool, spout: int) -> PixelCanvas:
    c = PixelCanvas(32, 32)

    def yy(v: int) -> int:
        return v + bob

    # 喷水
    if spout >= 1:
        c.px(16, yy(7), BLUE)
        c.px(15, yy(8), BLUE)
        c.px(17, yy(8), BLUE)
    if spout >= 2:
        c.px(16, yy(6), BLUE)
        c.px(16, yy(4), MINT)
        c.px(15, yy(3), MINT)
        c.px(17, yy(3), MINT)
        c.px(16, yy(2), CREAM)
    # 尾鳍（面向右，尾巴在左）
    c.polygon([(7, yy(13)), (1, yy(9 + tail)), (2, yy(15 + tail)), (7, yy(17))], MINT)
    c.polygon([(7, yy(20)), (1, yy(25 + tail)), (2, yy(19 + tail)), (7, yy(17))], MINT)
    # 身体
    c.ellipse((5, yy(8), 29, yy(25)), MINT)
    # 背鳍
    c.polygon([(13, yy(9)), (16, yy(4)), (18, yy(9))], MINT)
    # 腹部
    c.ellipse((9, yy(17), 26, yy(26)), CREAM)
    # 侧鳍
    c.polygon([(14, yy(18)), (20, yy(17)), (16, yy(23))], BLUE)
    # 眼睛
    if blink:
        c.rect((23, yy(14), 24, yy(14)), INK)
    else:
        c.rect((23, yy(13), 24, yy(14)), INK)
        c.px(23, yy(13), CREAM)
    # 腮红与微笑
    c.px(22, yy(17), CORAL)
    c.px(25, yy(18), INK)
    c.px(26, yy(19), INK)
    c.px(27, yy(18), INK)
    # 肚皮纹理
    c.px(12, yy(21), MINT)
    c.px(15, yy(23), MINT)
    return c


WHALE_FRAMES = [
    dict(bob=0, tail=0, blink=False, spout=1),
    dict(bob=-1, tail=-2, blink=False, spout=2),
    dict(bob=0, tail=0, blink=True, spout=1),
    dict(bob=1, tail=2, blink=False, spout=0),
]


def build_whale_sheet() -> Image.Image:
    frames = []
    for spec in WHALE_FRAMES:
        canvas = draw_whale_frame(**spec)
        canvas.to_pixel_json("pet-whale")
        frames.append(canvas.image)
    sheet = Image.new("RGBA", (32 * len(frames), 32), TRANSPARENT)
    for index, frame in enumerate(frames):
        sheet.alpha_composite(frame, (32 * index, 0))
    return sheet


def draw_logo() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.rounded((0, 0, 15, 15), 4, INK)
    c.rounded((1, 1, 14, 14), 3, PANEL)
    c.dots([(2, 2), (13, 2), (2, 13), (13, 13)], GOLD)
    # 屋顶
    c.polygon([(2, 8), (8, 2), (14, 8)], CORAL)
    c.polygon([(4, 8), (8, 4), (12, 8)], CORAL)
    # 墙体
    c.rect((3, 8, 12, 14), CREAM)
    c.rect((3, 14, 12, 14), WOOD_LIGHT)
    # 烟囱
    c.rect((10, 4, 11, 7), WOOD)
    c.rect((10, 4, 11, 4), WOOD_LIGHT)
    # 暖窗
    c.rect((6, 10, 9, 13), LAMP)
    c.rect((7, 10, 7, 13), GOLD)
    c.rect((6, 11, 9, 11), GOLD)
    # 门
    c.rect((4, 11, 5, 14), WOOD_DARK)
    return c


def _avatar_panel() -> PixelCanvas:
    c = PixelCanvas(16, 16)
    c.rounded((0, 0, 15, 15), 4, INK)
    c.rounded((1, 1, 14, 14), 3, PANEL)
    return c


def draw_avatar_official() -> PixelCanvas:
    c = _avatar_panel()
    c.dots([(2, 2), (13, 2), (2, 13), (13, 13)], GOLD)
    c.polygon([(3, 7), (8, 3), (13, 7)], CORAL)
    c.rect((4, 7, 11, 12), CREAM)
    c.rect((4, 12, 11, 12), WOOD_LIGHT)
    c.rect((6, 9, 9, 12), LAMP)
    c.rect((7, 9, 7, 12), GOLD)
    c.rect((6, 10, 9, 10), GOLD)
    c.rect((4, 10, 5, 12), WOOD_DARK)
    return c


def draw_avatar_demo() -> PixelCanvas:
    c = _avatar_panel()
    c.dots([(2, 2), (13, 2), (2, 13), (13, 13)], BLUE)
    # 鲸头
    c.ellipse((2, 4, 13, 14), MINT)
    c.ellipse((4, 10, 11, 15), CREAM)
    # 侧鳍
    c.polygon([(2, 10), (5, 9), (3, 13)], BLUE)
    # 眼睛
    c.rect((9, 7, 10, 8), INK)
    c.px(9, 7, CREAM)
    c.px(8, 10, CORAL)
    # 微笑
    c.px(11, 10, INK)
    c.px(12, 11, INK)
    # 水柱
    c.px(7, 2, BLUE)
    c.px(6, 1, MINT)
    c.px(8, 1, MINT)
    return c


def draw_avatar_admin() -> PixelCanvas:
    c = _avatar_panel()
    c.dots([(2, 2), (13, 2), (2, 13), (13, 13)], GOLD)
    # 盾牌
    c.polygon([(8, 2), (13, 4), (13, 8), (8, 14), (3, 8), (3, 4)], GOLD)
    c.polygon([(8, 3), (12, 5), (12, 8), (8, 13), (4, 8), (4, 5)], CORAL)
    # 星星
    c.polygon(star_points(8, 8, 3.6, 1.6), CREAM)
    # 管理员肩章
    c.rect((5, 12, 6, 13), GOLD)
    c.rect((9, 12, 10, 13), GOLD)
    return c


# ---------------------------------------------------------------------------
# 文本渲染（中文使用系统字体，小字号 + 最近邻放大得到像素风）
# ---------------------------------------------------------------------------
CJK_FONT_CANDIDATES = [
    Path(os.environ.get("WINDIR", r"C:/Windows")) / "Fonts" / "simhei.ttf",
    Path(os.environ.get("WINDIR", r"C:/Windows")) / "Fonts" / "msyhbd.ttc",
    Path(os.environ.get("WINDIR", r"C:/Windows")) / "Fonts" / "msyh.ttc",
    Path("/usr/share/fonts/truetype/wqy/wqy-microhei.ttc"),
    Path("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"),
    Path("/System/Library/Fonts/PingFang.ttc"),
]


def find_cjk_font() -> Path | None:
    for candidate in CJK_FONT_CANDIDATES:
        if candidate.exists():
            return candidate
    return None


class TextPainter:
    def __init__(self) -> None:
        self.path = find_cjk_font()
        self.cjk = self.path is not None
        self._fonts: dict[int, ImageFont.FreeTypeFont | ImageFont.ImageFont] = {}

    def font(self, size: int):
        if size not in self._fonts:
            if self.path is not None:
                self._fonts[size] = ImageFont.truetype(str(self.path), size)
            else:
                self._fonts[size] = ImageFont.load_default(size=size)
        return self._fonts[size]

    def measure(self, text: str, size: int, scale: int = 1) -> tuple[int, int]:
        font = self.font(size)
        bbox = font.getbbox(text)
        return (bbox[2] - bbox[0]) * scale, (bbox[3] - bbox[1]) * scale

    def draw(self, base: Image.Image, xy, text: str, size: int, color,
             scale: int = 1, anchor: str = "lt", shadow=None) -> tuple[int, int]:
        font = self.font(size)
        bbox = font.getbbox(text)
        pad = 2
        tmp = Image.new("RGBA", (bbox[2] - bbox[0] + pad * 2, bbox[3] - bbox[1] + pad * 2), TRANSPARENT)
        td = ImageDraw.Draw(tmp)
        td.text((pad - bbox[0], pad - bbox[1]), text, font=font, fill=color)
        # 小字号中文用抗锯齿保字形，放大后保持柔和边缘
        if shadow is not None:
            offset = max(1, scale)
            mask = tmp.getchannel("A")
            shadow_img = Image.new("RGBA", tmp.size, shadow)
            shadow_img.putalpha(mask)
            padded = Image.new("RGBA", (tmp.width + offset, tmp.height + offset), TRANSPARENT)
            padded.alpha_composite(shadow_img, (offset, offset))
            padded.alpha_composite(tmp, (0, 0))
            tmp = padded
        if scale != 1:
            tmp = tmp.resize((tmp.width * scale, tmp.height * scale), Image.NEAREST)
        x, y = xy
        if "c" in anchor:
            x -= tmp.width // 2
        if "r" in anchor:
            x -= tmp.width
        if "m" in anchor:
            y -= tmp.height // 2
        if "b" in anchor:
            y -= tmp.height
        base.alpha_composite(tmp, (x - pad * scale, y - pad * scale))
        return tmp.width, tmp.height


# ---------------------------------------------------------------------------
# 场景：背景、组件放置、光晕、暗角
# ---------------------------------------------------------------------------
def _lerp(a, b, t: float):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(4))


class Scene:
    def __init__(self, width: int, height: int, background=INK) -> None:
        self.width = width
        self.height = height
        self.image = Image.new("RGBA", (width, height), background)

    def paste(self, sprite: Image.Image, x: int, y: int, width: int | None = None,
              height: int | None = None, alpha: int = 255) -> None:
        if width is None:
            width, height = sprite.size
        if (width, height) != sprite.size:
            sprite = sprite.resize((max(1, int(width)), max(1, int(height))), Image.NEAREST)
        if alpha < 255:
            sprite = sprite.copy()
            alpha_channel = sprite.getchannel("A").point(lambda v: v * alpha // 255)
            sprite.putalpha(alpha_channel)
        self.image.alpha_composite(sprite, (int(x), int(y)))

    def overlay(self) -> tuple[Image.Image, ImageDraw.ImageDraw]:
        layer = Image.new("RGBA", (self.width, self.height), TRANSPARENT)
        return layer, ImageDraw.Draw(layer)

    def add_glow(self, cx: float, cy: float, radius: float, color, strength: int = 110, steps: int = 7) -> None:
        layer, draw = self.overlay()
        for i in range(steps):
            t = i / steps
            r = radius * (1.0 - t * 0.72)
            alpha = int(strength * (t ** 1.6))
            if alpha <= 0:
                continue
            draw.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(color[0], color[1], color[2], alpha))
        self.image.alpha_composite(layer)

    def add_vignette(self, strength: int = 90) -> None:
        w, h = self.width, self.height
        small = 48
        grad = Image.new("L", (small, small), 0)
        gd = ImageDraw.Draw(grad)
        for i in range(small // 2, 0, -1):
            v = int(255 * (1.0 - (i / (small / 2)) ** 2))
            gd.ellipse((small // 2 - i, small // 2 - i, small // 2 + i, small // 2 + i), fill=v)
        grad = grad.resize((w, h), Image.BILINEAR)
        alpha = grad.point(lambda v: int((255 - v) * strength / 255))
        layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        layer.putalpha(alpha)
        self.image.alpha_composite(layer)


def draw_room_background(scene: Scene, floor_y: int, unit: int, rng: random.Random,
                         wall_style: str = "night", floor_style: str = "wood") -> None:
    """绘制深色夜灯像素房间的墙面与地板（用 unit 对齐像素块）。"""
    w, h = scene.width, scene.height
    u = max(1, unit)
    layer, draw = scene.overlay()

    # 墙面：由上到下从深到浅的夜色渐变
    top_dark = (8, 10, 15, 255)
    band = max(1, floor_y // 24)
    for y in range(0, floor_y, band):
        t = min(1.0, y / max(1, floor_y))
        draw.rectangle((0, y, w, min(floor_y, y + band - 1)), fill=_lerp(top_dark, BG_WALL_2, t ** 0.85))
    # 竖向壁板（弱对比）
    panel = 14 * u
    for x in range(panel, w, panel):
        draw.rectangle((x, 0, x + u - 1, floor_y - 6 * u), fill=(0x1E, 0x24, 0x30, 255))
        draw.rectangle((x + u, 0, x + u, floor_y - 6 * u), fill=(0x24, 0x2A, 0x38, 255))
    # 夜灯墙纸的星点
    for _ in range(max(8, w // (10 * u))):
        sx = rng.randrange(0, max(1, w // u)) * u
        sy = rng.randrange(2, max(3, (floor_y - 7 * u) // u)) * u
        draw.rectangle((sx, sy, sx + u - 1, sy + u - 1), fill=(0x2E, 0x36, 0x48, 255))
    # 墙裙 / 踢脚线
    draw.rectangle((0, floor_y - 7 * u, w, floor_y - 6 * u), fill=(0x2A, 0x1C, 0x14, 255))
    draw.rectangle((0, floor_y - 6 * u, w, floor_y - 1), fill=WOOD)
    draw.rectangle((0, floor_y - 6 * u, w, floor_y - 6 * u), fill=WOOD_LIGHT)
    draw.rectangle((0, floor_y - 2 * u, w, floor_y - 2 * u), fill=WOOD_DARK)
    # 木地板：横向长木板 + 错缝
    draw.rectangle((0, floor_y, w, h), fill=BG_FLOOR)
    plank = 5 * u
    row = 0
    for y in range(floor_y, h, plank):
        t = min(1.0, (y - floor_y) / max(1, h - floor_y))
        draw.rectangle((0, y, w, min(h, y + plank - 1)), fill=_lerp(BG_FLOOR, BG_FLOOR_3, t * 0.55))
        draw.rectangle((0, y, w, y), fill=BG_FLOOR_3)
        # 长木板接缝：每 4 行一个错缝，避免看起来像砖墙
        if row % 4 == 0:
            seam = ((row // 4) * 9 * u) % max(1, w)
            draw.rectangle((seam, y, seam + u - 1, min(h, y + plank - 1)), fill=BG_FLOOR_3)
        row += 1
    # 地板底部压暗
    for i in range(8):
        t = (i + 1) / 8.0
        y0 = h - (8 - i) * max(2, (h - floor_y) // 10)
        draw.rectangle((0, y0, w, h), fill=_lerp(BG_FLOOR, (26, 18, 14, 255), t * 0.55))
    scene.image.alpha_composite(layer)


def draw_placement(scene: Scene, sprites: dict[int, Image.Image], placement: dict,
                   tile: int, ox: int, floor_y: int, alpha: int = 255,
                   scale: float = 1.0, glow: bool = True) -> tuple[int, int, int, int]:
    """按 20x14 房间网格绘制一个放置物；返回像素矩形。"""
    item = COMPONENT_BY_ID[placement["component_id"]]
    width = int(item["fw"] * tile * scale)
    height = int(item["fh"] * tile * scale)
    x = int(ox + placement["x"] * tile + (item["fw"] * tile - width) / 2)
    y = int(floor_y + (placement["y"] - 8) * tile + (item["fh"] * tile - height))
    sprite = sprites[item["id"]]
    # 家具/玩具在地板上加一点投影
    if item["layer"] == 3 and alpha > 120:
        shadow, sd = scene.overlay()
        sd.ellipse((x + width * 0.12, y + height - tile * 0.28,
                    x + width * 0.88, y + height - tile * 0.12), fill=(0, 0, 0, 70))
        scene.image.alpha_composite(shadow)
    if alpha >= 250:
        scene.paste(sprite, x, y, width, height)
    else:
        scene.paste(sprite, x, y, width, height, alpha=alpha)
    if glow and item["id"] in (4, 12):
        scene.add_glow(x + width / 2, y + height * 0.35, width * 1.6, LAMP, strength=95)
    return x, y, width, height


def draw_pet(scene: Scene, sprite: Image.Image, x: int, y: int, scale: int = 2,
             alpha: int = 255, bob: int = 0) -> None:
    scene.paste(sprite, x, y + bob, 32 * scale, 32 * scale, alpha=alpha)


# ---------------------------------------------------------------------------
# 房间布局（V3 种子与封面渲染共用同一份数据）
# ---------------------------------------------------------------------------
ROOM_DEMO = {
    "id": 1,
    "user_id": 2,
    "name": "小鲸的窝",
    "wall_style": "night",
    "floor_style": "wood",
    "version": 3,
    "created_at": "2026-11-01 10:10:00.000",
    "updated_at": "2026-11-03 20:00:00.000",
    "placements": [
        {"component_id": 15, "x": 4, "y": 10, "layer": 1, "rotation": 0, "z_index": 0},
        {"component_id": 9, "x": 3, "y": 3, "layer": 2, "rotation": 0, "z_index": 10},
        {"component_id": 11, "x": 9, "y": 3, "layer": 2, "rotation": 0, "z_index": 11},
        {"component_id": 13, "x": 13, "y": 4, "layer": 2, "rotation": 0, "z_index": 12},
        {"component_id": 1, "x": 1, "y": 10, "layer": 3, "rotation": 0, "z_index": 20},
        {"component_id": 3, "x": 7, "y": 11, "layer": 3, "rotation": 0, "z_index": 21},
        {"component_id": 2, "x": 5, "y": 11, "layer": 3, "rotation": 0, "z_index": 22},
        {"component_id": 8, "x": 17, "y": 10, "layer": 3, "rotation": 0, "z_index": 23},
    ],
}

ROOM_OFFICIAL = {
    "id": 2,
    "user_id": 1,
    "name": "窗边的小屋",
    "wall_style": "night",
    "floor_style": "wood",
    "version": 5,
    "created_at": "2026-10-20 20:30:00.000",
    "updated_at": "2026-10-25 21:00:00.000",
    "placements": [
        {"component_id": 17, "x": 12, "y": 9, "layer": 1, "rotation": 0, "z_index": 0},
        {"component_id": 9, "x": 14, "y": 2, "layer": 2, "rotation": 0, "z_index": 10},
        {"component_id": 10, "x": 2, "y": 3, "layer": 2, "rotation": 0, "z_index": 11},
        {"component_id": 11, "x": 6, "y": 3, "layer": 2, "rotation": 0, "z_index": 12},
        {"component_id": 13, "x": 9, "y": 4, "layer": 2, "rotation": 0, "z_index": 13},
        {"component_id": 5, "x": 1, "y": 9, "layer": 3, "rotation": 0, "z_index": 20},
        {"component_id": 8, "x": 17, "y": 9, "layer": 3, "rotation": 0, "z_index": 21},
        {"component_id": 4, "x": 10, "y": 9, "layer": 3, "rotation": 0, "z_index": 22},
        {"component_id": 6, "x": 6, "y": 10, "layer": 3, "rotation": 0, "z_index": 23},
    ],
}

ROOMS = [ROOM_DEMO, ROOM_OFFICIAL]


def sorted_placements(placements: list[dict]) -> list[dict]:
    return sorted(placements, key=lambda p: (p["layer"], p["z_index"], p["component_id"]))


def draw_placements(scene: Scene, sprites: dict[int, Image.Image], placements: list[dict],
                    tile: int = 48, ox: int = 0, floor_y: int = 380,
                    alpha: int = 255, scale: float = 1.0) -> None:
    for placement in sorted_placements(placements):
        draw_placement(scene, sprites, placement, tile, ox, floor_y, alpha=alpha, scale=scale)


def add_stars(scene: Scene, rng: random.Random, max_y: int, unit: int, count: int = 16,
              colors=(BG_WALL_3, GOLD, CREAM)) -> None:
    layer, draw = scene.overlay()
    for _ in range(count):
        x = rng.randrange(2, max(4, scene.width // unit - 2)) * unit
        y = rng.randrange(3, max(5, max_y // unit - 2)) * unit
        color = colors[rng.randrange(0, len(colors))]
        size = unit if rng.random() < 0.7 else unit * 2
        draw.rectangle((x, y, x + size - 1, y + size - 1),
                       fill=(color[0], color[1], color[2], 200 if color == BG_WALL_3 else 235))
    scene.image.alpha_composite(layer)


def add_string_lights(scene: Scene, unit: int, y: int, sag: int, count: int = 10) -> None:
    """一条横跨房间的暖灯串：先画电线与灯泡，再加光晕，最后重描电线保证可见。"""
    w = scene.width
    steps = 48
    points = []
    for i in range(steps + 1):
        t = i / steps
        points.append((int(w * t), int(y + sag * 4 * t * (1 - t))))
    bulbs = []
    for i in range(count):
        t = (i + 0.5) / count
        bulbs.append((int(w * t), int(y + sag * 4 * t * (1 - t))))
    layer, draw = scene.overlay()
    draw.line(points, fill=WOOD_DARK, width=max(1, unit))
    for px, py in bulbs:
        draw.rectangle((px - unit, py, px + unit - 1, py + unit - 1), fill=INK)
        draw.rectangle((px - unit, py + unit, px + unit - 1, py + 2 * unit), fill=LAMP)
    scene.image.alpha_composite(layer)
    for px, py in bulbs:
        scene.add_glow(px, py + unit, 14 * unit, LAMP, strength=62, steps=5)
    # 光晕会盖住细线，最后重描电线与灯芯
    draw = ImageDraw.Draw(scene.image)
    draw.line(points, fill=(0x4A, 0x3B, 0x2C, 255), width=max(1, unit))
    for px, py in bulbs:
        draw.rectangle((px - unit, py, px + unit - 1, py + unit - 1), fill=LAMP)
        draw.rectangle((px - unit, py + unit, px + unit - 1, py + unit), fill=GOLD)


def add_light_beam(scene: Scene, points, color=BLUE, alpha: int = 26) -> None:
    layer, draw = scene.overlay()
    draw.polygon(points, fill=(color[0], color[1], color[2], alpha))
    scene.image.alpha_composite(layer)


def make_room_scene(width: int, height: int, unit: int, ox: int, floor_y: int,
                    placements: list[dict], sprites: dict[int, Image.Image],
                    rng: random.Random, *, stars: int = 10, lights: bool = False,
                    dim: int = 0) -> Scene:
    scene = Scene(width, height, INK)
    draw_room_background(scene, floor_y, unit, rng)
    if stars:
        add_stars(scene, rng, floor_y - 4 * unit, unit, stars)
    if lights:
        add_string_lights(scene, unit, max(unit * 6, floor_y // 5), unit * 3, count=10)
    draw_placements(scene, sprites, placements, tile=16 * unit, ox=ox, floor_y=floor_y)
    if dim:
        layer, draw = scene.overlay()
        draw.rectangle((0, 0, width, height), fill=(0, 0, 0, dim))
        scene.image.alpha_composite(layer)
    return scene


# ---------------------------------------------------------------------------
# 静态素材：3 张封面、hero、og、logo/头像、视频 poster
# ---------------------------------------------------------------------------
# ---------------------------------------------------------------------------
# 构图布局：素材渲染用（坐标与 20x14 房间网格同源，y=8 为地板线）
# 与 V3 种子房间保持同一套组件与相近摆位，仅为取景做构图微调。
# ---------------------------------------------------------------------------
LAYOUT_ROOM_COVER = [
    {"component_id": 17, "x": 8,  "y": 8, "layer": 1, "z_index": 0},   # 星星地毯
    {"component_id": 9,  "x": 6,  "y": 4, "layer": 2, "z_index": 10},  # 窗户
    {"component_id": 13, "x": 0,  "y": 5, "layer": 2, "z_index": 11},  # 照片墙
    {"component_id": 11, "x": 3,  "y": 5, "layer": 2, "z_index": 12},  # 挂钟
    {"component_id": 10, "x": 9,  "y": 5, "layer": 2, "z_index": 13},  # 海报
    {"component_id": 12, "x": 11, "y": 4, "layer": 2, "z_index": 14},  # 壁灯
    {"component_id": 14, "x": 1,  "y": 3, "layer": 2, "z_index": 15},  # 置物架
    {"component_id": 5,  "x": 0,  "y": 8, "layer": 3, "z_index": 20},  # 书架
    {"component_id": 6,  "x": 2,  "y": 9, "layer": 3, "z_index": 21},  # 沙发
    {"component_id": 2,  "x": 4,  "y": 9, "layer": 3, "z_index": 22},  # 木桌
    {"component_id": 3,  "x": 6,  "y": 9, "layer": 3, "z_index": 23},  # 木椅
    {"component_id": 8,  "x": 7,  "y": 8, "layer": 3, "z_index": 24},  # 绿植
    {"component_id": 4,  "x": 10, "y": 8, "layer": 3, "z_index": 25},  # 夜灯
    {"component_id": 20, "x": 11, "y": 9, "layer": 3, "z_index": 26},  # 小熊玩偶
    {"component_id": 22, "x": 9,  "y": 9, "layer": 3, "z_index": 27},  # 小黄鸭
]

LAYOUT_COMPONENT = [
    {"component_id": 15, "x": 3,  "y": 8, "layer": 1, "z_index": 0},   # 圆地毯
    {"component_id": 9,  "x": 1,  "y": 4, "layer": 2, "z_index": 10},  # 窗户
    {"component_id": 13, "x": 3,  "y": 5, "layer": 2, "z_index": 11},  # 照片墙
    {"component_id": 12, "x": 5,  "y": 4, "layer": 2, "z_index": 12},  # 壁灯
    {"component_id": 5,  "x": 0,  "y": 8, "layer": 3, "z_index": 20},  # 书架
    {"component_id": 1,  "x": 2,  "y": 8, "layer": 3, "z_index": 21},  # 小圆床
    {"component_id": 2,  "x": 4,  "y": 9, "layer": 3, "z_index": 22},  # 木桌
    {"component_id": 8,  "x": 5,  "y": 8, "layer": 3, "z_index": 23},  # 绿植
]

LAYOUT_MOMENT = [
    {"component_id": 17, "x": 9,  "y": 8, "layer": 1, "z_index": 0},   # 星星地毯
    {"component_id": 9,  "x": 7,  "y": 3, "layer": 2, "z_index": 10},  # 窗户
    {"component_id": 10, "x": 1,  "y": 4, "layer": 2, "z_index": 11},  # 海报
    {"component_id": 11, "x": 4,  "y": 4, "layer": 2, "z_index": 12},  # 挂钟
    {"component_id": 12, "x": 11, "y": 4, "layer": 2, "z_index": 13},  # 壁灯
    {"component_id": 5,  "x": 0,  "y": 8, "layer": 3, "z_index": 20},  # 书架
    {"component_id": 6,  "x": 2,  "y": 9, "layer": 3, "z_index": 21},  # 沙发
    {"component_id": 2,  "x": 4,  "y": 9, "layer": 3, "z_index": 22},  # 木桌
    {"component_id": 3,  "x": 6,  "y": 9, "layer": 3, "z_index": 23},  # 木椅
    {"component_id": 8,  "x": 7,  "y": 8, "layer": 3, "z_index": 24},  # 绿植
    {"component_id": 20, "x": 8,  "y": 9, "layer": 3, "z_index": 25},  # 小熊玩偶
    {"component_id": 4,  "x": 11, "y": 8, "layer": 3, "z_index": 26},  # 夜灯
]

LAYOUT_HERO = [
    {"component_id": 15, "x": 10, "y": 8, "layer": 1, "z_index": 0},   # 圆地毯
    {"component_id": 9,  "x": 5,  "y": 2, "layer": 2, "z_index": 10},  # 窗户
    {"component_id": 13, "x": 1,  "y": 3, "layer": 2, "z_index": 11},  # 照片墙
    {"component_id": 11, "x": 3,  "y": 3, "layer": 2, "z_index": 12},  # 挂钟
    {"component_id": 14, "x": 7,  "y": 3, "layer": 2, "z_index": 13},  # 置物架
    {"component_id": 10, "x": 9,  "y": 3, "layer": 2, "z_index": 14},  # 海报
    {"component_id": 12, "x": 11, "y": 3, "layer": 2, "z_index": 15},  # 壁灯
    {"component_id": 5,  "x": 1,  "y": 8, "layer": 3, "z_index": 20},  # 书架
    {"component_id": 1,  "x": 3,  "y": 8, "layer": 3, "z_index": 21},  # 小圆床
    {"component_id": 2,  "x": 5,  "y": 9, "layer": 3, "z_index": 22},  # 木桌
    {"component_id": 3,  "x": 7,  "y": 9, "layer": 3, "z_index": 23},  # 木椅
    {"component_id": 7,  "x": 8,  "y": 8, "layer": 3, "z_index": 24},  # 衣柜
    {"component_id": 6,  "x": 10, "y": 9, "layer": 3, "z_index": 25},  # 沙发
    {"component_id": 4,  "x": 12, "y": 8, "layer": 3, "z_index": 26},  # 夜灯
    {"component_id": 8,  "x": 13, "y": 8, "layer": 3, "z_index": 27},  # 绿植
    {"component_id": 22, "x": 6,  "y": 8, "layer": 3, "z_index": 28},  # 小黄鸭
    {"component_id": 20, "x": 9,  "y": 9, "layer": 3, "z_index": 29},  # 小熊玩偶
    {"component_id": 21, "x": 14, "y": 9, "layer": 3, "z_index": 30},  # 积木
    {"component_id": 23, "x": 2,  "y": 2, "layer": 3, "z_index": 31},  # 纸飞机（吊饰）
]

LAYOUT_OG = [
    {"component_id": 15, "x": 10, "y": 8, "layer": 1, "z_index": 0},
    {"component_id": 9,  "x": 5,  "y": 4, "layer": 2, "z_index": 10},
    {"component_id": 13, "x": 1,  "y": 4, "layer": 2, "z_index": 11},
    {"component_id": 11, "x": 3,  "y": 4, "layer": 2, "z_index": 12},
    {"component_id": 10, "x": 9,  "y": 4, "layer": 2, "z_index": 13},
    {"component_id": 12, "x": 11, "y": 4, "layer": 2, "z_index": 14},
    {"component_id": 14, "x": 13, "y": 4, "layer": 2, "z_index": 15},
    {"component_id": 5,  "x": 1,  "y": 8, "layer": 3, "z_index": 20},
    {"component_id": 1,  "x": 3,  "y": 8, "layer": 3, "z_index": 21},
    {"component_id": 2,  "x": 5,  "y": 9, "layer": 3, "z_index": 22},
    {"component_id": 3,  "x": 7,  "y": 9, "layer": 3, "z_index": 23},
    {"component_id": 7,  "x": 8,  "y": 8, "layer": 3, "z_index": 24},
    {"component_id": 6,  "x": 10, "y": 9, "layer": 3, "z_index": 25},
    {"component_id": 4,  "x": 12, "y": 8, "layer": 3, "z_index": 26},
    {"component_id": 8,  "x": 13, "y": 8, "layer": 3, "z_index": 27},
    {"component_id": 22, "x": 6,  "y": 8, "layer": 3, "z_index": 28},
    {"component_id": 20, "x": 9,  "y": 9, "layer": 3, "z_index": 29},
]

LAYOUT_POSTER = [
    {"component_id": 17, "x": 12, "y": 8, "layer": 1, "z_index": 0},   # 星星地毯
    {"component_id": 9,  "x": 16, "y": 2, "layer": 2, "z_index": 10},  # 窗户
    {"component_id": 11, "x": 13, "y": 3, "layer": 2, "z_index": 11},  # 挂钟
    {"component_id": 4,  "x": 15, "y": 8, "layer": 3, "z_index": 20},  # 夜灯
    {"component_id": 8,  "x": 18, "y": 8, "layer": 3, "z_index": 21},  # 绿植
    {"component_id": 3,  "x": 14, "y": 9, "layer": 3, "z_index": 22},  # 木椅
]


def layout_rect(scene_item: dict, tile: int, ox: int, floor_y: int) -> tuple[int, int, int, int]:
    item = COMPONENT_BY_ID[scene_item["component_id"]]
    return (ox + scene_item["x"] * tile,
            floor_y + (scene_item["y"] - 8) * tile,
            item["fw"] * tile, item["fh"] * tile)


def render_room_cover(sprites: dict[int, Image.Image], painter: TextPainter) -> Image.Image:
    rng = random.Random(2026110142)
    floor_y, unit = 420, 4
    scene = make_room_scene(800, 600, unit=unit, ox=0, floor_y=floor_y,
                            placements=LAYOUT_ROOM_COVER, sprites=sprites, rng=rng,
                            stars=20, lights=True)
    wx, wy, ww, wh = layout_rect(LAYOUT_ROOM_COVER[1], 16 * unit, 0, floor_y)
    add_light_beam(scene, [(wx + ww - 8, wy + wh), (wx + ww + 100, wy + wh + 70),
                           (wx + ww + 220, 600), (wx + ww + 20, 600)], BLUE, 20)
    scene.add_glow(wx + ww / 2, wy + wh / 2, 120, BLUE, strength=50, steps=5)
    scene.add_vignette(88)
    return scene.image


def render_component_cover(sprites: dict[int, Image.Image], painter: TextPainter) -> Image.Image:
    rng = random.Random(2026110143)
    floor_y, unit = 420, 4
    scene = make_room_scene(800, 600, unit=unit, ox=0, floor_y=floor_y,
                            placements=LAYOUT_COMPONENT, sprites=sprites, rng=rng,
                            stars=12, lights=False, dim=110)
    # 右侧工坊浮层
    layer, draw = scene.overlay()
    draw.rounded_rectangle((408, 88, 752, 552), radius=20,
                           fill=(0x17, 0x1A, 0x21, 234),
                           outline=(0xF2, 0xC1, 0x4E, 255), width=4)
    scene.image.alpha_composite(layer)
    painter.draw(scene.image, (440, 116), "工坊 · 官方组件", 18, CREAM, scale=2, shadow=INK)
    painter.draw(scene.image, (440, 162), "16 × 16 像素画布", 12, MINT, scale=2, shadow=INK)
    # 像素画布
    grid_origin = (440, 208)
    cell = 9
    layer, draw = scene.overlay()
    draw.rectangle((grid_origin[0] - 4, grid_origin[1] - 4,
                    grid_origin[0] + cell * 16 + 3, grid_origin[1] + cell * 16 + 3),
                   fill=PANEL, outline=INK, width=3)
    for i in range(17):
        color = (0x2C, 0x34, 0x46, 215) if i % 4 else (0x38, 0x43, 0x5A, 235)
        draw.line((grid_origin[0] + i * cell, grid_origin[1],
                   grid_origin[0] + i * cell, grid_origin[1] + cell * 16), fill=color, width=1)
        draw.line((grid_origin[0], grid_origin[1] + i * cell,
                   grid_origin[0] + cell * 16, grid_origin[1] + i * cell), fill=color, width=1)
    scene.image.alpha_composite(layer)
    scene.paste(sprites[4], grid_origin[0], grid_origin[1], cell * 16, cell * 16)
    # 调色板
    palette_y = 380
    layer, draw = scene.overlay()
    draw.rectangle((440, palette_y - 4, 720, palette_y + 34), fill=PANEL, outline=INK, width=3)
    scene.image.alpha_composite(layer)
    swatch = 14
    for i, color in enumerate(PALETTE):
        x = 448 + i * (swatch + 3)
        layer, draw = scene.overlay()
        draw.rectangle((x, palette_y + 3, x + swatch - 1, palette_y + swatch + 2),
                       fill=color if color != TRANSPARENT else (0x3A, 0x42, 0x52, 255),
                       outline=INK, width=1)
        scene.image.alpha_composite(layer)
    painter.draw(scene.image, (440, 430), "夜灯 · FURNITURE", 13, LAMP, scale=2, shadow=INK)
    painter.draw(scene.image, (440, 466), "占地 1×2 · 图层 3", 11, CREAM, scale=2, shadow=INK)
    painter.draw(scene.image, (440, 498), "标签：官方 / 灯光 / 夜晚", 9, CREAM, scale=2, shadow=INK)
    scene.add_vignette(96)
    return scene.image


def render_moment_cover(sprites: dict[int, Image.Image], painter: TextPainter) -> Image.Image:
    rng = random.Random(2026110144)
    floor_y, unit = 420, 4
    scene = make_room_scene(800, 600, unit=unit, ox=0, floor_y=floor_y,
                            placements=LAYOUT_MOMENT, sprites=sprites, rng=rng,
                            stars=24, lights=False)
    # 鲸站在窗边的星星地毯上
    whale = build_whale_sheet().crop((0, 0, 32, 32))
    scene.paste(whale, 612, 410, 96, 96)
    scene.add_glow(660, 462, 130, MINT, strength=40, steps=5)
    # 飘起的小心心
    hearts = [(592, 352), (700, 340), (724, 398), (600, 424)]
    layer, draw = scene.overlay()
    for hx, hy in hearts:
        draw.rectangle((hx, hy, hx + 3, hy + 3), fill=CORAL)
        draw.rectangle((hx + 5, hy, hx + 8, hy + 3), fill=CORAL)
        draw.rectangle((hx + 2, hy + 3, hx + 6, hy + 6), fill=CORAL)
        draw.rectangle((hx + 4, hy + 6, hx + 4, hy + 8), fill=CORAL)
    scene.image.alpha_composite(layer)
    # 拍立得照片边框
    layer, draw = scene.overlay()
    draw.rectangle((0, 0, 799, 599), outline=(0xF4, 0xF1, 0xE8, 230), width=8)
    draw.rectangle((10, 10, 789, 589), outline=(0x17, 0x1A, 0x21, 255), width=4)
    scene.image.alpha_composite(layer)
    painter.draw(scene.image, (48, 40), "瞬间 · 今晚的月光", 15, CREAM, scale=2, shadow=INK)
    painter.draw(scene.image, (50, 78), "2026.10.23 · 夜", 9, MINT, scale=2, shadow=INK)
    scene.add_vignette(80)
    return scene.image


def render_hero_room(sprites: dict[int, Image.Image], painter: TextPainter) -> Image.Image:
    rng = random.Random(2026110145)
    floor_y, unit, ox = 600, 4, -40
    scene = make_room_scene(1200, 800, unit=unit, ox=ox, floor_y=floor_y,
                            placements=LAYOUT_HERO, sprites=sprites, rng=rng,
                            stars=28, lights=True)
    wx, wy, ww, wh = layout_rect(LAYOUT_HERO[1], 16 * unit, ox, floor_y)
    add_light_beam(scene, [(wx + ww - 10, wy + wh), (wx + ww + 140, wy + wh + 90),
                           (wx + ww + 320, 800), (wx + ww + 40, 800)], BLUE, 22)
    scene.add_glow(wx + ww / 2, wy + wh / 2, 210, BLUE, strength=48, steps=6)
    # 宠物鲸
    whale = build_whale_sheet().crop((0, 0, 32, 32))
    scene.paste(whale, 940, 612, 128, 128)
    scene.add_glow(1004, 676, 190, MINT, strength=34, steps=5)
    # 飘浮尘埃 / 星屑
    layer, draw = scene.overlay()
    for _ in range(30):
        x = rng.randrange(50, 1150)
        y = rng.randrange(120, 740)
        alpha = rng.choice([60, 90, 130])
        draw.rectangle((x, y, x + 4, y + 4), fill=(0xF2, 0xC1, 0x4E, alpha))
    scene.image.alpha_composite(layer)
    scene.add_vignette(100)
    return scene.image


def render_og_cover(sprites: dict[int, Image.Image], painter: TextPainter) -> Image.Image:
    rng = random.Random(2026110146)
    floor_y, unit, ox = 420, 4, -40
    scene = make_room_scene(1200, 630, unit=unit, ox=ox, floor_y=floor_y,
                            placements=LAYOUT_OG, sprites=sprites, rng=rng,
                            stars=24, lights=False)
    # 顶/底渐变，保证标题可读
    layer, draw = scene.overlay()
    for i in range(14):
        draw.rectangle((0, i * 18, 1200, i * 18 + 18), fill=(0x08, 0x0A, 0x0F, 22))
    for i in range(18):
        draw.rectangle((0, 630 - i * 14, 1200, 630 - i * 14 + 14), fill=(0x08, 0x0A, 0x0F, 14))
    scene.image.alpha_composite(layer)
    # 左上品牌信息
    logo = draw_logo().image.resize((72, 72), Image.NEAREST)
    scene.paste(logo, 64, 36, 72, 72)
    painter.draw(scene.image, (154, 30), "PixRoom 像素小屋", 26, CREAM, scale=2, shadow=INK)
    painter.draw(scene.image, (156, 94), "给 AI 宠物一间你亲手布置的像素房间", 12, LAMP, scale=2, shadow=INK)
    # 底部说明
    painter.draw(scene.image, (600, 598), "原创像素组件 · 房间工坊 · 社区分享 · 本地运行", 10,
                 CREAM, scale=2, anchor="ct", shadow=INK)
    whale = build_whale_sheet().crop((0, 0, 32, 32))
    scene.paste(whale, 900, 438, 96, 96)
    scene.add_vignette(75)
    return scene.image


def render_intro_poster(sprites: dict[int, Image.Image], painter: TextPainter) -> Image.Image:
    """1280x720 视频 poster：640x360 像素画布（2x 像素块）再放大 2 倍，兼顾像素感与文字清晰度。"""
    rng = random.Random(2026110147)
    factor = 2
    width, height = 320 * factor, 180 * factor
    floor_y, unit = 126 * factor, factor
    scene = make_room_scene(width, height, unit=unit, ox=0, floor_y=floor_y,
                            placements=LAYOUT_POSTER, sprites=sprites, rng=rng,
                            stars=20, lights=False)
    whale = build_whale_sheet().crop((0, 0, 32, 32))
    scene.paste(whale, 196 * factor, 94 * factor, 32 * factor, 32 * factor)
    scene.add_glow(212 * factor, 112 * factor, 36 * factor, MINT, strength=70, steps=5)
    # 左侧压暗渐变
    layer, draw = scene.overlay()
    for x in range(0, 196 * factor, 8):
        alpha = int(max(0.0, (1 - x / (196.0 * factor))) * 205)
        draw.rectangle((x, 0, x + 7, height), fill=(0x0B, 0x0D, 0x12, alpha))
    scene.image.alpha_composite(layer)
    painter.draw(scene.image, (14 * factor, 14 * factor), "PixRoom", 20 * factor, CREAM,
                 scale=1, shadow=INK)
    painter.draw(scene.image, (15 * factor, 38 * factor), "像素小屋", 12 * factor, LAMP,
                 scale=1, shadow=INK)
    painter.draw(scene.image, (15 * factor, 56 * factor), "给 AI 宠物一间像素房间", 8 * factor,
                 CREAM, scale=1, shadow=INK)
    # 播放按钮
    layer, draw = scene.overlay()
    draw.rounded_rectangle((14 * factor, 78 * factor, 116 * factor, 106 * factor),
                           radius=8 * factor, fill=(0xF2, 0x83, 0x6B, 245))
    draw.polygon([(30 * factor, 84 * factor), (30 * factor, 100 * factor), (42 * factor, 92 * factor)],
                 fill=CREAM)
    scene.image.alpha_composite(layer)
    painter.draw(scene.image, (50 * factor, 84 * factor), "36 秒玩法介绍", 8 * factor, INK, scale=1)
    painter.draw(scene.image, (14 * factor, 156 * factor), "原创像素 · 本地素材 · 无需联网",
                 7 * factor, CREAM, scale=1, shadow=INK)
    scene.add_vignette(80)
    return scene.image.resize((1280, 720), Image.NEAREST)


# ---------------------------------------------------------------------------
# 生成静态素材并返回文件元数据（供 media_asset 使用）
# ---------------------------------------------------------------------------
def _ensure_dir(path: Path) -> None:
    path.mkdir(parents=True, exist_ok=True)


def save_png(image: Image.Image, path: Path, *, rgb: bool = True) -> Path:
    _ensure_dir(path.parent)
    out = image.convert("RGB") if rgb else image.convert("RGBA")
    out.save(path, format="PNG", optimize=True)
    return path


def file_metadata(path: Path) -> dict:
    data = path.read_bytes()
    with Image.open(path) as image:
        width, height = image.size
    return {
        "path": path,
        "bytes": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
        "width": width,
        "height": height,
    }


def build_static_assets(sprites: dict[int, Image.Image], painter: TextPainter) -> dict:
    results = {}

    room_cover = render_room_cover(sprites, painter)
    component_cover = render_component_cover(sprites, painter)
    moment_cover = render_moment_cover(sprites, painter)
    results["room-cover"] = save_png(room_cover, SEED_STATIC_DIR / "room-cover.png")
    results["component-cover"] = save_png(component_cover, SEED_STATIC_DIR / "component-cover.png")
    results["moment-cover"] = save_png(moment_cover, SEED_STATIC_DIR / "moment-cover.png")

    hero = render_hero_room(sprites, painter)
    results["hero-room"] = save_png(hero, PUBLIC_IMAGES / "hero-room.png")
    results["og-cover"] = save_png(render_og_cover(sprites, painter), PUBLIC_IMAGES / "og-cover.png")

    logo = draw_logo().image.resize((64, 64), Image.NEAREST)
    results["logo"] = save_png(logo, PUBLIC_IMAGES / "logo.png", rgb=False)
    for key, draw_fn in (("avatar-official", draw_avatar_official),
                         ("avatar-demo", draw_avatar_demo),
                         ("avatar-admin", draw_avatar_admin)):
        avatar = draw_fn().image.resize((64, 64), Image.NEAREST)
        results[key] = save_png(avatar, PUBLIC_IMAGES / f"{key}.png", rgb=False)

    whale_sheet = build_whale_sheet()
    results["pet-whale"] = save_png(whale_sheet, PUBLIC_SPRITES / "pet-whale.png", rgb=False)

    poster = render_intro_poster(sprites, painter)
    results["intro-poster"] = save_png(poster, PUBLIC_VIDEOS / "intro-poster.png")
    return results


# ---------------------------------------------------------------------------
# Flyway 种子 SQL（V2 / V3）
# ---------------------------------------------------------------------------
def sql_str(value: str) -> str:
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


def json_compact(value) -> str:
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def _component_rows() -> list[dict]:
    rows = []
    for item in COMPONENTS:
        canvas = item["draw"]()
        pixel = canvas.to_pixel_json(item["name"])
        rows.append({
            "id": item["id"],
            "item": item,
            "palette": pixel["palette"],
            "data": pixel["data"],
            "tags": item["tags"],
        })
    return rows


def build_v2_sql() -> str:
    lines = [
        "-- PixRoom 种子数据 V2：官方账号 + 24 个官方像素组件",
        "-- 由 scripts/generate_pixel_assets.py 生成，请勿手工修改。",
        "-- 依赖 V1__init.sql；组件均为 16x16、palette[0] 透明、2-16 色。",
        "",
        "INSERT INTO app_user (id, username, password_hash, nickname, role, status, created_at, updated_at)",
        "VALUES (1, 'official', '$2b$10$mSdenUe0E5SiFA6tTwb5MOJ9kOVUby9tnZdT38koTO9S5/P4D3Bse', '像素小屋官方',",
        "        'USER', 'ACTIVE', '2026-10-01 09:00:00.000', '2026-10-01 09:00:00.000');",
        "",
    ]
    for row in _component_rows():
        item = row["item"]
        base = row["id"] - 1
        created = f"2026-10-20 20:{base:02d}:00.000"
        lines.extend([
            f"-- {row['id']}. {item['name']}（{item['category']}，layer={item['layer']}，"
            f"占地 {item['fw']}x{item['fh']}）",
            "INSERT INTO pixel_component",
            "    (id, author_id, name, category, width, height, palette_json, pixels_json,",
            "     anchor_x, anchor_y, footprint_w, footprint_h, layer, tags_json,",
            "     visibility, status, remix_of, usage_count, created_at, updated_at)",
            "VALUES",
            f"    ({row['id']}, 1, {sql_str(item['name'])}, {sql_str(item['category'])}, 16, 16,",
            f"     {sql_str(json_compact(row['palette']))},",
            f"     {sql_str(json_compact(row['data']))},",
            f"     0, 0, {item['fw']}, {item['fh']}, {item['layer']}, {sql_str(json_compact(row['tags']))},",
            f"     'PUBLIC', 'ACTIVE', NULL, 0, '{created}', '{created}');",
            "",
        ])
    return "\n".join(lines) + "\n"


def build_v3_sql(media: dict) -> str:
    def ts(text_: str) -> str:
        return f"'{text_}'"

    lines = [
        "-- PixRoom 种子数据 V3：演示账号、宠物、房间与官方示例帖",
        "-- 由 scripts/generate_pixel_assets.py 生成，请勿手工修改。",
        "-- 依赖 V1__init.sql、V2__seed_catalog.sql；媒体文件位于 static/seed/。\n-- 组件库存：demo 8 件（IMPORTED）+ 官方 24 件（CREATED）。",
        "-- 不伪造点赞/评论：post_like、post_comment、post_collect 保持为空。",
        "",
        "-- 演示账号 + 管理员账号（仅开发/演示环境）",
        "INSERT INTO app_user (id, username, password_hash, nickname, role, status, created_at, updated_at)",
        "VALUES (2, 'demo', '$2b$10$gZByPOoxo3ksgGfnkoI4sOtKLzYU9yKoOTY95LIOX7/Je0OeFpDfq', '像素小鲸',",
        "        'USER', 'ACTIVE', '2026-11-01 10:00:00.000', '2026-11-01 10:00:00.000'),",
        "       (3, 'admin', '$2b$10$9unK104.yFdRxPZfJYun4eyC4ABJUoJ4X1LNZH7k/dibgf1Fnac1q', '像素管理员',",
        "        'ADMIN', 'ACTIVE', '2026-10-15 08:00:00.000', '2026-10-15 08:00:00.000');",
        "",
        "-- 演示宠物（原创像素鲸）",
        "INSERT INTO pet (id, user_id, name, species, palette_json, level, exp, mood, energy, hunger,",
        "                 last_tick_at, last_feed_at, last_pet_at, last_play_at, created_at, updated_at)",
        "VALUES (1, 2, '小鲸', 'WHALE', "
        "'{\"body\":\"#8fd3c7\",\"belly\":\"#f4f1e8\",\"accent\":\"#7aa7ff\",\"eye\":\"#171a21\"}',",
        "        3, 120, 82, 74, 18, '2026-11-03 21:00:00.000', NULL, NULL, NULL,",
        "        '2026-11-01 10:05:00.000', '2026-11-03 21:00:00.000');",
        "",
        "-- 房间：demo 一间（PUBLIC）+ 官方一间（PUBLIC）",
        "INSERT INTO room (id, user_id, name, width, height, wall_style, floor_style, version,",
        "                  visibility, source_room_id, source_user_id, created_at, updated_at)",
        "VALUES (1, 2, '小鲸的窝', 20, 14, 'night', 'wood', 3, 'PUBLIC', NULL, NULL,",
        "        '2026-11-01 10:10:00.000', '2026-11-03 20:00:00.000'),",
        "       (2, 1, '窗边的小屋', 20, 14, 'night', 'wood', 5, 'PUBLIC', NULL, NULL,",
        "        '2026-10-20 20:30:00.000', '2026-10-25 21:00:00.000');",
        "",
        "-- 房间放置物（坐标/图层/旋转均通过应用层与数据库校验）",
        "INSERT INTO room_placement (id, room_id, component_id, x, y, layer, rotation, z_index, created_at)",
        "VALUES",
    ]
    placement_rows = []
    placement_id = 1
    for room in ROOMS:
        for index, placement in enumerate(sorted_placements(room["placements"])):
            created = f"2026-11-01 10:{15 + index:02d}:00.000" if room["id"] == 1 \
                else f"2026-10-21 19:{index:02d}:00.000"
            placement_rows.append(
                f"    ({placement_id}, {room['id']}, {placement['component_id']}, "
                f"{placement['x']}, {placement['y']}, {placement['layer']}, "
                f"{placement['rotation']}, {placement['z_index']}, '{created}')"
            )
            placement_id += 1
    lines.append(",\n".join(placement_rows) + ";")
    lines.append("")
    lines.append("-- 用户组件库存：demo 房间实际用到的官方组件（IMPORTED）+ 官方账号全部组件（CREATED）")
    lines.append("INSERT INTO user_component (id, user_id, component_id, source, created_at)")
    lines.append("VALUES")
    inventory_rows = []
    demo_component_ids = [15, 9, 11, 13, 1, 3, 2, 8]
    for index, component_id in enumerate(demo_component_ids, start=1):
        inventory_rows.append(
            f"    ({index}, 2, {component_id}, 'IMPORTED', '2026-11-01 10:12:00.000')")
    for offset, component_id in enumerate(range(1, 25), start=9):
        created = f"2026-10-20 20:{component_id - 1:02d}:00.000"
        inventory_rows.append(
            f"    ({offset}, 1, {component_id}, 'CREATED', '{created}')")
    lines.append(",\n".join(inventory_rows) + ";")
    lines.append("")
    lines.append("-- 官方示例帖封面媒体（文件与 static/seed/ 下 PNG 一一对应）")
    media_rows = []
    media_specs = [
        ("room-cover", "ROOM_SNAPSHOT", "2026-10-22 20:00:00.000"),
        ("component-cover", "POST", "2026-10-22 20:05:00.000"),
        ("moment-cover", "POST", "2026-10-23 21:20:00.000"),
    ]
    for media_id, (key, kind, created) in enumerate(media_specs, start=1):
        meta = media[key]
        media_rows.append(
            f"    ({media_id}, 1, '{kind}', 'seed/{key}.png', 'image/png', "
            f"{meta['width']}, {meta['height']}, {meta['bytes']}, '{meta['sha256']}', "
            f"'PUBLIC', 'ACTIVE', '{created}')"
        )
    lines.extend([
        "INSERT INTO media_asset (id, owner_id, kind, storage_path, mime, width, height, bytes,",
        "                         sha256, visibility, status, created_at)",
        "VALUES",
        ",\n".join(media_rows) + ";",
        "",
        "-- 3 条官方示例帖：房间 / 组件 / 瞬间；计数保持 0，不伪造互动",
        "INSERT INTO community_post (id, user_id, type, title, caption, room_id, component_id,",
        "                            media_id, pet_id, source_post_id, status, like_count,",
        "                            comment_count, collect_count, created_at, updated_at)",
        "VALUES",
        "    (1, 1, 'ROOM', '窗边的小屋', "
        "'把官方房间「窗边的小屋」分享给大家：一盏夜灯、一排书架，窗外还有一轮月亮。全部组件都是原创像素画，欢迎来复刻。',",
        "     2, NULL, 1, NULL, NULL, 'ACTIVE', 0, 0, 0, '2026-10-22 20:10:00.000', '2026-10-22 20:10:00.000'),",
        "    (2, 1, 'COMPONENT', '暖光夜灯｜官方组件', "
        "'第一件官方像素组件：一盏会在夜里发光的夜灯。把它放进房间，整面墙都会暖起来。',",
        "     NULL, 4, 2, NULL, NULL, 'ACTIVE', 0, 0, 0, '2026-10-22 20:20:00.000', '2026-10-22 20:20:00.000'),",
        "    (3, 1, 'MOMENT', '今晚的月光', "
        "'夜里给小鲸关灯之前拍下的一张照片。窗外的月亮很亮，房间里只留一盏夜灯。',",
        "     NULL, NULL, 3, NULL, NULL, 'ACTIVE', 0, 0, 0, '2026-10-23 21:30:00.000', '2026-10-23 21:30:00.000');",
        "",
    ])
    return "\n".join(lines) + "\n"


def _cake_pixel_json() -> dict:
    canvas = CAKE_COMPONENT["draw"]()
    pixel = canvas.to_pixel_json(CAKE_COMPONENT["name"])
    return pixel


def validate_cake_seed(pixel: dict) -> None:
    """V6 自检：像素长度/索引范围/调色板/标签/坐标冲突，失败时直接中断生成。"""
    palette = pixel["palette"]
    data = pixel["data"]
    assert pixel["width"] == 16 and pixel["height"] == 16, "蛋糕画布必须是 16x16"
    assert 2 <= len(palette) <= 16, f"调色板数量非法：{len(palette)}"
    assert palette[0] == "#00000000", "palette[0] 必须透明"
    assert len(data) == 16 * 16, f"像素数量必须是 256，实际 {len(data)}"
    assert all(0 <= value < len(palette) for value in data), "像素索引越界"
    tags = CAKE_COMPONENT["tags"]
    assert len(tags) <= 5 and all(0 < len(tag) <= 12 for tag in tags), "标签数量/长度非法"
    assert CAKE_COMPONENT["category"] == "FURNITURE"
    assert (CAKE_COMPONENT["fw"], CAKE_COMPONENT["fh"]) == (1, 1)
    assert CAKE_COMPONENT["layer"] == 3
    # 冲突检查：demo 房间（room 1）现有放置物占地 vs 蛋糕 (10,10) 1x1
    occupied = set()
    for placement in ROOM_DEMO["placements"]:
        item = COMPONENT_BY_ID[placement["component_id"]]
        for dx in range(item["fw"]):
            for dy in range(item["fh"]):
                occupied.add((placement["x"] + dx, placement["y"] + dy))
    cake_cell = (CAKE_PLACEMENT["x"], CAKE_PLACEMENT["y"])
    assert cake_cell not in occupied, f"蛋糕坐标 {cake_cell} 与现有放置物冲突"
    assert CAKE_PLACEMENT["x"] + 1 <= 20 and CAKE_PLACEMENT["y"] + 1 <= 14, "蛋糕超出房间边界"
    print(f"  [V6 自检] palette={len(palette)} 色, pixels={len(data)}, "
          f"cake@({CAKE_PLACEMENT['x']},{CAKE_PLACEMENT['y']}) 无冲突")


def build_v6_sql() -> str:
    """V6 草莓蛋糕种子：组件 id=25 + demo 库存 + room 1 放置。"""
    pixel = _cake_pixel_json()
    validate_cake_seed(pixel)
    created = "2026-11-04 10:00:00.000"
    lines = [
        "-- V6：demo 房间「草莓蛋糕」种子（由 scripts/generate_pixel_assets.py 生成，确定性可复现）",
        "-- 依赖 V1-V5；pixel_component id=25 为 16x16 像素画："
        "palette[0] 透明、9 色，pixels 共 256 个索引。",
        "-- 放置：room 1 (user 2) 的地板空格 (x=10, y=10)，与 V3 现有 8 个 placement 不重叠。",
        "",
        "INSERT INTO pixel_component (id, author_id, name, category, width, height, palette_json, pixels_json,",
        "                             anchor_x, anchor_y, footprint_w, footprint_h, layer, tags_json,",
        "                             visibility, status, remix_of, usage_count, created_at, updated_at)",
        "VALUES",
        f"    (25, 1, '草莓蛋糕', 'FURNITURE', 16, 16,",
        f"     {sql_str(json_compact(pixel['palette']))},",
        f"     {sql_str(json_compact(pixel['data']))},",
        f"     0, 0, 1, 1, 3, {sql_str(json_compact(CAKE_COMPONENT['tags']))},"
        f"     'PUBLIC', 'ACTIVE', NULL, 0, '{created}', '{created}');",
        "",
        "INSERT INTO user_component (id, user_id, component_id, source, created_at)",
        "VALUES",
        f"    ({CAKE_USER_COMPONENT['id']}, {CAKE_USER_COMPONENT['user_id']}, "
        f"{CAKE_USER_COMPONENT['component_id']}, '{CAKE_USER_COMPONENT['source']}', "
        f"'{CAKE_USER_COMPONENT['created_at']}');",
        "",
        "INSERT INTO room_placement (id, room_id, component_id, x, y, layer, rotation, z_index, created_at)",
        "VALUES",
        f"    ({CAKE_PLACEMENT['id']}, {CAKE_PLACEMENT['room_id']}, {CAKE_PLACEMENT['component_id']}, "
        f"{CAKE_PLACEMENT['x']}, {CAKE_PLACEMENT['y']}, {CAKE_PLACEMENT['layer']}, "
        f"{CAKE_PLACEMENT['rotation']}, {CAKE_PLACEMENT['z_index']}, '{CAKE_PLACEMENT['created_at']}');",
        "",
    ]
    return "\n".join(lines) + "\n"


def write_sql_files(media: dict) -> dict[str, Path]:
    _ensure_dir(MIGRATION_DIR)
    v2 = MIGRATION_DIR / "V2__seed_catalog.sql"
    v3 = MIGRATION_DIR / "V3__seed_demo_content.sql"
    v2.write_text(build_v2_sql(), encoding="utf-8", newline="\n")
    v3.write_text(build_v3_sql(media), encoding="utf-8", newline="\n")
    v6 = MIGRATION_DIR / "V6__seed_cake.sql"
    v6.write_text(build_v6_sql(), encoding="utf-8", newline="\n")
    return {"v2": v2, "v3": v3, "v6": v6}


# ---------------------------------------------------------------------------
# 预览图（仅开发期人工检查，输出到 scripts/.tools/，不提交）
# ---------------------------------------------------------------------------
def build_preview_components(sprites: dict[int, Image.Image], painter: TextPainter) -> Image.Image:
    cell_w, cell_h = 168, 190
    cols, rows = 6, 4
    sheet = Image.new("RGBA", (cell_w * cols, cell_h * rows), (0x11, 0x14, 0x1A, 255))
    draw = ImageDraw.Draw(sheet)
    for index, item in enumerate(COMPONENTS):
        col = index % cols
        row = index // cols
        x = col * cell_w
        y = row * cell_h
        draw.rectangle((x + 4, y + 4, x + cell_w - 4, y + cell_h - 4),
                       fill=(0x1E, 0x23, 0x2E, 255), outline=(0x2E, 0x36, 0x48, 255))
        sprite = sprites[item["id"]].resize((16 * 7, 16 * 7), Image.NEAREST)
        sheet.alpha_composite(sprite, (x + (cell_w - 112) // 2, y + 10))
        painter.draw(sheet, (x + cell_w // 2, y + 128), f"{item['id']}. {item['name']}",
                     13, CREAM, anchor="ct")
        painter.draw(sheet, (x + cell_w // 2, y + 150),
                     f"{item['category']} · L{item['layer']} · {item['fw']}x{item['fh']}",
                     9, (0x8F, 0xD3, 0xC7, 255), anchor="ct")
        painter.draw(sheet, (x + cell_w // 2, y + 168), " / ".join(item["tags"][:3]),
                     8, (0x7A, 0xA7, 0xFF, 255), anchor="ct")
    return sheet


def build_preview_assets(paths: list[tuple[str, Path]], painter: TextPainter) -> Image.Image:
    thumb_w, thumb_h = 340, 240
    cols = 3
    rows = (len(paths) + cols - 1) // cols
    sheet = Image.new("RGBA", (thumb_w * cols, (thumb_h + 26) * rows), (0x11, 0x14, 0x1A, 255))
    for index, (label, path) in enumerate(paths):
        col = index % cols
        row = index // cols
        x = col * thumb_w
        y = row * (thumb_h + 26)
        with Image.open(path) as image:
            image = image.convert("RGBA")
            ratio = min((thumb_w - 16) / image.width, (thumb_h - 16) / image.height)
            size = (max(1, int(image.width * ratio)), max(1, int(image.height * ratio)))
            thumb = image.resize(size, Image.NEAREST)
        sheet.alpha_composite(thumb, (x + (thumb_w - size[0]) // 2, y + (thumb_h - size[1]) // 2))
        painter.draw(sheet, (x + thumb_w // 2, y + thumb_h + 2), f"{label}  {size[0]}x{size[1]}",
                     11, CREAM, anchor="ct")
    return sheet


# ---------------------------------------------------------------------------
# 站内介绍视频 intro.mp4：320x180 像素画布 -> 4x 最近邻放大到 1280x720
# 剧情：标题 -> 宠物入住 -> 布置房间 -> 工坊画组件 -> 相机 -> 社区
# ---------------------------------------------------------------------------
VIDEO_FPS = 15
VIDEO_DURATION = 36.0
VIDEO_W, VIDEO_H = 320, 180
VIDEO_SCALE = 4

CAPTIONS = [
    "宠物入住 · 小鲸搬进像素房间",
    "布置房间 · 24 件官方组件随意摆放",
    "工坊画组件 · 16×16 想画什么画什么",
    "相机 · 定格和宠物的每个瞬间",
    "社区 · 分享房间、组件和瞬间",
]

POP_ORDER = [17, 5, 2, 3, 8, 6, 4, 20, 22]  # 依次出现的家具/玩具

TITLE_END = 2.6
S1_END = 9.0
S2_END = 17.0
S3_END = 24.5
S4_END = 30.0
BOUNDARIES = [TITLE_END, S1_END, S2_END, S3_END, S4_END]


def find_ffmpeg() -> Path | None:
    for candidate in [TOOLS_DIR / "ffmpeg.exe", TOOLS_DIR / "bin" / "ffmpeg.exe"]:
        if candidate.exists():
            return candidate
    for candidate in sorted(TOOLS_DIR.glob("ffmpeg*/bin/ffmpeg.exe")):
        if candidate.exists():
            return candidate
    found = shutil.which("ffmpeg")
    return Path(found) if found else None


def _wrap_scene(image: Image.Image) -> Scene:
    scene = Scene(image.width, image.height)
    scene.image = image
    return scene


def _clamp01(value: float) -> float:
    return max(0.0, min(1.0, value))


def _ease_out(value: float) -> float:
    value = _clamp01(value)
    return 1.0 - (1.0 - value) ** 3


def _caption(frame: Image.Image, painter: TextPainter, index: int, caption: str) -> None:
    layer, draw = frame_overlay(frame)
    draw.rounded_rectangle((8, 150, 312, 174), radius=6, fill=(0x17, 0x1A, 0x21, 215))
    draw.ellipse((13, 155, 27, 169), fill=CORAL)
    frame.alpha_composite(layer)
    painter.draw(frame, (20, 155), str(index), 10, INK, scale=1)
    painter.draw(frame, (30, 155), caption, 9, CREAM, scale=1)


def frame_overlay(frame: Image.Image):
    layer = Image.new("RGBA", frame.size, TRANSPARENT)
    return layer, ImageDraw.Draw(layer)


def _watermark(frame: Image.Image, painter: TextPainter) -> None:
    painter.draw(frame, (313, 6), "PixRoom", 7, (0xF2, 0xC1, 0x4E, 190), scale=1, anchor="rt")


def _darken(frame: Image.Image, alpha: int) -> None:
    layer, draw = frame_overlay(frame)
    draw.rectangle((0, 0, frame.width, frame.height), fill=(0x00, 0x00, 0x00, alpha))
    frame.alpha_composite(layer)


def _draw_whale(frame: Image.Image, whale_frames: list[Image.Image], x: int, y: int,
                frame_index: int, flip: bool = False, alpha: int = 255) -> None:
    sprite = whale_frames[frame_index % len(whale_frames)]
    if flip:
        sprite = sprite.transpose(Image.FLIP_LEFT_RIGHT)
    scene = _wrap_scene(frame)
    scene.paste(sprite, x, y, 32, 32, alpha=alpha)


# ---- 各场景 ----------------------------------------------------------------
def render_title_frame(t: float, painter: TextPainter, whale_frames: list[Image.Image],
                       stages: dict) -> Image.Image:
    rng = random.Random(2026)
    frame = Image.new("RGBA", (VIDEO_W, VIDEO_H), INK)
    scene = _wrap_scene(frame)
    draw_room_background(scene, floor_y=134, unit=1, rng=rng)
    add_stars(scene, rng, 120, 1, count=22)
    _darken(frame, 90)
    # 中心品牌
    logo = draw_logo().image.resize((40, 40), Image.NEAREST)
    frame.alpha_composite(logo, (58, 34))
    painter.draw(frame, (108, 30), "PixRoom", 22, CREAM, scale=1, shadow=INK)
    painter.draw(frame, (110, 60), "像素小屋", 13, LAMP, scale=1, shadow=INK)
    painter.draw(frame, (111, 82), "给 AI 宠物一间像素房间", 8, CREAM, scale=1, shadow=INK)
    painter.draw(frame, (111, 96), "原创像素 · 本地运行 · 36 秒玩法", 7, MINT, scale=1, shadow=INK)
    # 鲸游过
    progress = _clamp01((t - 0.3) / (TITLE_END - 0.3))
    x = int(340 - progress * 420)
    _draw_whale(frame, whale_frames, x, 124 + int(4 * math.sin(t * 3)), int(t * 6), flip=True)
    _wrap_scene(frame).add_glow(x + 16, 140, 28, MINT, strength=55, steps=4)
    # 底部提示
    painter.draw(frame, (160, 168), "点击播放，看看小鲸的一天", 7, (0xF4, 0xF1, 0xE8, 170),
                 scale=1, anchor="ct", shadow=INK)
    return frame


def _resident_stage(stages: dict) -> Image.Image:
    return stages["resident"].copy()


def render_resident_frame(t: float, painter: TextPainter, whale_frames: list[Image.Image],
                          stages: dict) -> Image.Image:
    u = t - TITLE_END
    frame = _resident_stage(stages)
    # 鲸从右侧走进来，走到房间中间
    walk = _clamp01(u / 3.0)
    x = int(330 - (330 - 140) * _ease_out(walk))
    moving = walk < 1.0
    bob = -2 if (moving and int(u * 8) % 2 == 0) else 0
    if not moving:
        bob = -1 if int(u * 2) % 2 == 0 else 0
    whale_index = int(u * 6) if moving else int(u * 2)
    _draw_whale(frame, whale_frames, x, 110 + bob, whale_index, flip=moving)
    scene = _wrap_scene(frame)
    if not moving:
        scene.add_glow(x + 16, 126, 34, MINT, strength=45, steps=4)
        # 爱心
        heart_phase = int(u * 2)
        if heart_phase % 2 == 0:
            layer, draw = frame_overlay(frame)
            hx, hy = x + 26, 96 - int((u * 12) % 18)
            draw.rectangle((hx, hy, hx + 2, hy + 2), fill=CORAL)
            draw.rectangle((hx + 4, hy, hx + 6, hy + 2), fill=CORAL)
            draw.rectangle((hx + 1, hy + 2, hx + 5, hy + 4), fill=CORAL)
            frame.alpha_composite(layer)
    _caption(frame, painter, 1, CAPTIONS[0])
    _watermark(frame, painter)
    return frame


def render_decorate_frame(t: float, painter: TextPainter, whale_frames: list[Image.Image],
                          stages: dict) -> Image.Image:
    u = t - S1_END
    frame = stages["empty"].copy()
    scene = _wrap_scene(frame)
    for index, component_id in enumerate(POP_ORDER):
        start = 0.35 + index * 0.58
        if u < start:
            continue
        progress = _ease_out((u - start) / 0.40)
        placement = next(p for p in LAYOUT_ROOM_COVER if p["component_id"] == component_id)
        draw_placement(scene, stages["sprites"], placement, tile=16, ox=0, floor_y=126,
                       alpha=int(255 * min(1.0, progress * 1.4)), scale=0.25 + 0.75 * progress)
    # 宠物在旁边蹦
    hop = int(6 * abs(math.sin(u * 3.2)))
    _draw_whale(frame, whale_frames, 140, 108 - hop, int(u * 5), flip=False)
    scene.add_glow(156, 130, 30, MINT, strength=40, steps=4)
    # 收尾时整屋暖光
    if u > 6.2:
        scene.add_glow(250, 120, 80, LAMP, strength=50, steps=4)
        painter.draw(frame, (160, 40), "房间布置完成！", 10, CREAM, scale=1,
                     anchor="ct", shadow=INK)
    _caption(frame, painter, 2, CAPTIONS[1])
    _watermark(frame, painter)
    return frame


def render_studio_frame(t: float, painter: TextPainter, whale_frames: list[Image.Image],
                        stages: dict) -> Image.Image:
    u = t - S2_END
    sprites = stages["sprites"]
    frame = Image.new("RGBA", (VIDEO_W, VIDEO_H), INK)
    rng = random.Random(88)
    draw = ImageDraw.Draw(frame)
    # 背景暗纹
    for x in range(0, VIDEO_W, 16):
        draw.rectangle((x, 0, x, VIDEO_H), fill=(0x1B, 0x20, 0x2A, 255))
    for _ in range(26):
        px = rng.randrange(0, VIDEO_W // 4) * 4
        py = rng.randrange(0, VIDEO_H // 4) * 4
        draw.rectangle((px, py, px + 1, py + 1), fill=(0x2E, 0x36, 0x48, 255))
    # 面板
    layer, d = frame_overlay(frame)
    d.rounded_rectangle((16, 20, 172, 168), radius=8, fill=(0x21, 0x27, 0x34, 240),
                        outline=(0xF2, 0xC1, 0x4E, 255), width=2)
    frame.alpha_composite(layer)
    painter.draw(frame, (24, 24), "工坊 · 官方组件", 8, CREAM, scale=1, shadow=INK)
    # 画布
    cell = 7
    ox, oy = 28, 40
    layer, d = frame_overlay(frame)
    d.rectangle((ox - 2, oy - 2, ox + cell * 16 + 1, oy + cell * 16 + 1), fill=(0x17, 0x1A, 0x21, 255))
    for i in range(17):
        color = (0x2C, 0x34, 0x46, 220) if i % 4 else (0x38, 0x43, 0x5A, 235)
        d.line((ox + i * cell, oy, ox + i * cell, oy + cell * 16), fill=color, width=1)
        d.line((ox, oy + i * cell, ox + cell * 16, oy + i * cell), fill=color, width=1)
    frame.alpha_composite(layer)
    # 逐像素绘制夜灯
    reveal = int(_clamp01((u - 0.8) / 3.4) * 256)
    sprite = sprites[4]
    layer, d = frame_overlay(frame)
    for index in range(reveal):
        px, py = index % 16, index // 16
        color = sprite.getpixel((px, py))
        if color[3] > 0:
            d.rectangle((ox + px * cell, oy + py * cell,
                         ox + px * cell + cell - 1, oy + py * cell + cell - 1), fill=color)
    # 画笔光标
    if reveal < 256:
        cx, cy = reveal % 16, reveal // 16
        d.rectangle((ox + cx * cell - 1, oy + cy * cell - 1,
                     ox + cx * cell + cell, oy + cy * cell + cell), outline=CORAL, width=2)
    frame.alpha_composite(layer)
    # 调色板
    palette_colors = ["#00000000"] + ["#171a21", "#212734", "#f2c14e", "#f2836b", "#8fd3c7",
                                      "#7aa7ff", "#f4f1e8", "#8a5a3b", "#b97a4b", "#5e3b2a",
                                      "#a8c686", "#5f8a5c", "#c98f5a", "#4a3b5c", "#e8d44d"]
    selected = min(14, 3 + int(u * 2) % 12)
    layer, d = frame_overlay(frame)
    for index, hex_color in enumerate(palette_colors):
        col = index % 4
        row = index // 4
        sx = 196 + col * 28
        sy = 44 + row * 28
        if hex_color == "#00000000":
            fill = (0x3A, 0x42, 0x52, 255)
        else:
            fill = tuple(int(hex_color[i:i + 2], 16) for i in (1, 3, 5)) + (255,)
        d.rectangle((sx, sy, sx + 18, sy + 18), fill=fill, outline=INK, width=1)
        if index == selected:
            d.rectangle((sx - 2, sy - 2, sx + 20, sy + 20), outline=CREAM, width=2)
    frame.alpha_composite(layer)
    painter.draw(frame, (184, 24), "调色板", 8, CREAM, scale=1, shadow=INK)
    # 进度与完成提示
    if reveal >= 256:
        scene = _wrap_scene(frame)
        scene.add_glow(ox + 56, oy + 56, 60, LAMP, strength=80, steps=5)
        if u > 5.0:
            layer, d = frame_overlay(frame)
            d.rounded_rectangle((196, 154, 312, 178), radius=5, fill=(0x8F, 0xD3, 0xC7, 240))
            frame.alpha_composite(layer)
            painter.draw(frame, (202, 158), "夜灯 · 发布成功", 8, INK, scale=1)
    _caption(frame, painter, 3, CAPTIONS[2])
    _watermark(frame, painter)
    return frame


def render_camera_frame(t: float, painter: TextPainter, whale_frames: list[Image.Image],
                        stages: dict) -> Image.Image:
    u = t - S3_END
    frame = stages["furnished"].copy()
    scene = _wrap_scene(frame)
    # 宠物摆姿势
    pose = 1 if int(u * 3) % 2 == 0 else 0
    _draw_whale(frame, whale_frames, 146, 112, pose)
    scene.add_glow(162, 130, 32, MINT, strength=40, steps=4)
    flash_time = 3.3
    if u < flash_time:
        # 取景器 UI
        layer, d = frame_overlay(frame)
        d.rectangle((0, 0, VIDEO_W, 10), fill=(0x00, 0x00, 0x00, 130))
        d.rectangle((0, VIDEO_H - 26, VIDEO_W, VIDEO_H), fill=(0x00, 0x00, 0x00, 130))
        # 三分线
        d.line((107, 10, 107, VIDEO_H - 26), fill=(0xF4, 0xF1, 0xE8, 40), width=1)
        d.line((213, 10, 213, VIDEO_H - 26), fill=(0xF4, 0xF1, 0xE8, 40), width=1)
        # 取景框角
        for corner_x, corner_y, dx, dy in ((20, 20, 1, 1), (300, 20, -1, 1),
                                           (20, 136, 1, -1), (300, 136, -1, -1)):
            d.line((corner_x, corner_y, corner_x + dx * 20, corner_y), fill=CREAM, width=2)
            d.line((corner_x, corner_y, corner_x, corner_y + dy * 20), fill=CREAM, width=2)
        # 对焦框
        blink = (int(u * 6) % 2) == 0
        if blink:
            d.rectangle((138, 104, 198, 150), outline=(0xF2, 0xC1, 0x4E, 220), width=2)
        d.ellipse((24, 24, 32, 32), fill=CORAL)
        frame.alpha_composite(layer)
        painter.draw(frame, (38, 23), "REC", 8, CREAM, scale=1, shadow=INK)
        painter.draw(frame, (296, 22), "1/125 · F2.8", 7, CREAM, scale=1, anchor="rt", shadow=INK)
        painter.draw(frame, (160, 166), "按下快门，记录这一刻", 8, CREAM, scale=1, anchor="ct", shadow=INK)
    else:
        # 闪光
        flash_alpha = int(255 * max(0.0, 1.0 - (u - flash_time) / 0.45))
        if flash_alpha > 0:
            _darken(frame, 0)
            white = Image.new("RGBA", (VIDEO_W, VIDEO_H), (255, 255, 255, flash_alpha))
            frame.alpha_composite(white)
        # 照片卡片滑入
        slide = _ease_out((u - flash_time - 0.2) / 0.6)
        card_w, card_h = 116, 78
        card_x = int((VIDEO_W - card_w) / 2)
        card_y = int(VIDEO_H + 10 - (VIDEO_H - 14) * slide)
        layer, d = frame_overlay(frame)
        d.rounded_rectangle((card_x - 4, card_y - 4, card_x + card_w + 4, card_y + card_h + 16),
                            radius=6, fill=(0xF4, 0xF1, 0xE8, 245))
        frame.alpha_composite(layer)
        snapshot = stages["furnished"].resize((card_w - 8, 52), Image.NEAREST)
        frame.alpha_composite(snapshot, (card_x, card_y))
        painter.draw(frame, (card_x + card_w // 2, card_y + 56), "小鲸 · 第一个瞬间", 7, INK,
                     scale=1, anchor="ct")
    _caption(frame, painter, 4, CAPTIONS[3])
    _watermark(frame, painter)
    return frame


def render_community_frame(t: float, painter: TextPainter, whale_frames: list[Image.Image],
                           stages: dict) -> Image.Image:
    u = t - S4_END
    rng = random.Random(2027)
    frame = Image.new("RGBA", (VIDEO_W, VIDEO_H), INK)
    scene = _wrap_scene(frame)
    draw_room_background(scene, floor_y=150, unit=1, rng=rng)
    add_stars(scene, rng, 130, 1, count=20)
    _darken(frame, 60)
    painter.draw(frame, (160, 14), "社区 · 官方示例", 10, CREAM, scale=1, anchor="ct", shadow=INK)
    # 三张卡片依次浮现
    cards = [
        ("房间", 16, 48, 92, 64),
        ("组件", 114, 40, 92, 64),
        ("瞬间", 212, 50, 92, 64),
    ]
    for index, (label, x, y, w, h) in enumerate(cards):
        start = 0.3 + index * 0.55
        progress = _ease_out((u - start) / 0.5)
        if progress <= 0:
            continue
        alpha = int(255 * progress)
        y_offset = int((1 - progress) * 16)
        layer, d = frame_overlay(frame)
        d.rounded_rectangle((x, y + y_offset, x + w, y + h + y_offset), radius=6,
                            fill=(0x21, 0x27, 0x34, 245), outline=(0xF2, 0xC1, 0x4E, 255), width=2)
        frame.alpha_composite(layer)
        if index == 0:
            thumb = stages["furnished"].resize((w - 8, 42), Image.NEAREST)
            frame.alpha_composite(thumb, (x + 4, y + 4 + y_offset))
        elif index == 1:
            sprite = stages["sprites"][4].resize((32, 32), Image.NEAREST)
            frame.alpha_composite(sprite, (x + (w - 32) // 2, y + 6 + y_offset))
            layer, d = frame_overlay(frame)
            for i, color in enumerate([LAMP, CORAL, MINT, BLUE]):
                d.rectangle((x + 12 + i * 16, y + 40 + y_offset, x + 22 + i * 16, y + 46 + y_offset),
                            fill=color)
            frame.alpha_composite(layer)
        else:
            layer, d = frame_overlay(frame)
            d.ellipse((x + w - 34, y + 6 + y_offset, x + w - 16, y + 22 + y_offset), fill=CREAM)
            frame.alpha_composite(layer)
            whale = whale_frames[0].resize((28, 28), Image.NEAREST)
            frame.alpha_composite(whale, (x + 10, y + 12 + y_offset))
            layer, d = frame_overlay(frame)
            d.rectangle((x + 54, y + 18 + y_offset, x + 58, y + 22 + y_offset), fill=CORAL)
            d.rectangle((x + 56, y + 22 + y_offset, x + 56, y + 26 + y_offset), fill=CORAL)
            frame.alpha_composite(layer)
        painter.draw(frame, (x + w // 2, y + h - 14 + y_offset), label, 7, CREAM, scale=1, anchor="ct")
    # 收尾品牌页
    brand = _ease_out((u - 3.4) / 0.9)
    if brand > 0:
        layer, d = frame_overlay(frame)
        d.rectangle((0, 0, VIDEO_W, VIDEO_H), fill=(0x0B, 0x0D, 0x12, int(238 * brand)))
        frame.alpha_composite(layer)
        logo = draw_logo().image.resize((36, 36), Image.NEAREST)
        frame.alpha_composite(logo, (106, 48))
        painter.draw(frame, (150, 46), "PixRoom", 18, CREAM, scale=1, shadow=INK)
        painter.draw(frame, (152, 72), "像素小屋", 11, LAMP, scale=1, shadow=INK)
        painter.draw(frame, (160, 96), "给 AI 宠物一间你亲手布置的像素房间", 8, CREAM,
                     scale=1, anchor="ct", shadow=INK)
        painter.draw(frame, (160, 116), "原创像素 · 本地素材 · 无需联网", 7, MINT,
                     scale=1, anchor="ct", shadow=INK)
    _caption(frame, painter, 5, CAPTIONS[4])
    _watermark(frame, painter)
    return frame


def build_video_stages(sprites: dict[int, Image.Image]) -> dict:
    resident_placements = [
        {"component_id": 17, "x": 8, "y": 8, "layer": 1, "z_index": 0},
        {"component_id": 9, "x": 6, "y": 4, "layer": 2, "z_index": 10},
        {"component_id": 13, "x": 0, "y": 5, "layer": 2, "z_index": 11},
        {"component_id": 11, "x": 3, "y": 5, "layer": 2, "z_index": 12},
    ]
    rng_a = random.Random(11)
    resident = make_room_scene(VIDEO_W, VIDEO_H, unit=1, ox=0, floor_y=126,
                               placements=resident_placements, sprites=sprites, rng=rng_a,
                               stars=14, lights=False).image
    rng_b = random.Random(12)
    empty = make_room_scene(VIDEO_W, VIDEO_H, unit=1, ox=0, floor_y=126,
                            placements=[], sprites=sprites, rng=rng_b,
                            stars=14, lights=False).image
    rng_c = random.Random(13)
    furnished = make_room_scene(VIDEO_W, VIDEO_H, unit=1, ox=0, floor_y=126,
                                placements=LAYOUT_ROOM_COVER, sprites=sprites, rng=rng_c,
                                stars=14, lights=False).image
    return {
        "sprites": sprites,
        "resident": resident,
        "empty": empty,
        "furnished": furnished,
    }


def render_video_frame(t: float, painter: TextPainter, whale_frames: list[Image.Image],
                       stages: dict) -> Image.Image:
    if t < TITLE_END:
        frame = render_title_frame(t, painter, whale_frames, stages)
    elif t < S1_END:
        frame = render_resident_frame(t, painter, whale_frames, stages)
    elif t < S2_END:
        frame = render_decorate_frame(t, painter, whale_frames, stages)
    elif t < S3_END:
        frame = render_studio_frame(t, painter, whale_frames, stages)
    elif t < S4_END:
        frame = render_camera_frame(t, painter, whale_frames, stages)
    else:
        frame = render_community_frame(t, painter, whale_frames, stages)
    # 场景切换的短暂压黑
    for boundary in BOUNDARIES:
        distance = abs(t - boundary)
        if distance < 0.22:
            _darken(frame, int(190 * (1 - distance / 0.22)))
    # 片头/片尾淡入淡出
    if t < 0.6:
        _darken(frame, int(255 * (1 - t / 0.6)))
    if t > VIDEO_DURATION - 0.8:
        _darken(frame, int(255 * (t - (VIDEO_DURATION - 0.8)) / 0.8))
    return frame


def build_video_palette(painter: TextPainter, whale_frames: list[Image.Image],
                        stages: dict) -> Image.Image:
    """从多个场景帧统计固定调色板，避免逐帧调色板抖动并提升压缩率。"""
    sample_times = [1.2, 5.0, 12.0, 20.0, 27.0, 33.0]
    samples = [render_video_frame(time_point, painter, whale_frames, stages).convert("RGB")
               for time_point in sample_times]
    strip = Image.new("RGB", (VIDEO_W * len(samples), VIDEO_H))
    for index, sample in enumerate(samples):
        strip.paste(sample, (VIDEO_W * index, 0))
    return strip.quantize(colors=96, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)


def generate_video(painter: TextPainter) -> bool:
    ffmpeg = find_ffmpeg()
    if ffmpeg is None:
        return False
    sprites = build_sprites()
    whale_sheet = build_whale_sheet()
    whale_frames = [whale_sheet.crop((32 * i, 0, 32 * i + 32, 32)) for i in range(4)]
    stages = build_video_stages(sprites)
    _ensure_dir(PUBLIC_VIDEOS)
    output = PUBLIC_VIDEOS / "intro.mp4"
    total_frames = int(round(VIDEO_DURATION * VIDEO_FPS))
    command = [
        str(ffmpeg), "-y", "-loglevel", "error",
        "-f", "rawvideo", "-pix_fmt", "rgb24",
        "-s", f"{VIDEO_W}x{VIDEO_H}", "-r", str(VIDEO_FPS),
        "-i", "-",
        "-vf", f"scale={VIDEO_W * VIDEO_SCALE}:{VIDEO_H * VIDEO_SCALE}:flags=neighbor",
        "-an", "-c:v", "libx264", "-preset", "slow", "-crf", "19", "-tune", "animation",
        "-maxrate", "3500k", "-bufsize", "7000k",
        "-pix_fmt", "yuv420p", "-movflags", "+faststart", str(output),
    ]
    print(f"  ffmpeg: {ffmpeg}")
    process = subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                               stderr=subprocess.PIPE)
    assert process.stdin is not None
    try:
        fixed_palette = build_video_palette(painter, whale_frames, stages)
        for index in range(total_frames):
            t = index / VIDEO_FPS
            frame = render_video_frame(t, painter, whale_frames, stages).convert("RGB")
            # 固定 96 色调色板量化：去掉渐变噪点，保证像素动画的平涂质感并压低码率
            frame = frame.quantize(palette=fixed_palette, dither=Image.Dither.NONE).convert("RGB")
            process.stdin.write(frame.tobytes())
            if index % 90 == 0:
                print(f"  帧 {index}/{total_frames} ...")
    finally:
        process.stdin.close()
    stderr = process.stderr.read().decode("utf-8", "replace") if process.stderr else ""
    returncode = process.wait()
    if returncode != 0:
        print(f"ffmpeg 失败（{returncode}）：{stderr[:2000]}", file=sys.stderr)
        return False
    return output.exists()


# ---------------------------------------------------------------------------
# 主流程
# ---------------------------------------------------------------------------
def human_size(num_bytes: int) -> str:
    if num_bytes >= 1024 * 1024:
        return f"{num_bytes / (1024 * 1024):.2f} MB"
    if num_bytes >= 1024:
        return f"{num_bytes / 1024:.1f} KB"
    return f"{num_bytes} B"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="PixRoom 原创像素素材与种子数据生成器")
    parser.add_argument("--no-video", action="store_true", help="跳过 intro.mp4 生成")
    parser.add_argument("--video-only", action="store_true", help="只生成 intro.mp4")
    parser.add_argument("--preview", action="store_true", help="输出 scripts/.tools/ 下的预览图")
    args = parser.parse_args(argv)

    painter = TextPainter()
    if painter.path is None:
        print("警告：未找到中文字体，图片内文字将退化为英文/默认字体", file=sys.stderr)
    else:
        print(f"[字体] {painter.path}")

    if not args.video_only:
        print("[1/3] 绘制 24 个官方组件 ...")
        sprites = build_sprites()
        build_whale_sheet()  # 校验宠物帧
        print("[2/3] 渲染房间封面 / hero / og / logo / 头像 / poster ...")
        assets = build_static_assets(sprites, painter)
        media = {key: file_metadata(assets[key])
                 for key in ("room-cover", "component-cover", "moment-cover")}
        print("[3/3] 生成 Flyway V2 / V3 / V6 种子 SQL ...")
        sql_paths = write_sql_files(media)

        print("\n== 生成文件 ==")
        for key, path in assets.items():
            with Image.open(path) as image:
                size = image.size
            print(f"  {path.relative_to(ROOT)}  {size[0]}x{size[1]}  {human_size(path.stat().st_size)}")
        for key, path in sql_paths.items():
            print(f"  {path.relative_to(ROOT)}  {human_size(path.stat().st_size)}")
        for key in ("room-cover", "component-cover", "moment-cover"):
            meta = media[key]
            print(f"  media {key}: {meta['bytes']} bytes  sha256={meta['sha256'][:16]}…")

        if args.preview:
            _ensure_dir(TOOLS_DIR)
            preview_components = build_preview_components(sprites, painter)
            preview_components_path = TOOLS_DIR / "preview-components.png"
            preview_components.save(preview_components_path)
            print(f"\n预览：{preview_components_path}")
            ordered = [(key, path) for key, path in assets.items()]
            preview_assets = build_preview_assets(ordered, painter)
            preview_assets_path = TOOLS_DIR / "preview-assets.png"
            preview_assets.save(preview_assets_path)
            print(f"预览：{preview_assets_path}")

    if not args.no_video:
        print("\n[视频] 渲染 intro.mp4 ...")
        if not generate_video(painter):
            # 图片与 SQL 已生成时不应阻塞构建；视频可用 --video-only 在装好 ffmpeg 后补跑
            print("警告：未找到 ffmpeg，已跳过 intro.mp4；把静态版解压到 scripts/.tools/ 后"
                  "执行 python scripts/generate_pixel_assets.py --video-only 即可补生成。",
                  file=sys.stderr)
        video = PUBLIC_VIDEOS / "intro.mp4"
        if video.exists():
            print(f"  {video.relative_to(ROOT)}  {human_size(video.stat().st_size)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

