#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成共同活动验收所需的媒体素材（WAV / TXT-MD / JPEG / PNG / 超大文件）。

用法：python scripts/acceptance/make_assets.py <输出目录>
输出文件：
  12s.wav           12 秒单声道 WAV（可被浏览器与后端解析，用于听歌全流程）
  200ms.wav         0.2 秒 WAV（用于批量上传限额测试）
  book.md           两章 Markdown
  book.txt          UTF-8 TXT（无章节标题 → 2000 字回退）
  room.jpg          320×240 JPEG（房间截图视觉验收）
  photo.png         640×480 PNG（私有相册验收）
  oversized.bin     31MB 文件（超大上传拒绝；扩展名 .mp3 由脚本改名）
"""
import math
import os
import struct
import sys
import wave
from pathlib import Path

from PIL import Image

out = Path(sys.argv[1] if len(sys.argv) > 1 else ".test-tmp/acceptance-assets").resolve()
out.mkdir(parents=True, exist_ok=True)


def wav(name: str, seconds: float, rate: int = 8000) -> None:
    path = out / name
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(rate)
        handle.writeframes(b"".join(
            struct.pack("<h", int(2400 * math.sin(2 * math.pi * 440 * i / rate)))
            for i in range(int(rate * seconds))))


wav("12s.wav", 12)
wav("30s.wav", 30)
wav("200ms.wav", 0.2)

(out / "book.md").write_text(
    "# 第一章 窗边\n\n窗边坐着一只小鲸。\n它等一封迟到的信。\n\n"
    "# 第二章 信件\n\n信终于来了。\n她把信读了三遍。\n", encoding="utf-8")

(out / "book.txt").write_text("没有章节标题的纯文本。\n" + "小鲸把房间收拾得很整齐。\n" * 120, encoding="utf-8")

Image.new("RGB", (320, 240), (34, 40, 58)).save(out / "room.jpg", "JPEG", quality=72)
Image.new("RGB", (64, 48), (120, 160, 200)).save(out / "photo.png", "PNG")

(out / "oversized.mp3").write_bytes(b"\x00" * (31 * 1024 * 1024))

for name in sorted(os.listdir(out)):
    print(name, (out / name).stat().st_size)
