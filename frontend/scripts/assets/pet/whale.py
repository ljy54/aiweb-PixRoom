"""Draw and pack 小鲸's three pixel views, using the humanoid clip timing."""

import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageOps

PUBLIC = Path(__file__).resolve().parents[3] / 'public/pet'
CELL = 32
FOOT = 30
INK, DARK, SHADE, BLUE, LIGHT, GLINT = (
    '#24283f', '#384674', '#50689e', '#6e8fc6', '#95b7e0', '#c0dbf0',
)
BELLY, PEARL, WHITE, BLUSH = '#afbed8', '#e2e8f1', '#fbf4eb', '#e4a8b6'


def profile(draw, tail, fin):
    draw.polygon([(9, 21), (5, 20), (2, 17 + tail), (1, 14 + tail),
                  (4, 14 + tail), (7, 16 + tail), (9, 13 + tail), (11, 12 + tail),
                  (12, 13 + tail), (11, 17), (10, 21)], fill=SHADE, outline=INK)
    draw.line([(3, 15 + tail), (6, 17 + tail), (8, 17 + tail), (10, 14 + tail)], fill=LIGHT)
    draw.polygon([(12, 15), (12, 11), (14, 8), (15, 8), (15, 10), (18, 13)], fill=SHADE, outline=INK)
    draw.polygon([(7, 20), (9, 17), (13, 14), (17, 12), (23, 12), (27, 14),
                  (29, 17), (30, 21), (29, 25), (26, 28), (22, 29), (16, 29),
                  (12, 28), (9, 25)], fill=BLUE, outline=INK)
    draw.polygon([(8, 21), (13, 22), (18, 25), (28, 24), (27, 27),
                  (23, 28), (16, 28), (12, 27), (10, 25)], fill=SHADE)
    draw.polygon([(15, 24), (18, 23), (24, 23), (29, 21), (28, 25),
                  (26, 27), (22, 28), (17, 28), (14, 26)], fill=BELLY)
    draw.polygon([(16, 24), (23, 24), (28, 22), (27, 25), (24, 26), (18, 27), (16, 26)], fill=PEARL)
    draw.line([(12, 17), (16, 15), (20, 14), (24, 14), (26, 15)], fill=LIGHT, width=2)
    draw.line([(18, 15), (21, 14), (23, 14)], fill=GLINT)
    draw.point((16, 16), fill=GLINT)
    draw.line([(21, 26), (23, 25)], fill=WHITE)
    if fin:
        draw.polygon([(17, 22), (14, 21), (11, 18 - fin), (11, 17 - fin),
                      (13, 17 - fin), (17, 19), (19, 21)], fill=SHADE, outline=INK)
        draw.line([(12, 18 - fin), (14, 19), (16, 20)], fill=LIGHT)
    else:
        draw.polygon([(14, 21), (17, 21), (18, 23), (16, 26), (12, 28),
                      (11, 27), (12, 24)], fill=SHADE, outline=INK)
        draw.line([(13, 25), (15, 23)], fill=LIGHT)


def head_on(draw, tail, fin, rear):
    # Flukes sit behind the head in the front view and fan out towards the camera in the rear view.
    if not rear:
        draw.polygon([(14, 14), (11, 10 + tail), (9, 9 + tail), (9, 7 + tail),
                      (12, 7 + tail), (16, 9 + tail), (20, 6 + tail), (23, 6 + tail),
                      (23, 8 + tail), (19, 12 + tail), (18, 14)], fill=SHADE, outline=INK)
        draw.line([(10, 8 + tail), (13, 8 + tail), (16, 10 + tail), (21, 7 + tail)], fill=LIGHT)
    draw.polygon([(13, 13), (14, 9), (16, 8), (17, 9), (18, 13)], fill=BLUE, outline=INK)
    for mirrored in (False, True):
        lift = fin if mirrored else 0
        points = [(6, 19), (3, 22 - lift * 2), (2, 24 - lift * 3),
                  (3, 26 - lift * 3), (6, 26), (9, 23)]
        if mirrored:
            points = [(32 - x, y) for x, y in points]
        draw.polygon(points, fill=SHADE, outline=INK)
        draw.line(points[1:3], fill=LIGHT)

    draw.polygon([(11, 12), (20, 12), (25, 14), (27, 17), (28, 23), (26, 26),
                  (22, 29), (10, 29), (6, 27), (4, 24), (4, 19), (6, 15)], fill=BLUE, outline=INK)
    draw.polygon([(5, 20), (8, 24), (13, 25), (21, 25), (27, 21), (27, 24),
                  (25, 26), (22, 28), (10, 28), (7, 26), (5, 24)], fill=SHADE)
    draw.line([(7, 17), (10, 15), (13, 14), (19, 14), (23, 15)], fill=LIGHT, width=2)
    draw.line([(11, 15), (14, 14), (17, 14)], fill=GLINT)
    draw.point((9, 16), fill=GLINT)
    if rear:
        draw.polygon([(14, 21), (18, 21), (19, 24), (22, 23 + tail), (26, 23 + tail),
                      (25, 26 + tail), (22, 28 + tail), (18, 28), (16, 27),
                      (14, 28), (10, 28 + tail), (7, 26 + tail), (6, 23 + tail),
                      (10, 23 + tail), (13, 24)], fill=DARK, outline=INK)
        draw.line([(8, 24 + tail), (11, 25 + tail), (15, 25), (16, 24),
                   (17, 25), (21, 25 + tail), (24, 24 + tail)], fill=LIGHT)
    else:
        draw.polygon([(6, 23), (10, 24), (14, 23), (19, 23), (23, 24), (26, 23),
                      (25, 26), (22, 28), (10, 28), (7, 26)], fill=BELLY)
        draw.polygon([(8, 24), (12, 24), (15, 23), (18, 23), (21, 24), (24, 24),
                      (22, 26), (19, 27), (12, 27), (9, 26)], fill=PEARL)
        draw.line([(11, 26), (14, 27), (17, 27)], fill=WHITE)


def face(draw, side, expression):
    eyes = [24] if side else [10, 22]
    y = 17 if expression == 'look' else 18
    for x in eyes:
        if expression == 'sleep':
            draw.line([(x - 1, y + 2), (x, y + 3), (x + 2, y + 3), (x + 3, y + 2)], fill=INK)
        else:
            draw.rectangle((x - 1, y, x + 2, y + 4), fill=INK)
            draw.line([(x, y + 4), (x + 1, y + 4)], fill=BLUE)
            draw.point((x, y + 1), fill=WHITE)
            draw.point((x + 2, y + 2), fill=LIGHT)
    blush = [21] if side else [7, 25]
    for x in blush:
        draw.line((x - 1, 22, x + 1, 22), fill=BLUSH)
    x = 28 if side else 16
    if expression in ('talk', 'happy'):
        draw.polygon([(x - 2, 23), (x + 1, 23), (x, 25), (x - 1, 25)], fill=INK)
        draw.point((x - 1, 24), fill=BLUSH)
    elif expression != 'sleep':
        draw.line([(x - 2, 23), (x - 1, 24), (x, 24), (x + 1, 23)], fill=DARK)


def pose(direction, expression='idle', *, tail=0, fin=0, lift=0, squash=0, lean=0, ripple=0):
    frame = Image.new('RGBA', (CELL, CELL))
    draw = ImageDraw.Draw(frame)
    if direction == 'side':
        profile(draw, tail, fin)
    else:
        head_on(draw, tail, fin, rear=direction == 'up')
    if direction != 'up':
        face(draw, direction == 'side', expression)
    if squash:
        frame = frame.resize((CELL, CELL - squash), Image.Resampling.NEAREST)
    left = 0
    if lean:
        frame = frame.rotate(lean, Image.Resampling.NEAREST, expand=True)
        frame = frame.crop(frame.getbbox())
        frame.thumbnail((CELL - 2, CELL), Image.Resampling.NEAREST)
        left = (CELL - frame.width) // 2
    # Normalize the body baseline before applying the airborne animation offsets.
    bottom = frame.getbbox()[3]
    result = Image.new('RGBA', (CELL, CELL))
    result.alpha_composite(frame, (left, FOOT - bottom - lift))
    if ripple:
        water = ImageDraw.Draw(result)
        water.line((3 + ripple, 27, 9 + ripple, 27), fill=LIGHT)
        water.line((9 - ripple, 29, 24 + ripple, 29), fill=SHADE)
        water.line((23 - ripple, 30, 28 - ripple, 30), fill=GLINT)
    return result


# Ordered by the clip names in humanoid.json. Each tuple is authored per clip
# so the pectoral fins, flukes and expression can move independently of the body.
MOTION = {
    'idle': [{}, {'tail': -1, 'lift': 1}, {'tail': -1, 'lift': 2}, {'lift': 1}],
    'walk': [{'tail': 1}, {'tail': 0, 'lift': 1}, {'tail': -1, 'lift': 3},
             {'tail': -1, 'lift': 2}, {'fin': 1, 'lift': 1}, {'tail': 1, 'squash': 2}],
    'sit': [{'squash': 3}, {'squash': 4, 'tail': 1}],
    'swing': [{'lean': -8, 'squash': 2, 'lift': 1}, {'lean': 8, 'squash': 2}],
    'swim': [{'ripple': 1, 'tail': -1, 'lift': 2}, {'ripple': 2, 'lift': 1},
             {'ripple': 3, 'tail': 1, 'fin': 1, 'squash': 2}, {'ripple': 2, 'lift': 1}],
    'look_up': [{'expression': 'look', 'lean': 6}, {'expression': 'look', 'lean': 9, 'tail': 1}],
    'talk': [{'expression': 'talk', 'lift': 1}, {'expression': 'idle'}],
    'sleep': [{'expression': 'sleep', 'squash': 6, 'tail': 1},
              {'expression': 'sleep', 'squash': 5, 'tail': 1}],
    'wave': [{'expression': 'happy', 'fin': 1}, {'expression': 'happy', 'fin': 2, 'lift': 2},
             {'expression': 'happy', 'fin': 1, 'lift': 1}],
}


def build():
    human = json.loads((PUBLIC / 'humanoid.json').read_text(encoding='utf8'))
    rows = human['rows']
    columns = max(clip['from'] + clip['count'] for row in rows for clip in row['clips'])
    sheet = Image.new('RGBA', (columns * CELL, len(rows) * CELL))
    for row_index, row in enumerate(rows):
        for clip in row['clips']:
            frames = MOTION[clip['name']]
            assert len(frames) == clip['count']
            for index, motion in enumerate(frames):
                frame = pose(row['direction'], **motion)
                sheet.alpha_composite(frame, ((clip['from'] + index) * CELL, row_index * CELL))
    sheet.resize((sheet.width * 2, sheet.height * 2), Image.Resampling.NEAREST).save(PUBLIC / 'whale.png', optimize=True)
    atlas = dict(frameWidth=CELL * 2, frameHeight=CELL * 2, anchor=dict(x=CELL, y=FOOT * 2), fps=human['fps'], rows=rows)
    (PUBLIC / 'whale.json').write_text(json.dumps(atlas, indent=2) + '\n', encoding='utf8')

    portrait = pose('side', 'happy')
    art = portrait.crop(portrait.getbbox())
    art = art.resize((art.width * 8, art.height * 8), Image.Resampling.NEAREST)
    card = Image.new('RGBA', (256, 256))
    card.alpha_composite(art, ((card.width - art.width) // 2, (card.height - art.height) // 2))
    card.save(PUBLIC / 'whale-portrait.png', optimize=True)
    avatar = pose('down')
    ImageOps.pad(avatar.crop(avatar.getbbox()), (48, 48), Image.Resampling.NEAREST).save(PUBLIC / 'whale-avatar.png', optimize=True)


if __name__ == '__main__':
    build()
