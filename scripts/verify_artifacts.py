#!/usr/bin/env python3
"""校验生产 JAR 的 SPA、场景资源、配乐和数据库迁移。"""
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAR = Path(sys.argv[1]).resolve() if len(sys.argv)>1 else ROOT / "backend" / "target" / "pixroom.jar"

REQUIRED = [
    "BOOT-INF/classes/static/index.html",
    "BOOT-INF/classes/static/fonts/fusion-pixel-12px-proportional-zh_hans.woff2",
    "BOOT-INF/classes/static/images/logo.png",
    "BOOT-INF/classes/static/sprites/pet-whale.png",
    "BOOT-INF/classes/static/workshop/吊灯.png",
    "BOOT-INF/classes/static/scene/home/static-night.png",
    "BOOT-INF/classes/static/seed/room-cover.png",
    "BOOT-INF/classes/db/migration/V1__init.sql",
    "BOOT-INF/classes/db/migration/V2__seed_catalog.sql",
    "BOOT-INF/classes/db/migration/V3__seed_demo_content.sql",
    "BOOT-INF/classes/db/migration/V20__pet_form_and_persona.sql",
    "BOOT-INF/classes/db/migration/V21__workshop_templates.sql",
    "BOOT-INF/classes/db/migration/V28__pet_memory_lifecycle.sql",
    "BOOT-INF/classes/db/migration/V29__account_recovery.sql",
    "BOOT-INF/classes/db/migration/V30__starter_home.sql",
    "BOOT-INF/classes/static/pet/humanoid.png",
    "BOOT-INF/classes/static/pet/humanoid.json",
    "BOOT-INF/classes/static/pet/humanoid-portrait.png",
    "BOOT-INF/classes/static/pet/whale.png",
    "BOOT-INF/classes/static/pet/whale.json",
    "BOOT-INF/classes/static/pet/whale-portrait.png",
    "BOOT-INF/classes/static/pet/whale-avatar.png",
    "BOOT-INF/classes/static/scene/home/static-day.png",
    "BOOT-INF/classes/static/scene/garden/static-day.png",
    "BOOT-INF/classes/static/scene/beach/static-day.png",
    "BOOT-INF/classes/static/audio/room/chill-lofi.ogg",
    "BOOT-INF/classes/static/audio/room/hot-springs-town.ogg",
    "BOOT-INF/classes/static/audio/room/heavenly-loop.ogg",
    "BOOT-INF/classes/static/audio/room/CREDITS.md",
]


def main() -> int:
    if not JAR.exists():
        print(f"FAIL: 找不到 {JAR}，请先执行 mvn -f backend/pom.xml clean verify")
        return 1
    with zipfile.ZipFile(JAR) as jar:
        names = set(jar.namelist())
        if any(name.startswith("BOOT-INF/classes/application-local.") for name in names):
            print("FAIL: JAR 包含本机配置 application-local，请移出资源目录后重新构建")
            return 1
        missing = [item for item in REQUIRED if item not in names]
        assets = [n for n in names if n.startswith("BOOT-INF/classes/static/assets/") and n.endswith(".js")]
        if not assets:
            missing.append("BOOT-INF/classes/static/assets/*.js")
        # 首页介绍已改为纯 CSS/DOM 实时演示（无视频、无旧截图），这里顺带守住这条边界
        legacy = [n for n in names if n.startswith("BOOT-INF/classes/static/videos/")]
        if legacy:
            print(f"FAIL: JAR 里还有遗留视频资源：{', '.join(legacy)}")
            return 1
    if missing:
        print("FAIL: JAR 缺少以下资源：")
        for item in missing:
            print("  -", item)
        return 1
    print(f"PASS: JAR {JAR.name}（{JAR.stat().st_size / 1024 / 1024:.1f} MiB）包含 SPA、场景资源、配乐及 V28–V30 迁移")
    return 0


if __name__ == "__main__":
    sys.exit(main())
