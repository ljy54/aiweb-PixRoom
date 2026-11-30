"""Pack revision C key poses into a 64x96 atlas with the existing clip timing."""
from pathlib import Path
import json
from shutil import copyfile
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[4]
ART = ROOT / 'docs/assets/2026-11-06-m4-humanoid/revision-c'
CLIPS = json.loads((ART.parent / 'selected-a/atlas-spec.json').read_text('utf8'))['clips']
SIZE = (64, 96)
FOOT = 90
# (key pose index, vertical breathing offset in pixels, leaning angle)
MOTION = {
    'idle': [(0,0,0), (0,-1,0), (0,-2,0), (0,-1,0)],
    'walk': [(1,0,0), (1,-1,0), (0,-2,0), (2,0,0), (2,-1,0), (0,-2,0)],
    'sit': [(3,-2,0), (3,0,0)],
    'swing': [(4,-1,-4), (4,1,4)],
    'swim': [(5,-1,-2), (5,0,0), (5,1,2), (5,0,0)],
    'look_up': [(0,0,0), (6,0,0)],
    'talk': [(0,0,0), (8,0,0)],
    'sleep': [(7,0,0), (7,-1,0)],
    'wave': [(0,0,0), (8,-1,-2), (8,0,1)],
}

def load_poses(direction):
    image = Image.open(ART / f'poses-{direction}.png').convert('RGBA')
    poses = []
    for i in range(9):
        x, y = i % 3, i // 3
        cell = image.crop((round(x*image.width/3), round(y*image.height/3),
                           round((x+1)*image.width/3), round((y+1)*image.height/3)))
        mask = cell.getchannel('A').point(lambda a: 255 if a > 128 else 0)
        poses.append(cell.crop(mask.getbbox()))
    return poses

def sprite(pose, scale, dy, angle):
    # Keep the head at the same scale across poses; contain the horizontal
    # sleeping silhouette and water ripple within the atlas cell.
    ratio = min(scale, 60/pose.width, 87/pose.height)
    im = pose.resize((round(pose.width*ratio), round(pose.height*ratio)+dy), Image.Resampling.LANCZOS)
    if angle:
        im = im.rotate(angle, Image.Resampling.BICUBIC, expand=True)
    frame = Image.new('RGBA', SIZE)
    frame.alpha_composite(im, ((64-im.width)//2, FOOT-im.height))
    return frame

def build():
    rows = []
    atlas = Image.new('RGBA', (27*64, 3*96))
    for row, direction in enumerate(('down','up','side')):
        poses = load_poses(direction)
        scale = 86/poses[0].height
        clips, start = [], 0
        review = Image.new('RGB', (6*128+96, 9*192), '#29394a')
        draw = ImageDraw.Draw(review)
        for index, clip in enumerate(CLIPS):
            name = clip['name']
            assert clip['frames'] == len(MOTION[name])
            clips.append(dict(name=name, **{'from': start}, count=clip['frames'], loop=clip['loop']))
            draw.text((8,index*192+85), name, fill='white')
            for f, (key, dy, angle) in enumerate(MOTION[name]):
                frame = sprite(poses[key], scale, dy, angle)
                atlas.alpha_composite(frame, ((start+f)*64, row*96))
                zoom = frame.resize((128,192), Image.Resampling.NEAREST)
                review.paste(zoom, (96+128*f,index*192), zoom)
            start += len(MOTION[name])
        review.save(ART / f'frames-{direction}.png')
        rows.append(dict(direction=direction, clips=clips))
    atlas.save(ART/'humanoid.png', optimize=True)
    meta = dict(frameWidth=64, frameHeight=96, anchor=dict(x=32,y=90), fps=10, rows=rows)
    (ART/'humanoid.json').write_text(json.dumps(meta,indent=2)+'\n','utf8')

    # C artwork approved for the live game. All published assets derive from
    # versioned source sheets; the portrait/face use the approved front view.
    public = ROOT / 'frontend/public/pet'
    for filename in ('humanoid.png','humanoid.json'):
        copyfile(ART/filename, public/filename)
    turn = Image.open(ART/'turnaround.png').convert('RGBA')
    front = turn.crop((72,58,602,825))
    front.thumbnail((244,372),Image.Resampling.LANCZOS)
    portrait = Image.new('RGBA',(256,384))
    portrait.alpha_composite(front,((256-front.width)//2,378-front.height))
    portrait.save(public/'humanoid-portrait.png')
    turn.crop((110,103,489,482)).resize((48,48),Image.Resampling.LANCZOS).save(public/'avatar-human.png')

if __name__ == '__main__':
    build()
