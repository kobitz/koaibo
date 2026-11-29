#!/usr/bin/env python3
"""Build Koaibo v18: a calm, gently rocking sitting idle.

Preserves the entire v17 pack and replaces only the Sit action's poses.
"""

from __future__ import annotations

import io
import json
import re
import zipfile
from pathlib import Path

from lxml import etree
from PIL import Image, ImageDraw, ImageFont


HERE = Path(__file__).resolve().parent
SOURCE = HERE / 'Koaibo_v17_Extra_Split_Frame.zip'
OUTPUT = HERE / 'Koaibo_v18_Chill_Sitting.zip'
STORYBOARD = HERE / 'Koaibo_v18_Sit_Sway_Preview.png'
GIF = HERE / 'Koaibo_v18_Sit_Sway.gif'
CONTACT = HERE / 'Koaibo_v18_Contact_Sheet.png'
URI = 'http://www.group-finity.com/Mascot'
NS = {'m': URI}

# Rotate only the dedicated relaxed sitting art.  124 is the calm base;
# left and right variants are a few degrees off vertical, not exaggerated
# side-on poses.  All preserve a bottom-center (64,128) contact point.
ANGLES = {124: 0, 125: 2, 126: 4, 127: 6,
          128: -2, 129: -4, 130: -6}

# Slow easing toward the extremes, settle/hold, and return through the same
# intermediate frames.  The first and last neutral poses join seamlessly.
SIT_CYCLE = [
    (124, 30),
    (125, 8), (126, 8), (127, 24), (126, 8), (125, 8),
    (124, 22),
    (128, 8), (129, 8), (130, 24), (129, 8), (128, 8),
    (124, 30),
]


def png_bytes(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format='PNG', optimize=True)
    return buffer.getvalue()


def find_action(root: etree._Element, name: str) -> etree._Element:
    actions = root.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS)
    assert len(actions) == 1, (name, len(actions))
    return actions[0]


def poses(action: etree._Element) -> list[etree._Element]:
    return action.xpath('./m:Animation/m:Pose', namespaces=NS)


def seated_base(original: Image.Image) -> Image.Image:
    """Give half-lidded shime3 a tiny blob-like resting squash."""
    original = original.convert('RGBA')
    assert original.size == (128, 128)
    bbox = original.getbbox()
    assert bbox
    body = original.crop(bbox)
    # A 3% width stretch and 4% vertical squash reads as 'resting' without
    # visibly shrinking the character or changing the face/ears.
    new_size = (round(body.width * 1.03), round(body.height * 0.96))
    body = body.resize(new_size, Image.Resampling.LANCZOS)
    result = Image.new('RGBA', (128, 128))
    result.alpha_composite(body, ((128 - body.width) // 2, 128 - body.height))
    return result


def rotated_sprite(base: Image.Image, angle: int) -> Image.Image:
    if angle == 0:
        return base.copy()
    # Oversized transparent working canvas means no side of the blob gets
    # clipped while it rocks around its bottom-center anchor.
    canvas = Image.new('RGBA', (192, 192))
    canvas.alpha_composite(base, (32, 32))
    turned = canvas.rotate(angle, resample=Image.Resampling.BICUBIC,
                           center=(96, 160), expand=False)
    bounds = turned.getbbox()
    assert bounds
    crop = turned.crop(bounds)
    assert crop.width <= 126 and crop.height <= 126, (angle, crop.size)
    out = Image.new('RGBA', (128, 128))
    out.alpha_composite(crop, ((128 - crop.width) // 2, 128 - crop.height))
    return out


def edit_actions(original: bytes) -> bytes:
    root = etree.fromstring(original)
    sit = find_action(root, 'Sit')
    assert sit.get('Type') == 'Stay' and sit.get('BorderType') == 'Floor'
    animation = sit.xpath('./m:Animation', namespaces=NS)[0]
    before = poses(sit)
    assert [(p.get('Image'), p.get('Duration')) for p in before] == [
        ('/shime31.png', '120'), ('/shime25.png', '24')]
    assert all(p.get('ImageAnchor') == '64,128' and p.get('Velocity') == '0,0'
               for p in before)
    for p in before:
        animation.remove(p)
    for image, ticks in SIT_CYCLE:
        etree.SubElement(animation, f'{{{URI}}}Pose', {
            'Image': f'/shime{image}.png',
            'ImageAnchor': '64,128',
            'Velocity': '0,0',
            'Duration': str(ticks),
        })
    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def validate(old_actions: bytes, actions: bytes,
             old_behaviors: bytes, behaviors: bytes,
             frames: dict[int, Image.Image]) -> None:
    old, new = etree.fromstring(old_actions), etree.fromstring(actions)
    assert old_behaviors == behaviors
    assert set(frames) == set(range(1, 131))
    assert all(im.mode == 'RGBA' and im.size == (128, 128) and im.getbbox()
               for im in frames.values())
    old_names = [a.get('Name') for a in old.xpath('//m:Action[@Name]', namespaces=NS)]
    new_names = [a.get('Name') for a in new.xpath('//m:Action[@Name]', namespaces=NS)]
    assert old_names == new_names
    for prior in old.xpath('//m:Action[@Name]', namespaces=NS):
        name = prior.get('Name')
        if name == 'Sit':
            continue
        assert etree.tostring(prior, method='c14n') == etree.tostring(
            find_action(new, name), method='c14n'), name
    old_sit, new_sit = find_action(old, 'Sit'), find_action(new, 'Sit')
    assert sorted(old_sit.attrib.items()) == sorted(new_sit.attrib.items())
    changed = poses(new_sit)
    assert [(int(re.search(r'\d+', p.get('Image')).group()), int(p.get('Duration')))
            for p in changed] == SIT_CYCLE
    assert all(p.get('ImageAnchor') == '64,128' and p.get('Velocity') == '0,0'
               for p in changed)
    refs = {p.get('Image') for p in new.xpath('//m:Pose', namespaces=NS)}
    assert refs <= {f'/shime{i}.png' for i in frames}
    for n in range(124, 131):
        box = frames[n].getbbox()
        assert box[0] >= 0 and box[2] <= 128 and box[3] == 128, (n, box)
    print('Validated 130 sprites, new Sit cycle, original anchors and unchanged behaviors,')
    print('all cloning/movement/wall/ceiling/drag/manual-jump actions unchanged')


def font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    try:
        return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', size)
    except OSError:
        return ImageFont.load_default()


def paste(sheet: Image.Image, sprite: Image.Image, x: int, y: int) -> None:
    sheet.paste(sprite, (x, y), sprite)


def storyboard(frames: dict[int, Image.Image]) -> None:
    sheet = Image.new('RGB', (1190, 247), (31, 40, 53))
    draw = ImageDraw.Draw(sheet)
    draw.text((20, 12), 'SIT — relaxed half-lidded Koaibo, slow left–right sway',
              font=font(20), fill=(230, 243, 251))
    draw.text((20, 37), 'Sway is a gentle 2° / 4° / 6° rock; the base stays anchored on the floor.',
              font=font(14), fill=(171, 194, 210))
    for col, (index, title) in enumerate([
        (127, 'LEFT 6°'), (126, 'LEFT 4°'), (125, 'LEFT 2°'),
        (124, 'NEUTRAL'), (128, 'RIGHT 2°'), (129, 'RIGHT 4°'), (130, 'RIGHT 6°')
    ]):
        x, y = 17 + col * 169, 63
        draw.rounded_rectangle((x, y, x + 152, y + 165), radius=12,
                               fill=(43, 58, 73), outline=(76, 95, 112), width=1)
        paste(sheet, frames[index], x + 12, y + 3)
        draw.text((x + 15, y + 131), title, font=font(12), fill=(223, 234, 242))
        draw.text((x + 15, y + 148), f'shime{index}', font=font(11), fill=(145, 220, 229))
    sheet.save(STORYBOARD)


def make_gif(frames: dict[int, Image.Image]) -> None:
    images: list[Image.Image] = []
    durations: list[int] = []
    for image, ticks in SIT_CYCLE:
        back = Image.new('RGBA', (384, 384), (32, 40, 54, 255))
        large = frames[image].resize((384, 384), Image.Resampling.NEAREST)
        back.alpha_composite(large, (0, 0))
        images.append(back.convert('RGB'))
        # GIF timing is illustrative, scaled from Shimeji's relative ticks.
        durations.append(ticks * 35)
    images[0].save(GIF, 'GIF', save_all=True, append_images=images[1:],
                   duration=durations, loop=0, optimize=True, disposal=2)


def make_contact(frames: dict[int, Image.Image]) -> None:
    cols, cw, ch = 8, 151, 157
    sheet = Image.new('RGB', (cols * cw, ((max(frames) + cols - 1) // cols) * ch),
                      (44, 52, 65))
    draw = ImageDraw.Draw(sheet)
    for n, image in sorted(frames.items()):
        x, y = (n - 1) % cols * cw, (n - 1) // cols * ch
        paste(sheet, image, x + 11, y + 4)
        draw.text((x + 11, y + 138), f'shime{n}', fill=(226, 236, 247))
    sheet.save(CONTACT)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as prior:
        old_actions, behaviors = prior.read('conf/actions.xml'), prior.read('conf/behaviors.xml')
        originals = {n: prior.read(f'shime{n}.png') for n in range(1, 124)}
        frames = {n: Image.open(io.BytesIO(raw)).convert('RGBA')
                  for n, raw in originals.items()}
        base = seated_base(frames[3])
        frames.update({number: rotated_sprite(base, angle)
                       for number, angle in ANGLES.items()})
        actions = edit_actions(old_actions)
        validate(old_actions, actions, behaviors, behaviors, frames)
        storyboard(frames)
        make_gif(frames)
        make_contact(frames)

        manifest = json.loads(prior.read('sprite_manifest.json'))
        for image, angle in ANGLES.items():
            manifest[f'shime{image}.png'] = {
                'source': 'v18 sitting-only transformation of relaxed shime3.png',
                'sway_degrees': angle,
                'anchor': [64, 128],
            }
        readme = '''# Koaibo v18 — Relaxed sitting sway

Install: extract all shime*.png and the conf/ folder over v17.
The archive contains the complete 130-frame mascot, not just new files.
Default facing direction LEFT. Keep v17 ZIP as your rollback.

The old Sit action held shime31 (looking up) for 120 ticks, then abruptly
switched to shime25 (flat sleeping) for 24 ticks. This caused the distracting
up/down duck motion.

Sit is now a 13-pose looping animation made from 7 distinct calm sprites,
shime124–130. Its expression is the relaxed half-lidded shime3. The blob is
slightly squashed for a resting silhouette and gently rocks 0° -> left 2° ->
left 4° -> left 6° -> center -> right 2° -> right 4° -> right 6° -> center.
The holds are longest at the center and outer extremes, giving the sway a
slow, laid-back cadence. Every pose retains the 64,128 anchor and 0,0 velocity.

Only the Sit action changed: explicit SitAndLookUp and mouse-facing actions
are preserved, as are all walking, dragging, jumping, wall/ceiling, clone,
emotional idle, and other actions. Behaviors.xml is byte-for-byte unchanged.

New sprites are clean 128x128 RGBA, derived deterministically from existing
Koaibo art to keep the exact established palette and faceplate. Full sprite
references and XML validate; the animation still requires in-app testing.

Previews: previews/sit_sway_storyboard.png and previews/sit_sway.gif.
Build script: source_art/build_koaibo_v18.py.
'''
        updates = {f'shime{n}.png': png_bytes(frames[n]) for n in ANGLES}
        updates.update({
            'conf/actions.xml': actions,
            'README_V18.md': readme.encode('utf-8'),
            'sprite_manifest.json': json.dumps(manifest, indent=2).encode('utf-8'),
            'previews/contact_sheet.png': CONTACT.read_bytes(),
            'previews/sit_sway_storyboard.png': STORYBOARD.read_bytes(),
            'previews/sit_sway.gif': GIF.read_bytes(),
            'source_art/build_koaibo_v18.py': Path(__file__).read_bytes(),
        })
        removed = {'README_V17.md'}
        with zipfile.ZipFile(OUTPUT, 'w', compression=zipfile.ZIP_DEFLATED,
                             compresslevel=7) as target:
            for name in prior.namelist():
                if name not in updates and name not in removed:
                    target.writestr(name, prior.read(name))
            for name, content in sorted(updates.items()):
                target.writestr(name, content)

    with zipfile.ZipFile(OUTPUT) as check:
        assert check.testzip() is None
        assert len(check.namelist()) == len(set(check.namelist()))
        assert len([n for n in check.namelist() if re.fullmatch(r'shime\d+\.png', n)]) == 130
        assert check.read('conf/behaviors.xml') == behaviors
        assert all(check.read(f'shime{i}.png') == originals[i] for i in range(1, 124))
    print(f'Built {OUTPUT.name}, {OUTPUT.stat().st_size:,} bytes')
    print('Preview:', STORYBOARD.name, 'GIF:', GIF.name, 'Contact:', CONTACT.name)


if __name__ == '__main__':
    main()
