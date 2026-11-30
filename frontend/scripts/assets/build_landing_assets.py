#!/usr/bin/env python
"""首页升级素材构建脚本（计划 Task 8，Pillow，可复跑）。

产物（全部落在 frontend/public/ 下，不新增运行时依赖）：
1. `images/showcase/{window-room,night-lamp,moonlight}.png`
   - 输入：`.test-tmp/showcase/post-{1,2,3}.png`（由 `tests/capture-landing-shots.mjs`
     用 Playwright 从 dev 5173 的真实公开帖子封面抓取）
   - 处理：等比缩放到宽 640（源图 800×600 为整数倍缩放，用 NEAREST 保持像素硬边）
     → 中位切分量化（无抖动）→ 自适应色数直到 ≤60KB
2. `images/pet/humanoid-wave.png`
   - 输入：`pet/humanoid.png` + `pet/humanoid.json` 的 wave clip
   - 按 `rows[0]`（down 行）与 `clips[name=wave]` 计算：frameWidth=64、frameHeight=96、
     from=24、count=3 → 裁出 192×96，量化后 ≤8KB
   - 禁止页面直接引用 608KB 的 humanoid.png（首页预算）

用法（在 frontend 目录或任意目录均可）：
```bash
python frontend/scripts/assets/build_landing_assets.py
python frontend/scripts/assets/build_landing_assets.py --check   # 只校验不重写

# 受限/CI 环境可把输入输出重定向到暂存目录（默认写 public/）：
python frontend/scripts/assets/build_landing_assets.py \
  --src-dir ../.landing-tmp/showcase \
  --showcase-out ../.landing-tmp/public/images/showcase \
  --pet-out ../.landing-tmp/public/images/pet
```

退出码非 0 表示某张图片超出预算或输入缺失；所有断言结果都会打印。
"""

from __future__ import annotations

import argparse
import io
import json
import sys
from pathlib import Path

from PIL import Image

FRONTEND_ROOT = Path(__file__).resolve().parents[2]
SHOWCASE_SRC = FRONTEND_ROOT / ".test-tmp" / "showcase"
SHOWCASE_OUT = FRONTEND_ROOT / "public" / "images" / "showcase"
PET_OUT = FRONTEND_ROOT / "public" / "images" / "pet"
HUMANOID_SHEET = FRONTEND_ROOT / "public" / "pet" / "humanoid.png"
HUMANOID_META = FRONTEND_ROOT / "public" / "pet" / "humanoid.json"

SHOWCASE_TARGET_WIDTH = 640
SHOWCASE_LIMIT = 60 * 1024
WAVE_LIMIT = 8 * 1024

# 源文件名 → 产物名（与 LandingShowcase 的 items[].image 对应）
SHOWCASE_MAP = [
    ("post-1.png", "window-room.png"),
    ("post-2.png", "night-lamp.png"),
    ("post-3.png", "moonlight.png"),
]

# 量化色数阶梯：从高到低尝试，取第一个满足体积预算的档位
SHOWCASE_COLOR_STEPS = (192, 160, 128, 96, 64, 48, 32)
WAVE_COLOR_STEPS = (96, 80, 64, 48, 40, 32, 24, 16)


def encode_png(image: Image.Image) -> bytes:
    """编码为优化的 PNG（不写文件，便于先试探体积）。"""
    buffer = io.BytesIO()
    if image.mode == "P":
        image.save(buffer, format="PNG", optimize=True)
    else:
        image.save(buffer, format="PNG", optimize=True)
    return buffer.getvalue()


def fit_showcase(image: Image.Image) -> tuple[Image.Image, int]:
    """缩放到目标宽度；整数倍缩放用 NEAREST 保留像素硬边，否则 LANCZOS。"""
    image = image.convert("RGB")
    width, height = image.size
    target_height = round(height * SHOWCASE_TARGET_WIDTH / width)
    ratio = width / SHOWCASE_TARGET_WIDTH
    resample = Image.NEAREST if abs(ratio - round(ratio)) < 1e-6 else Image.LANCZOS
    resized = image.resize((SHOWCASE_TARGET_WIDTH, target_height), resample)
    for colors in SHOWCASE_COLOR_STEPS:
        quantized = resized.quantize(colors=colors, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
        data = encode_png(quantized)
        if len(data) <= SHOWCASE_LIMIT:
            return quantized, len(data)
    raise SystemExit(f"无法压缩到 {SHOWCASE_LIMIT}B 以内：{SHOWCASE_SRC}")


def wave_clip_meta() -> tuple[int, int, int, int, int]:
    """从 humanoid.json 计算 wave clip 的裁切参数：frameW、frameH、x、y、frames。"""
    meta = json.loads(HUMANOID_META.read_text(encoding="utf-8"))
    frame_w = int(meta["frameWidth"])
    frame_h = int(meta["frameHeight"])
    rows = meta["rows"]
    down_index = next(i for i, row in enumerate(rows) if row["direction"] == "down")
    clip = next(c for c in rows[down_index]["clips"] if c["name"] == "wave")
    from_frame = int(clip["from"])
    frames = int(clip["count"])
    x = from_frame * frame_w
    y = down_index * frame_h
    return frame_w, frame_h, x, y, frames


def build_wave(check_only: bool, pet_out: Path) -> tuple[Path, int, int, int]:
    frame_w, frame_h, x, y, frames = wave_clip_meta()
    sheet = Image.open(HUMANOID_SHEET).convert("RGBA")
    expected_w = frame_w * frames
    box = (x, y, x + expected_w, y + frame_h)
    assert box[2] <= sheet.width and box[3] <= sheet.height, f"wave 裁切越界：{box} vs {sheet.size}"
    crop = sheet.crop(box)
    chosen: bytes | None = None
    best: tuple[Image.Image, int] | None = None
    for colors in WAVE_COLOR_STEPS:
        quantized = crop.quantize(colors=colors, method=Image.Quantize.FASTOCTREE)
        data = encode_png(quantized)
        if len(data) <= WAVE_LIMIT:
            chosen = data
            best = (quantized, len(data))
            break
    if best is None or chosen is None:
        raise SystemExit(f"humanoid-wave 无法压缩到 {WAVE_LIMIT}B 以内")
    out_path = pet_out / "humanoid-wave.png"
    if not check_only:
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_bytes(chosen)
    return out_path, len(chosen), expected_w, frame_h


def build_showcase(check_only: bool, src_dir: Path, out_dir: Path) -> list[tuple[Path, int]]:
    results: list[tuple[Path, int]] = []
    for src_name, out_name in SHOWCASE_MAP:
        src_path = src_dir / src_name
        if not src_path.exists():
            raise SystemExit(
                f"缺少输入素材：{src_path}\n"
                "请先运行 `node frontend/tests/capture-landing-shots.mjs` 抓取帖子封面。"
            )
        image = Image.open(src_path)
        quantized, size = fit_showcase(image)
        out_path = out_dir / out_name
        if not check_only:
            out_path.parent.mkdir(parents=True, exist_ok=True)
            out_path.write_bytes(encode_png(quantized))
        results.append((out_path, size))
    return results


def display_path(path: Path) -> str:
    """报告用：能相对 frontend 就相对，否则给绝对路径（暂存目录场景）。"""
    try:
        return str(path.relative_to(FRONTEND_ROOT))
    except ValueError:
        return str(path)


def main() -> int:
    parser = argparse.ArgumentParser(description="构建首页升级素材（showcase 图 + 挥手精灵）")
    parser.add_argument("--check", action="store_true", help="只校验现有产物/输入，不重写文件")
    parser.add_argument(
        "--src-dir",
        type=Path,
        default=SHOWCASE_SRC,
        help="showcase 源图目录（默认 frontend/.test-tmp/showcase）",
    )
    parser.add_argument(
        "--showcase-out",
        type=Path,
        default=SHOWCASE_OUT,
        help="showcase 产物目录（默认 frontend/public/images/showcase）",
    )
    parser.add_argument(
        "--pet-out",
        type=Path,
        default=PET_OUT,
        help="挥手精灵产物目录（默认 frontend/public/images/pet）",
    )
    args = parser.parse_args()

    failures: list[str] = []
    print("== showcase 图（目标宽 640、单张 ≤60KB）==")
    try:
        showcase = build_showcase(args.check, args.src_dir, args.showcase_out)
        for path, size in showcase:
            ok = size <= SHOWCASE_LIMIT
            print(f"  {'OK ' if ok else 'FAIL'} {display_path(path)}  {size}B")
            if not ok:
                failures.append(f"{path.name} 超过 60KB（{size}B）")
    except SystemExit as error:
        failures.append(str(error))

    print("== 挥手精灵（192×96、≤8KB）==")
    try:
        path, size, width, height = build_wave(args.check, args.pet_out)
        ok = size <= WAVE_LIMIT
        print(f"  {'OK ' if ok else 'FAIL'} {display_path(path)}  {size}B ({width}×{height})")
        if not ok:
            failures.append(f"humanoid-wave.png 超过 8KB（{size}B）")
    except SystemExit as error:
        failures.append(str(error))

    if failures:
        print("\n构建失败：")
        for failure in failures:
            print("  -", failure)
        return 1
    print(f"\n构建成功：{len(SHOWCASE_MAP)} 张 showcase 图 + 1 张挥手精灵；体积断言全部通过。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
