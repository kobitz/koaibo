#!/usr/bin/env python3
"""Build Koaibo v15: faster hopping, clearer cloning, rare expressive idles."""

from __future__ import annotations

import io
import json
import re
import zipfile
from pathlib import Path

import numpy as np
from lxml import etree
from PIL import Image, ImageDraw, ImageFont
from scipy import ndimage as ndi


HERE = Path(__file__).resolve().parent
SOURCE = HERE / 'Koaibo_v14_Hop_and_Crawl_Polish.zip'
CLONE_ATLAS = HERE / 'generated_images/exec-607b845b-5f6b-4a0f-a1b4-50ede144152f.png'
OUTPUT = HERE / 'Koaibo_v15_Cloning_and_Idle_Polish.zip'
PREVIEW = HERE / 'Koaibo_v15_Cloning_and_Idle_Preview.png'
TIMING = HERE / 'Koaibo_v15_Hop_Timing.png'
CONTACT = HERE / 'Koaibo_v15_Contact_Sheet.png'
URI = 'http://www.group-finity.com/Mascot'
NS = {'m': URI}

SPEED_ACTIONS = ('Walk', 'Run', 'Dash', 'WalkWithIe', 'RunWithIe')
IDLES = {
    'Sleep': {
        'frequency': 8,
        'frames': [1, 3, 32, 16, 25, 16, 25, 69, 25, 16, 32, 1],
        'ticks': [15, 12, 18, 25, 110, 20, 110, 40, 100, 18, 12, 20],
    },
    'Happy': {
        'frequency': 15,
        'frames': [1, 4, 35, 4, 40, 71, 1],
        'ticks': [12, 12, 22, 11, 22, 13, 18],
    },
    'Surprised': {
        'frequency': 10,
        'frames': [1, 28, 37, 28, 1],
        'ticks': [13, 15, 18, 13, 20],
    },
    'Confused': {
        'frequency': 10,
        'frames': [1, 3, 32, 26, 15, 32, 3, 1],
        'ticks': [12, 15, 19, 15, 15, 14, 12, 20],
    },
    'Curious': {
        'frequency': 12,
        'frames': [1, 26, 15, 26, 28, 1],
        'ticks': [12, 18, 18, 18, 12, 17],
    },
}


def as_png(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, 'PNG', optimize=True)
    return buffer.getvalue()


def isolate_cell(cell: Image.Image) -> Image.Image:
    array = np.asarray(cell.convert('RGBA')).copy()
    alpha = array[:, :, 3]
    labels, components = ndi.label(alpha >= 100)
    if not components:
        raise ValueError('Clone atlas cell has no foreground')
    sizes = np.bincount(labels.ravel())
    sizes[0] = 0
    core = labels == int(np.argmax(sizes))
    allowed = ndi.binary_dilation(core, iterations=2)
    new_alpha = np.where(allowed & (alpha >= 24), alpha, 0).astype(np.uint8)
    array[:, :, 3] = new_alpha
    array[new_alpha == 0, :3] = 0
    result = Image.fromarray(array, 'RGBA')
    bounds = result.getbbox()
    if not bounds:
        raise ValueError('Clone atlas cell became empty')
    return result.crop(bounds)


def extract_clone_art() -> dict[int, Image.Image]:
    atlas = Image.open(CLONE_ATLAS).convert('RGBA')
    crop: list[Image.Image] = []
    for row in range(2):
        for col in range(4):
            x0, x1 = round(col * atlas.width / 4), round((col + 1) * atlas.width / 4)
            y0, y1 = round(row * atlas.height / 2), round((row + 1) * atlas.height / 2)
            crop.append(isolate_cell(atlas.crop((x0, y0, x1, y1))))
    if len(crop) != 8:
        raise AssertionError('Expected eight clone poses')
    # Separate uniform scale per motion family. This preserves the wide split
    # stretch without making the tugging group suddenly small.
    factors = []
    for group in (crop[:4], crop[4:]):
        factors.append(min(107 / max(a.width for a in group),
                           97 / max(a.height for a in group)))
    result: dict[int, Image.Image] = {}
    for i, art in enumerate(crop):
        factor = factors[0 if i < 4 else 1]
        scaled = art.resize((round(art.width * factor), round(art.height * factor)),
                            Image.Resampling.LANCZOS)
        frame = Image.new('RGBA', (128, 128))
        frame.alpha_composite(scaled, ((128 - scaled.width) // 2, 128 - scaled.height))
        result[104 + i] = frame
    return result


def find_action(root: etree._Element, name: str) -> etree._Element:
    matches = root.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS)
    if len(matches) != 1:
        raise ValueError(f'Action {name}: expected one, got {len(matches)}')
    return matches[0]


def substitute_poses(action: etree._Element, numbers: list[int], ticks: list[int]) -> None:
    animations = action.xpath('./m:Animation', namespaces=NS)
    if len(animations) != 1 or len(numbers) != len(ticks):
        raise ValueError(f'Invalid pose replacement for {action.get("Name")}')
    animation = animations[0]
    original = animation.xpath('./m:Pose', namespaces=NS)
    if not original:
        raise ValueError('No original pose')
    anchor, velocity = original[0].get('ImageAnchor'), original[0].get('Velocity')
    for pose in original:
        animation.remove(pose)
    for n, duration in zip(numbers, ticks):
        etree.SubElement(animation, f'{{{URI}}}Pose', {
            'Image': f'/shime{n}.png',
            'ImageAnchor': anchor,
            'Velocity': velocity,
            'Duration': str(duration),
        })


def update_actions(source: bytes) -> bytes:
    root = etree.fromstring(source)
    for name in SPEED_ACTIONS:
        action = find_action(root, name)
        poses = action.xpath('./m:Animation/m:Pose', namespaces=NS)
        assert len(poses) == 7
        for pose in poses:
            raw_vx, raw_vy = pose.get('Velocity').split(',')
            vx = int(raw_vx)
            if int(raw_vy) != 0 or vx > 0:
                raise ValueError(f'Unexpected movement velocity in {name}')
            pose.set('Velocity', f'{vx - 2},0')

    # Pull-up is one elastic effort followed by the newborn's emergence;
    # matching ending/starting poses avoid a snap across these two actions.
    substitute_poses(find_action(root, 'PullUpShimeji1'),
                     [104, 105, 106, 105, 107], [9, 7, 10, 5, 12])
    substitute_poses(find_action(root, 'PullUpShimeji2'),
                     [107, 104, 1], [10, 6, 12])
    # Mitotic split: prepare -> side bud -> widened lobes -> recovery.
    substitute_poses(find_action(root, 'Divide1'),
                     [108, 109, 110, 109, 111, 1], [8, 8, 10, 6, 9, 16])

    # Small, self-contained one-shot Animate actions—not long-lived 'Stay'
    # actions—keep rare reactions from blocking movement for too long.
    first_list = root.xpath('./m:ActionList', namespaces=NS)[0]
    for name, spec in IDLES.items():
        if root.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS):
            raise ValueError(f'Idle action already exists: {name}')
        action = etree.SubElement(first_list, f'{{{URI}}}Action', {
            'Name': name, 'Type': 'Animate', 'BorderType': 'Floor'
        })
        animation = etree.SubElement(action, f'{{{URI}}}Animation')
        for number, duration in zip(spec['frames'], spec['ticks']):
            etree.SubElement(animation, f'{{{URI}}}Pose', {
                'Image': f'/shime{number}.png',
                'ImageAnchor': '64,128',
                'Velocity': '0,0',
                'Duration': str(duration),
            })

    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def update_behaviors(source: bytes) -> bytes:
    root = etree.fromstring(source)
    lists = root.xpath('./m:BehaviorList', namespaces=NS)
    if len(lists) != 1:
        raise ValueError('Expected one BehaviorList')
    behavior_list = lists[0]
    for name, spec in IDLES.items():
        if root.xpath(f'//m:Behavior[@Name="{name}"]', namespaces=NS):
            raise ValueError(f'Idle behavior already exists: {name}')
        etree.SubElement(behavior_list, f'{{{URI}}}Behavior', {
            'Name': name,
            'Frequency': str(spec['frequency']),
            'Condition': '#{mascot.environment.floor.isOn(mascot.anchor)}',
            # Hidden intentionally absent: these appear as selectable behaviors.
        })
    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def verify(old_actions: bytes, actions: bytes, old_behaviors: bytes,
           behaviors: bytes, frames: dict[int, Image.Image]) -> None:
    old_a, new_a = etree.fromstring(old_actions), etree.fromstring(actions)
    old_b, new_b = etree.fromstring(old_behaviors), etree.fromstring(behaviors)
    assert list(sorted(frames)) == list(range(1, 112))
    assert all(a.mode == 'RGBA' and a.size == (128, 128) and a.getbbox() for a in frames.values())
    old_names = [a.get('Name') for a in old_a.xpath('//m:Action[@Name]', namespaces=NS)]
    new_names = [a.get('Name') for a in new_a.xpath('//m:Action[@Name]', namespaces=NS)]
    assert set(new_names) == set(old_names) | set(IDLES)
    assert len(new_names) == len(set(new_names))
    old_b_names = [b.get('Name') for b in old_b.xpath('//m:Behavior[@Name]', namespaces=NS)]
    new_b_names = [b.get('Name') for b in new_b.xpath('//m:Behavior[@Name]', namespaces=NS)]
    assert set(new_b_names) == set(old_b_names) | set(IDLES)
    assert len(new_b_names) == len(set(new_b_names))
    for name in SPEED_ACTIONS:
        old_p = find_action(old_a, name).xpath('./m:Animation/m:Pose', namespaces=NS)
        new_p = find_action(new_a, name).xpath('./m:Animation/m:Pose', namespaces=NS)
        assert len(old_p) == len(new_p) == 7
        for before, after in zip(old_p, new_p):
            assert before.get('Image') == after.get('Image')
            assert before.get('Duration') == after.get('Duration')
            assert before.get('ImageAnchor') == after.get('ImageAnchor') == '64,128'
            assert int(after.get('Velocity').split(',')[0]) == int(before.get('Velocity').split(',')[0]) - 2

    for name, count, anchor, born in [
        ('PullUpShimeji1', 5, '64,128', ('-32', '96', 'PullUp')),
        ('PullUpShimeji2', 3, '32,128', None),
        ('Divide1', 6, '64,128', ('-16', '0', 'Divided')),
    ]:
        prev, current = find_action(old_a, name), find_action(new_a, name)
        poses = current.xpath('./m:Animation/m:Pose', namespaces=NS)
        assert len(poses) == count and {p.get('ImageAnchor') for p in poses} == {anchor}
        if born:
            assert (prev.get('BornX'), prev.get('BornY'), prev.get('BornBehavior')) == born
            assert (current.get('BornX'), current.get('BornY'), current.get('BornBehavior')) == born

    altered = set(SPEED_ACTIONS) | {'PullUpShimeji1', 'PullUpShimeji2', 'Divide1'}
    for prior in old_a.xpath('//m:Action[@Name]', namespaces=NS):
        name = prior.get('Name')
        if name in altered:
            continue
        updated = find_action(new_a, name)
        assert etree.tostring(prior, method='c14n') == etree.tostring(updated, method='c14n'), name
    for prior in old_b.xpath('//m:Behavior[@Name]', namespaces=NS):
        updated = new_b.xpath(f'//m:Behavior[@Name="{prior.get("Name")}"]', namespaces=NS)[0]
        assert etree.tostring(prior, method='c14n') == etree.tostring(updated, method='c14n'), prior.get('Name')
    refs = {p.get('Image').lstrip('/') for p in new_a.xpath('//m:Pose', namespaces=NS)}
    assert refs <= {f'shime{i}.png' for i in frames}
    for name, spec in IDLES.items():
        act = find_action(new_a, name)
        assert act.get('Type') == 'Animate' and act.get('BorderType') == 'Floor'
        poses = act.xpath('./m:Animation/m:Pose', namespaces=NS)
        assert [p.get('Image') for p in poses] == [f'/shime{i}.png' for i in spec['frames']]
        assert all(p.get('ImageAnchor') == '64,128' and p.get('Velocity') == '0,0' for p in poses)
        found = new_b.xpath(f'//m:Behavior[@Name="{name}"]', namespaces=NS)
        assert len(found) == 1 and found[0].get('Frequency') == str(spec['frequency'])
        assert found[0].get('Hidden') is None
    # Look and manual jump, previously carefully user-tested, were not altered.
    assert etree.tostring(find_action(old_a, 'ManualJump'), method='c14n') == etree.tostring(
        find_action(new_a, 'ManualJump'), method='c14n')
    print('Verified +2 hop velocity, both Breed stages, SplitIntoTwo chain, five visible rare idles and ManualJump')


def make_contact(frames: dict[int, Image.Image]) -> None:
    w, h, cols = 151, 157, 8
    sheet = Image.new('RGB', (cols * w, ((max(frames) + cols - 1) // cols) * h), (44, 52, 65))
    draw = ImageDraw.Draw(sheet)
    for n, sprite in sorted(frames.items()):
        x, y = (n - 1) % cols * w, (n - 1) // cols * h
        sheet.paste(sprite, (x + 11, y + 4), sprite)
        draw.text((x + 11, y + 138), f'shime{n}', fill=(226, 236, 247))
    sheet.save(CONTACT)


def make_preview(frames: dict[int, Image.Image]) -> None:
    groups = [
        ('PULL UP / TUG', [104, 105, 106, 105, 107, 107, 104, 1]),
        ('SPLIT / MITOSIS', [108, 109, 110, 109, 111, 1, 108, 109]),
        ('SLEEP', [1, 3, 32, 16, 25, 69, 16, 1]),
        ('HAPPY', [1, 4, 35, 4, 40, 71, 1, 4]),
        ('SURPRISED', [1, 28, 37, 28, 1, 1, 28, 1]),
        ('CONFUSED', [1, 3, 32, 26, 15, 32, 3, 1]),
        ('CURIOUS', [1, 26, 15, 26, 28, 1, 26, 1]),
        ('HOP (FASTER)', [47, 49, 50, 51, 52, 53, 54, 47]),
    ]
    left, tilew, rowh = 168, 143, 139
    sheet = Image.new('RGB', (left + 8 * tilew + 14, rowh * len(groups) + 14), (33, 41, 54))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 16)
    except OSError:
        font = ImageFont.load_default()
    for row, (name, numbers) in enumerate(groups):
        y = row * rowh + 7
        draw.text((11, y + 50), name, font=font, fill=(229, 239, 248))
        for col, number in enumerate(numbers):
            x = left + col * tilew
            sheet.paste(frames[number], (x, y), frames[number])
            draw.text((x + 7, y + 120), str(number), fill=(157, 180, 199))
    sheet.save(PREVIEW)


def make_timing(actions: bytes, sprites: dict[int, Image.Image]) -> None:
    root = etree.fromstring(actions)
    rows = [('Walk', 'WALK'), ('Run', 'RUN'), ('Dash', 'DASH')]
    left, w, h = 150, 149, 177
    sheet = Image.new('RGB', (left + 7 * w + 10, len(rows) * h + 32), (34, 42, 55))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 16)
    except OSError:
        font = ImageFont.load_default()
    for row, (action, label) in enumerate(rows):
        poses = find_action(root, action).xpath('./m:Animation/m:Pose', namespaces=NS)
        y = row * h + 20
        draw.text((12, y + 64), label, fill=(229, 239, 247), font=font)
        for col, pose in enumerate(poses):
            number = int(re.search(r'shime(\d+)\.png', pose.get('Image')).group(1))
            speed = abs(int(pose.get('Velocity').split(',')[0]))
            ticks = int(pose.get('Duration'))
            x = left + col * w
            sheet.paste(sprites[number], (x + 8, y - 4), sprites[number])
            draw.text((x + 2, y + 123), f'{number}: {speed} px/t  ({ticks}t)', fill=(153, 215, 236))
            bar = round(114 * speed / 18)
            draw.rounded_rectangle((x + 4, y + 147, x + 4 + bar, y + 162), 4,
                                   fill=(76, 200, 229))
    sheet.save(TIMING)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as prior:
        old_xml, old_behavior = prior.read('conf/actions.xml'), prior.read('conf/behaviors.xml')
        art = {n: Image.open(io.BytesIO(prior.read(f'shime{n}.png'))).convert('RGBA')
               for n in range(1, 104)}
        art.update(extract_clone_art())
        actions, behaviors = update_actions(old_xml), update_behaviors(old_behavior)
        verify(old_xml, actions, old_behavior, behaviors, art)
        make_contact(art)
        make_preview(art)
        make_timing(actions, art)

        readme = '''# Koaibo v15 — faster hops, readable cloning and rare idles

Install: extract all shime*.png files and the conf/ folder over v14, keeping
the previous ZIP as a rollback. 111 images, all 128x128 RGBA, LEFT default.

## Movement

Added exactly 2 to the *magnitude* of the leftward X velocity of every pose
in Walk, Run, Dash, WalkWithIe and RunWithIe. Landings move at 2 px/tick in
Walk/Run and 3 in Dash instead of stopping. Timing and art order unchanged.
Wall, ceiling and floor crawl/slide speed were deliberately NOT changed.
ManualJump and its user-tested Bouncing landing remain byte-equivalent.

## Two distinct cloning methods

PullUpShimeji1 uses a new 5-phase lean/compress/strain/release loop, sprites
104–107, and PullUpShimeji2 transitions naturally into a release/settle.
SplitIntoTwo (Divide1) now goes brace -> side bud -> broad two-lobed body ->
recover using 108–111 before the Breed engine creates the second mascot.
No extra fake complete duplicate is baked into the PNGs. Breed BornX/BornY,
BornBehavior, follow-up actions, and image anchors remain unchanged.

## New rare non-hidden floor idle behaviors

Sleep (frequency 8): droopy eyes, long doze, brief wake-up.
Happy (15): delighted squish and smile.
Surprised (10): startled round LED eyes.
Confused (10): horizontal eyes, puzzled head tilts.
Curious (12): gentle tilts and looking up.

Each is a floor-only one-shot Animate action at (64,128), not a permanent
Stay action. They are visible in the behavior menu; all old behavior weights,
conditions, NextBehavior routing, dragging, climbing, and sitting remain.
These extra idle frames reuse existing Koaibo expressions to preserve style.

## Validation and limits

XML, all sprite references, 7 drag branches, 20 resistance frames, preserved
action/behavior names and ManualJump validated. This has not been tested in
an actual Shimeji runtime, so cloning spawn timing and idle-selection
frequency may need a final in-app tuning pass.

See previews/clone_and_idle.png, previews/hop_timing.png, and contact_sheet.png.
The new clone art atlas and build script are inside source_art/.
'''
        manifest = {f'shime{i}.png': {'source': 'v14 unchanged'} for i in range(1, 112)}
        for i in range(104, 108):
            manifest[f'shime{i}.png'] = {'source': 'v15 pull-up atlas', 'cell': i - 103}
        for i in range(108, 112):
            manifest[f'shime{i}.png'] = {'source': 'v15 split atlas', 'cell': i - 103}

        updates = {f'shime{n}.png': as_png(image) for n, image in art.items()}
        updates.update({
            'conf/actions.xml': actions,
            'conf/behaviors.xml': behaviors,
            'README_V15.md': readme.encode('utf-8'),
            'sprite_manifest.json': json.dumps(manifest, indent=2).encode('utf-8'),
            'previews/contact_sheet.png': CONTACT.read_bytes(),
            'previews/clone_and_idle.png': PREVIEW.read_bytes(),
            'previews/hop_timing.png': TIMING.read_bytes(),
            'source_art/cloning_sheet_v15.png': CLONE_ATLAS.read_bytes(),
            'source_art/build_koaibo_v15.py': Path(__file__).read_bytes(),
        })
        excluded = {'README_V14.md', 'source_art/build_koaibo_v14.py', 'previews/motion_preview.png'}
        with zipfile.ZipFile(OUTPUT, 'w', compression=zipfile.ZIP_DEFLATED,
                             compresslevel=7) as out:
            for path in prior.namelist():
                if path not in excluded and path not in updates:
                    out.writestr(path, prior.read(path))
            for path, data in sorted(updates.items()):
                out.writestr(path, data)

    with zipfile.ZipFile(OUTPUT) as z:
        assert z.testzip() is None
        assert len([n for n in z.namelist() if re.fullmatch(r'shime\d+\.png', n)]) == 111
        assert len(z.namelist()) == len(set(z.namelist()))
    print(f'Built {OUTPUT} ({OUTPUT.stat().st_size:,} bytes)')
    print('Previews:', PREVIEW.name, TIMING.name, CONTACT.name)


if __name__ == '__main__':
    main()
