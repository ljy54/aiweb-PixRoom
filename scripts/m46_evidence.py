"""Build traceable evidence from source captures; run from the project root."""
from pathlib import Path
import hashlib
import json
import shutil
from PIL import Image, ImageOps, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
REPORTS = ROOT / 'frontend/screenshots/m46'
def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def write_json(path, data):
    # ASCII JSON escapes retain Unicode paths across Windows console code pages.
    path.write_text(json.dumps(data, ensure_ascii=True, indent=2) + '\n', encoding='utf-8')

def build():
    names = ['humanoid-touch_water', 'humanoid-sleep', 'humanoid-sit_swing',
             'humanoid-walk-390', 'humanoid-talk-390', 'humanoid-wave-390']
    sheet = Image.new('RGB', (960, 532), '#293747')
    draw = ImageDraw.Draw(sheet)
    draw.text((8, 7), 'CONTACT SHEET / derived from individual captures; see review-c-stages.sources.json', fill='white')
    sources = []
    for index, name in enumerate(names):
        source = REPORTS / (name + '.png')
        with Image.open(source) as image:
            thumb = ImageOps.contain(image.convert('RGB'), (316, 220))
            x, y = index % 3 * 320, 28 + index // 3 * 252
            sheet.paste(thumb, (x,y))
            draw.text((x+6,y+222),name.replace('humanoid-',''),fill='white')
            sources.append(dict(file=source.relative_to(ROOT).as_posix(),sha256=digest(source),
                                originalSize=list(image.size),panel=[x,y,thumb.width,thumb.height]))
    target = REPORTS/'review-c-stages.png'
    sheet.save(target)
    write_json(REPORTS/'review-c-stages.sources.json',dict(
        kind='contact-sheet',generator='python scripts/m46_evidence.py',
        operation='contain 316x220, no cropping, row-major composition',
        outputSha256=digest(target),sources=sources))
    path = REPORTS/'asset-reproducibility.json'
    evidence = json.loads(path.read_text(encoding='utf-8'))
    assets = sorted((ROOT/'frontend/public/workshop').glob('*.png'))
    for field in ('sha256','legacyBatchSha256'):
        entries = evidence[field]
        workshop = {name:hash_value for name,hash_value in entries.items() if name.startswith('frontend/public/workshop/')}
        for name in workshop: del entries[name]
        # Match by content, independently of any prior filename encoding.
        for asset in assets:
            value = digest(asset)
            if value not in workshop.values(): raise ValueError('Unknown workshop asset digest')
            entries[asset.relative_to(ROOT).as_posix()] = value
    for name in list(evidence['sha256']):
        evidence['sha256'][name] = digest(ROOT/name)
    evidence['sha256']['backend/src/main/resources/db/migration/V22__template_part_color_slots.sql'] = digest(ROOT/'backend/src/main/resources/db/migration/V22__template_part_color_slots.sql')
    migration='backend/src/main/resources/db/migration/V23__multipart_furniture_templates.sql'
    evidence['sha256'][migration] = digest(ROOT/migration)
    evidence['filenameEncoding']='UTF-8 JSON with Unicode escapes; workshop paths rebuilt from disk and matched by SHA-256'
    write_json(path,evidence)
    archive = ROOT/'frontend/screenshots/m46-review-final'
    archive.mkdir(parents=True,exist_ok=True)
    for source in sources:
        src = ROOT/source['file']
        dst = archive/src.name
        shutil.copyfile(src,dst)
        source['file'] = dst.relative_to(ROOT).as_posix()
    shutil.copyfile(target,archive/target.name)
    write_json(archive/'review-c-stages.sources.json',dict(
        kind='contact-sheet',generator='python scripts/m46_evidence.py',
        operation='contain 316x220, no cropping, row-major composition',
        outputSha256=digest(target),sources=sources))
    shutil.copyfile(path,archive/path.name)
    print('Evidence contact sheet and Unicode filename hashes verified')

if __name__ == '__main__':
    build()
