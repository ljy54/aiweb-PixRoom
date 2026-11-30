"""Deterministic direction-A atlas. Every pose is derived from the approved rig.

Run: python frontend/scripts/assets/pet/humanoid_generate.py
No image synthesis or external assets. Idle frame zero matches the baseline exactly.
"""
from pathlib import Path
import json
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[4]
BASE = ROOT / 'docs/assets/2026-11-06-m4-humanoid/selected-a'
REVIEW = BASE.parent / 'revision-b'
OUT = REVIEW
OUT.mkdir(parents=True, exist_ok=True)
spec = json.loads((BASE / 'atlas-spec.json').read_text(encoding='utf-8'))
count = sum(c['frames'] for c in spec['clips'])
sheet = Image.new('RGBA', (32 * count, 48 * 3))

def pose(base, clip, frame):
    im = base.copy()
    # Separate legs and upper-body regions so each animation retains the same face/outfit.
    if clip == 'walk':
        im = Image.new('RGBA', (32,48))
        im.alpha_composite(base.crop((0,0,32,36)), (0, frame % 2))
        for box, dx in [((7,36,16,46), (-1,0,1,1,0,-1)[frame]), ((16,36,25,46), (1,0,-1,-1,0,1)[frame])]:
            im.alpha_composite(base.crop(box), (box[0]+dx,box[1]))
    elif clip in ('sit','swing'):
        im = Image.new('RGBA',(32,48))
        im.alpha_composite(base.crop((0,0,32,35)),(0,4))
        im.alpha_composite(base.crop((7,37,25,44)),(8 if frame else 6,37))
    elif clip == 'swim':
        # Kneeling at the shoreline: retain the jacket and face, fold the legs,
        # extend the sleeve and let the fingertips meet a travelling ripple.
        im = Image.new('RGBA', (32,48))
        im.alpha_composite(base.crop((0,0,32,35)), (-2,4))
        d = ImageDraw.Draw(im)
        ink, cuff, skin = '#29334B', '#BADDE7', '#FFE2CC'
        d.rounded_rectangle((8,37,20,43), radius=3, fill=ink)
        d.rectangle((10,38,18,40), fill='#839BB4')
        tip = (26, 40 + frame % 2)
        d.line([(18,30),(22,35),tip], fill=ink, width=5)
        d.line([(18,30),(22,35)], fill=cuff, width=3)
        d.line([(23,36),tip], fill=skin, width=2)
        d.line((22-frame,44,29+frame%2,44), fill='#A9D9FF')
        d.point((28,39-frame%2), fill='#E0F6FF')
    elif clip == 'sleep':
        # A curled sleeping silhouette with a pillow and scalloped shell quilt.
        im = Image.new('RGBA', (32,48))
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((0,34,20,44), radius=4, fill='#97ABB9', outline='#36435B')
        im.alpha_composite(base.crop((1,2,25,22)), (-1,22))
        d.line((12,35,15,36,17,35), fill='#394255')
        d.pieslice((11,28+frame%2,32,54),180,360,fill='#80B6BA',outline='#344457')
        d.line((12,41,30,41),fill='#D2E8DA',width=2)
        d.line((23,22-frame,27,22-frame,23,26-frame,27,26-frame), fill='#D6E8FA')
    elif clip == 'wave':
        d = ImageDraw.Draw(im)
        wrist = (28-frame%2,19-frame)
        elbow = (27,29)
        d.line([(21,28),elbow,wrist],fill='#30384D',width=5)
        d.line([(21,28),elbow,(27,25)],fill='#A8C8D9',width=3)
        d.line([(27,24),wrist],fill='#FFE2CC',width=2)
        d.rounded_rectangle((wrist[0]-2,wrist[1]-3,wrist[0]+1,wrist[1]),radius=1,fill='#FFE2CC',outline='#635363')
    elif clip == 'look_up':
        head = base.crop((0,0,32,21))
        im.paste((0,0,0,0),(0,0,32,21))
        im.alpha_composite(head,(1,-1-frame%2))
        d = ImageDraw.Draw(im)
        d.line((26,7,28,5),fill='#D2E8EA')
        d.point((29,3),fill='#FFF4CF')
    elif clip == 'talk' and frame:
        ImageDraw.Draw(im).rectangle((15,23,16,24),fill='#C06A72')
    elif clip == 'idle' and frame in (1,3):
        # Hair/tail micro-motion, anchored feet and stable silhouette.
        tail=base.crop((24,28,32,38));im.paste((0,0,0,0),(24,28,32,38));im.alpha_composite(tail,(24,27))
    return im

rows=[]
for row,(direction,file) in enumerate([('down','front.png'),('up','back.png'),('side','side.png')]):
    base=Image.open(BASE/file).convert('RGBA'); start=0; clips=[]
    for clip in spec['clips']:
        clips.append({'name':clip['name'],'from':start,'count':clip['frames'],'loop':clip['loop']})
        for f in range(clip['frames']): sheet.alpha_composite(pose(base,clip['name'],f),((start+f)*32,row*48))
        start+=clip['frames']
    rows.append({'direction':direction,'clips':clips})
sheet.save(OUT/'humanoid.png')
(OUT/'humanoid.json').write_text(json.dumps({'frameWidth':32,'frameHeight':48,'anchor':spec['anchor'],'fps':10,'rows':rows},ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
REVIEW.mkdir(parents=True, exist_ok=True)
review = Image.new('RGB', (6*96+126, 9*154), '#283343')
for direction_index, row in enumerate(rows):
    page = review.copy()
    labels = ImageDraw.Draw(page)
    for index, clip in enumerate(row['clips']):
        y = index * 154
        labels.text((8,y+60), row['direction']+' / '+clip['name'], fill='white')
        for f in range(clip['count']):
            x = (clip['from']+f)*32
            sprite = sheet.crop((x,direction_index*48,x+32,direction_index*48+48)).resize((96,144),Image.Resampling.NEAREST)
            page.paste(sprite,(126+96*f,y),sprite)
    page.save(REVIEW / (row['direction']+'.png'))
print(f'Generated {count*3} frames in {OUT}')
