"""Build the static GitHub Pages showcase from the current PixRoom assets."""

from pathlib import Path
from shutil import copy2


ROOT = Path(__file__).resolve().parents[1]
PUBLIC = ROOT / "frontend" / "public"
SHOWCASE = ROOT / "showcase"
OUTPUT = ROOT / "dist" / "aiweb-PixRoom"


def main():
    files = [(SHOWCASE / name, name) for name in ("index.html", "showcase.css", "showcase.js")]
    files.extend([
        (PUBLIC / "images/logo.png", "assets/logo.png"),
        (PUBLIC / "fonts/fusion-pixel-12px-proportional-zh_hans.woff2",
         "assets/fonts/fusion-pixel-12px-proportional-zh_hans.woff2"),
        (PUBLIC / "fonts/OFL.txt", "assets/fonts/OFL.txt"),
    ])
    for form in ("humanoid", "whale"):
        files.append((PUBLIC / f"pet/{form}.png", f"assets/pet/{form}.png"))
    for world in ("home", "garden", "beach"):
        for phase in ("day", "dusk", "night", "rain"):
            image = f"{world}/static-{phase}.png"
            files.append((PUBLIC / f"scene/{image}", f"assets/scenes/{image}"))
    for name in ("pixroom-home.png", "pixroom-demo.png"):
        files.append((ROOT / "docs/assets/showcase" / name, f"assets/screens/{name}"))

    for source, name in files:
        destination = OUTPUT / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        copy2(source, destination)
    (OUTPUT / ".nojekyll").touch()
    print(f"Built {len(files)} showcase files in {OUTPUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
