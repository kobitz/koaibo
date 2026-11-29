#!/usr/bin/env python3
"""Retune cloning birth frames and normalize dedicated emotional-idle sprites.

All original animation frames, velocities, anchors and behavior weights remain
intact.  Only the requested cloning chains and five expressive idles are edited.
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
SOURCE = HERE / 'Koaibo_v15_Cloning_and_Idle_Polish.zip'
OUTPUT = HERE / 'Koaibo_v16_Clone_Sync_and_Idle_Sizing.zip'
PREVIEW = HERE / 'Koaibo_v16_Cloning_Preview.png'
SIZING = HERE / 'Koaibo_v16_Emotion_Sizing.png'
CONTACT = HERE / 'Koaibo_v16_Contact_Sheet.png'
URI = 'http://www.group-finity.com/Mascot'
NS = {'m': URI}

# New copies only for emotional idles.  Their originals are still shared by
# climbing, hopping, sleep, and other actions; resizing those is a regression.
# Source sprite number: (new sprite number, approximate visible-body width).
EMOTIONAL_COPIES = {
    15: (112, 96),
    16: (113, 110),
    25: (114, 110),
    26: (115, 101),
    28: (116, 98),
    32: (117, 103),
    35: (118, 104),
    37: (119, 98),
    40: (120, 104),
    69: (121, 114),
    71: (122, 102),
}
IDLES = ('Sleep', 'Happy', 'Surprised', 'Confused', 'Curious')


def png_bytes(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format='PNG', optimize=True)
    return buffer.getvalue()


def find_action(root: etree._Element, name: str) -> etree._Element:
    actions = root.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS)
    if len(actions) != 1:
        raise AssertionError(f'Expected one action {name}, got {len(actions)}')
    return actions[0]


def poses(action: etree._Element) -> list[etree._Element]:
    return action.xpath('./m:Animation/m:Pose', namespaces=NS)


def action_chain(action: etree._Element) -> list[str]:
    return [ref.get('Name') for ref in action.xpath('./m:ActionReference', namespaces=NS)]


def replace_poses(root: etree._Element, name: str,
                  numbers: list[int], durations: list[int]) -> None:
    action = find_action(root, name)
    old = poses(action)
    animation = action.xpath('./m:Animation', namespaces=NS)[0]
    assert len(numbers) == len(durations) and len(old) > 0
    first = old[0]
    anchor, velocity = first.get('ImageAnchor'), first.get('Velocity')
    assert anchor == '64,128' and velocity == '0,0', (name, anchor, velocity)
    for pose in old:
        animation.remove(pose)
    for number, duration in zip(numbers, durations):
        etree.SubElement(animation, f'{{{URI}}}Pose', {
            'Image': f'/shime{number}.png',
            'ImageAnchor': anchor,
            'Velocity': velocity,
            'Duration': str(duration),
        })


def normalized_sprite(image: Image.Image, target_width: int) -> Image.Image:
    """Enlarge body uniformly, retaining shape and bottom-center anchor."""
    assert image.mode == 'RGBA' and image.size == (128, 128)
    bounds = image.getbbox()
    assert bounds, 'Empty sprite'
    cropped = image.crop(bounds)
    factor = target_width / cropped.width
    target_size = (round(cropped.width * factor), round(cropped.height * factor))
    assert target_size[0] <= 125 and target_size[1] <= 124, target_size
    resized = cropped.resize(target_size, Image.Resampling.LANCZOS)
    output = Image.new('RGBA', (128, 128), (0, 0, 0, 0))
    output.alpha_composite(resized, ((128 - resized.width) // 2, 128 - resized.height))
    return output


def update_actions(old_xml: bytes) -> bytes:
    root = etree.fromstring(old_xml)

    # Breed invokes the newborn on its penultimate animation tick.  Previously
    # the final frames were already release/idle; the visible clone therefore
    # appeared late.  Keep the parent at peak effort until the actual birth.
    replace_poses(root, 'PullUpShimeji1',
                  [104, 105, 106], [11, 12, 17])
    replace_poses(root, 'Divide1',
                  [108, 109, 110], [10, 11, 18])

    # The puller immediately recoils in the opposite direction to its newborn.
    # The old PullUpShimeji2 transition delayed that motion by 28 ticks and
    # used a different anchor.  Retain its definition for backwards compat,
    # but remove it from this action's sequence.
    puller = find_action(root, 'PullUpShimeji')
    puller_references = puller.xpath('./m:ActionReference', namespaces=NS)
    assert [r.get('Name') for r in puller_references] == [
        'PullUpShimeji1', 'PullUpShimeji2', 'Falling', 'Bouncing', 'Sprawl']
    puller.remove(puller_references[1])
    parent_fall = puller.xpath('./m:ActionReference[@Name="Falling"]', namespaces=NS)[0]
    assert parent_fall.get('InitialVX') == '${mascot.lookRight ? -20 : 20}'
    parent_fall.set('InitialVY', '-12')

    # Split finishes at the furthest-apart lobes, exactly as the clone is born.
    # The parent separates via Offset+Look and then the Sequence ends. The
    # newborn alone executes Divided (fall/bounce); the parent does not replay
    # the same trajectory or reverse through the mitosis poses.
    split = find_action(root, 'SplitIntoTwo')
    refs = split.xpath('./m:ActionReference', namespaces=NS)
    assert [r.get('Name') for r in refs] == ['Divide1', 'Offset', 'Look', 'Divided']
    split.remove(refs[-1])

    replacement = {prior: new for prior, (new, _) in EMOTIONAL_COPIES.items()}
    for name in IDLES:
        for pose in poses(find_action(root, name)):
            match = re.fullmatch(r'/shime(\d+)\.png', pose.get('Image'))
            assert match, (name, pose.get('Image'))
            number = int(match.group(1))
            if number in replacement:
                pose.set('Image', f'/shime{replacement[number]}.png')

    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def validate(before: bytes, after: bytes, old_behavior: bytes, new_behavior: bytes,
             frames: dict[int, Image.Image]) -> None:
    old, new = etree.fromstring(before), etree.fromstring(after)
    assert old_behavior == new_behavior, 'Behavior frequencies or visibility changed'
    assert set(frames) == set(range(1, 123))
    assert all(frame.mode == 'RGBA' and frame.size == (128, 128) and frame.getbbox()
               for frame in frames.values())

    changed_actions = {'PullUpShimeji1', 'PullUpShimeji', 'Divide1', 'SplitIntoTwo', *IDLES}
    old_actions = old.xpath('//m:Action[@Name]', namespaces=NS)
    new_actions = new.xpath('//m:Action[@Name]', namespaces=NS)
    assert [a.get('Name') for a in old_actions] == [a.get('Name') for a in new_actions]
    for prior in old_actions:
        name = prior.get('Name')
        if name not in changed_actions:
            assert etree.tostring(prior, method='c14n') == etree.tostring(
                find_action(new, name), method='c14n'), f'Unexpected action change: {name}'

    for name, expected, born in (
        ('PullUpShimeji1', [104, 105, 106], ('-32', '96', 'PullUp')),
        ('Divide1', [108, 109, 110], ('-16', '0', 'Divided')),
    ):
        a = find_action(new, name)
        assert a.get('Class') == 'com.group_finity.mascot.action.Breed'
        assert (a.get('BornX'), a.get('BornY'), a.get('BornBehavior')) == born
        assert [int(re.search(r'\d+', p.get('Image')).group()) for p in poses(a)] == expected
        assert all(p.get('ImageAnchor') == '64,128' and p.get('Velocity') == '0,0'
                   and int(p.get('Duration')) > 0 for p in poses(a))
        assert int(poses(a)[-1].get('Duration')) >= 17

    assert action_chain(find_action(new, 'PullUpShimeji')) == [
        'PullUpShimeji1', 'Falling', 'Bouncing', 'Sprawl']
    assert action_chain(find_action(new, 'SplitIntoTwo')) == ['Divide1', 'Offset', 'Look']
    assert action_chain(find_action(new, 'PullUp')) == action_chain(find_action(old, 'PullUp'))
    assert action_chain(find_action(new, 'Divided')) == action_chain(find_action(old, 'Divided'))

    swap = {prior: n for prior, (n, _) in EMOTIONAL_COPIES.items()}
    for name in IDLES:
        previous = poses(find_action(old, name))
        current = poses(find_action(new, name))
        assert len(previous) == len(current)
        for before_pose, now_pose in zip(previous, current):
            original_number = int(re.search(r'\d+', before_pose.get('Image')).group())
            assert now_pose.get('Image') == f'/shime{swap.get(original_number, original_number)}.png'
            for attr in ('ImageAnchor', 'Velocity', 'Duration'):
                assert before_pose.get(attr) == now_pose.get(attr)

    refs = {p.get('Image') for p in new.xpath('//m:Pose', namespaces=NS)}
    assert refs <= {f'/shime{n}.png' for n in frames}
    for name in ('Walk', 'Run', 'Dash', 'Dragged', 'Resisting', 'ManualJump',
                 'ClimbWall', 'CrawlAlongFloor', 'CrawlAlongCeiling'):
        # These are especially sensitive actions already checked in app.
        if old.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS):
            assert etree.tostring(find_action(old, name), method='c14n') == etree.tostring(
                find_action(new, name), method='c14n')
    print('Validated 122 RGBA sprites; all references; Breed timing; parent/newborn chains;')
    print('five emotional idle swaps; all untouched actions and behaviors remain unchanged')


def font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    try:
        return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', size)
    except OSError:
        return ImageFont.load_default()


def draw_sprite(canvas: Image.Image, sprite: Image.Image, at: tuple[int, int]) -> None:
    canvas.paste(sprite, at, sprite)


def contact_sheet(frames: dict[int, Image.Image]) -> None:
    cols, cell_w, cell_h = 8, 151, 157
    rows = (max(frames) + cols - 1) // cols
    sheet = Image.new('RGB', (cols * cell_w, rows * cell_h), (44, 52, 65))
    draw = ImageDraw.Draw(sheet)
    for n, sprite in sorted(frames.items()):
        x, y = (n - 1) % cols * cell_w, (n - 1) // cols * cell_h
        draw_sprite(sheet, sprite, (x + 11, y + 4))
        draw.text((x + 11, y + 138), f'shime{n}', fill=(226, 236, 247))
    sheet.save(CONTACT)


def cloning_preview(frames: dict[int, Image.Image], actions: bytes) -> None:
    root = etree.fromstring(actions)
    groups = [
        ('PULL-UP: clone at final tug', 'PullUpShimeji1'),
        ('SPLIT: clone at full division', 'Divide1'),
    ]
    width, height = 832, 490
    sheet = Image.new('RGB', (width, height), (32, 41, 54))
    draw = ImageDraw.Draw(sheet)
    label_font, bold_font = font(14), font(22)
    for idx, (title, name) in enumerate(groups):
        top = idx * 245 + 18
        draw.text((24, top), title, font=bold_font, fill=(232, 242, 249))
        action_poses = poses(find_action(root, name))
        for pos_idx, pose in enumerate(action_poses):
            number = int(re.search(r'\d+', pose.get('Image')).group())
            duration = int(pose.get('Duration'))
            x, y = 107 + pos_idx * 235, top + 35
            draw.rounded_rectangle((x, y, x + 168, y + 180), radius=12,
                                   fill=(46, 57, 72) if pos_idx < len(action_poses) - 1
                                   else (41, 77, 94),
                                   outline=(79, 206, 224) if pos_idx == len(action_poses) - 1
                                   else (76, 89, 107), width=2)
            draw_sprite(sheet, frames[number], (x + 18, y + 3))
            draw.text((x + 9, y + 138), f'shime{number}  |  {duration} ticks',
                      font=label_font, fill=(218, 231, 243))
            if pos_idx == len(action_poses) - 1:
                draw.text((x + 9, y + 158), 'CLONE SPAWNS HERE',
                          font=font(12), fill=(113, 245, 241))
    sheet.save(PREVIEW)


def sizing_preview(original: dict[int, Image.Image],
                   frames: dict[int, Image.Image]) -> None:
    items = sorted(EMOTIONAL_COPIES.items())
    width, cell_w, cell_h, cols = 1064, 264, 187, 4
    rows = (len(items) + cols - 1) // cols
    sheet = Image.new('RGB', (width, rows * cell_h + 61), (32, 41, 54))
    draw = ImageDraw.Draw(sheet)
    draw.text((19, 12), 'EMOTIONAL IDLES — original size vs dedicated normalized copy',
              font=font(20), fill=(233, 244, 251))
    for idx, (old, (new, target)) in enumerate(items):
        x = (idx % cols) * cell_w
        y = (idx // cols) * cell_h + 49
        draw.rounded_rectangle((x + 7, y + 3, x + cell_w - 8, y + cell_h - 9),
                               radius=12, fill=(45, 57, 72))
        # Ground line shows that the shared anchor remains unchanged.
        draw.line((x + 13, y + 143, x + cell_w - 13, y + 143), fill=(111, 131, 152))
        draw_sprite(sheet, original[old], (x + 8, y + 14))
        draw_sprite(sheet, frames[new], (x + 132, y + 14))
        draw.text((x + 19, y + 146), f'old {old}', font=font(12), fill=(190, 208, 224))
        draw.text((x + 145, y + 146), f'new {new}', font=font(12), fill=(116, 239, 231))
    sheet.save(SIZING)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as previous:
        old_xml = previous.read('conf/actions.xml')
        behaviors = previous.read('conf/behaviors.xml')
        original = {i: Image.open(io.BytesIO(previous.read(f'shime{i}.png'))).convert('RGBA')
                    for i in range(1, 112)}
        frames = dict(original)
        for old, (new, width) in EMOTIONAL_COPIES.items():
            frames[new] = normalized_sprite(original[old], width)
        actions = update_actions(old_xml)
        validate(old_xml, actions, behaviors, behaviors, frames)

        contact_sheet(frames)
        cloning_preview(frames, actions)
        sizing_preview(original, frames)

        manifest = json.loads(previous.read('sprite_manifest.json'))
        for old, (new, width) in EMOTIONAL_COPIES.items():
            manifest[f'shime{new}.png'] = {
                'source': f'v16 dedicated idle-only scaled copy of shime{old}.png',
                'target_body_width': width,
            }
        readme = '''# Koaibo v16 — clone synchronization and emotion sizing

Install: extract shime*.png and conf/ into the Shimeji image set, replacing
v15. Keep the v15 ZIP as a rollback. 122 transparent 128×128 RGBA frames.
The mascot's default facing direction is LEFT.

## Clone timing (important)

The Shimeji Breed action creates a new mascot on the PENULTIMATE animation
tick, not once the action has long finished. Both animations now hold at their
peak pose until that tick:

- PullUpShimeji1: look over the edge (104), strain (105), final tug (106).
  The newborn uses the preexisting BornBehavior PullUp, which launches it
  upward with InitialVY=-40 and its prior directional horizontal velocity.
  The parent begins falling backwards immediately, with its previous
  opposite horizontal velocity and a modest InitialVY=-12 recoil. Its usual
  Bouncing and Sprawl follow. PullUpShimeji2 remains defined only for legacy
  compatibility; it is not included in this sequence and cannot delay recoil.

- Divide1: braced (108), widening side-bud (109), maximum lobe split (110).
  Birth occurs at the held shime110 pose. The parent immediately separates
  with Offset and Look and finishes the sequence, allowing the next normal
  behavior. Only the newborn runs Divided (its short fall/bounce). No reverse
  frames, no return-to-idle while waiting for the clone, and no parent fall.

## Emotion-only size normalization

New 112–122 sprites are larger dedicated variants for the five rare emotional
idles. They reuse the same art, are scaled proportionally to avoid distortions,
are bottom-center anchored at (64,128), and preserve the intentionally squashed
sleep/happy silhouettes. All old sprites remain unchanged for movement,
climbing, dragging, collisions and other actions. Their animation durations
and behavior frequencies are identical to v15.

## Verification and caveat

Validated XML references, 122 frames, Breed spawn pose, unchanged
BornBehavior/BornX/BornY, unchanged legacy actions (except requested cloning
and idle replacements), and byte-identical behaviors.xml. In-app runtime
testing is still recommended to fine-tune the recoil height and visual scale.

Previews: previews/cloning_preview.png, previews/emotion_sizing.png,
previews/contact_sheet.png. Rebuild logic: source_art/build_koaibo_v16.py.
'''
        updates = {f'shime{new}.png': png_bytes(frames[new])
                   for new, _ in EMOTIONAL_COPIES.values()}
        updates.update({
            'conf/actions.xml': actions,
            'README_V16.md': readme.encode('utf-8'),
            'sprite_manifest.json': json.dumps(manifest, indent=2).encode('utf-8'),
            'previews/cloning_preview.png': PREVIEW.read_bytes(),
            'previews/emotion_sizing.png': SIZING.read_bytes(),
            'previews/contact_sheet.png': CONTACT.read_bytes(),
            'source_art/build_koaibo_v16.py': Path(__file__).read_bytes(),
        })
        drop = {'README_V15.md', 'previews/clone_and_idle.png'}
        with zipfile.ZipFile(OUTPUT, 'w', compression=zipfile.ZIP_DEFLATED,
                             compresslevel=7) as packaged:
            for path in previous.namelist():
                if path not in drop and path not in updates:
                    packaged.writestr(path, previous.read(path))
            for path, data in sorted(updates.items()):
                packaged.writestr(path, data)

    with zipfile.ZipFile(OUTPUT) as check:
        assert check.testzip() is None
        assert len(check.namelist()) == len(set(check.namelist()))
        assert len([name for name in check.namelist()
                    if re.fullmatch(r'shime\d+\.png', name)]) == 122
        assert check.read('conf/behaviors.xml') == behaviors
    print(f'Built {OUTPUT} ({OUTPUT.stat().st_size:,} bytes)')
    print('Previews:', PREVIEW.name, SIZING.name, CONTACT.name)


if __name__ == '__main__':
    main()
