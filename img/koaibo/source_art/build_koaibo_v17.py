#!/usr/bin/env python3
"""Add a final connected-twins pose before the Koaibo clone is born.

Builds on v16 without modifying any existing sprite or non-Divide1 action.
"""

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
SOURCE = HERE / 'Koaibo_v16_Clone_Sync_and_Idle_Sizing.zip'
GENERATED_ART = HERE / 'generated_images/exec-2306bdc1-8c71-444e-9118-9ab733edc049.png'
OUTPUT = HERE / 'Koaibo_v17_Extra_Split_Frame.zip'
PREVIEW = HERE / 'Koaibo_v17_Split_Preview.png'
SPRITE = HERE / 'Koaibo_v17_shime123.png'
CONTACT = HERE / 'Koaibo_v17_Contact_Sheet.png'
URI = 'http://www.group-finity.com/Mascot'
NS = {'m': URI}


def png_bytes(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format='PNG', optimize=True)
    return buffer.getvalue()


def find_action(root: etree._Element, name: str) -> etree._Element:
    result = root.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS)
    assert len(result) == 1, (name, len(result))
    return result[0]


def poses(action: etree._Element) -> list[etree._Element]:
    return action.xpath('./m:Animation/m:Pose', namespaces=NS)


def new_sprite() -> Image.Image:
    """Clean color flecks and fit the still-connected, double-lobed cutout."""
    raw = np.asarray(Image.open(GENERATED_ART).convert('RGBA')).copy()
    alpha = raw[:, :, 3]
    # Remove near-transparent stray specks from the image generator, keeping
    # one clean subject component and all naturally antialiased opaque edges.
    connected, n = ndi.label(alpha >= 24)
    assert n >= 1
    counts = np.bincount(connected.ravel())
    counts[0] = 0
    largest = connected == int(np.argmax(counts))
    near = ndi.binary_dilation(largest, iterations=2)
    keep = near & (alpha >= 24)
    raw[~keep, :] = 0
    prepared = Image.fromarray(raw, 'RGBA')
    bounds = prepared.getbbox()
    assert bounds
    trimmed = prepared.crop(bounds)
    factor = 112 / trimmed.width
    # Keep the new shape close to the preceding 107x79 sprite: the lobes
    # separate slightly more, but it must not become two tiny mascots.
    dimensions = (112, round(trimmed.height * factor))
    assert 78 <= dimensions[1] <= 87, dimensions
    scaled = trimmed.resize(dimensions, Image.Resampling.LANCZOS)
    result = Image.new('RGBA', (128, 128))
    result.alpha_composite(scaled, ((128 - scaled.width) // 2, 128 - scaled.height))
    assert result.getbbox()
    return result


def update_actions(actions: bytes) -> bytes:
    root = etree.fromstring(actions)
    division = find_action(root, 'Divide1')
    animation = division.xpath('./m:Animation', namespaces=NS)[0]
    old = poses(division)
    assert [p.get('Image') for p in old] == [
        '/shime108.png', '/shime109.png', '/shime110.png']
    assert [int(p.get('Duration')) for p in old] == [10, 11, 18]
    for pose in old:
        animation.remove(pose)
    # Timing: prepare 10t -> bud 11t -> defined lobes 9t -> almost split 15t.
    # The Breed engine spawns its second mascot on the penultimate animation
    # tick, so the birth takes place near the end of shime123, not shime110.
    for number, ticks in [(108, 10), (109, 11), (110, 9), (123, 15)]:
        etree.SubElement(animation, f'{{{URI}}}Pose', {
            'Image': f'/shime{number}.png',
            'ImageAnchor': '64,128',
            'Velocity': '0,0',
            'Duration': str(ticks),
        })
    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def validate(old_actions: bytes, updated: bytes, frames: dict[int, Image.Image],
             old_behaviors: bytes, behaviors: bytes) -> None:
    old, new = etree.fromstring(old_actions), etree.fromstring(updated)
    assert old_behaviors == behaviors
    assert set(frames) == set(range(1, 124))
    assert all(frame.mode == 'RGBA' and frame.size == (128, 128) and frame.getbbox()
               for frame in frames.values())
    old_list, new_list = [a.get('Name') for a in old.xpath('//m:Action[@Name]', namespaces=NS)], [
        a.get('Name') for a in new.xpath('//m:Action[@Name]', namespaces=NS)]
    assert old_list == new_list
    for prior in old.xpath('//m:Action[@Name]', namespaces=NS):
        name = prior.get('Name')
        if name == 'Divide1':
            continue
        assert etree.tostring(prior, method='c14n') == etree.tostring(
            find_action(new, name), method='c14n'), name
    before = find_action(old, 'Divide1')
    after = find_action(new, 'Divide1')
    assert sorted(before.attrib.items()) == sorted(after.attrib.items())
    assert after.get('Class') == 'com.group_finity.mascot.action.Breed'
    assert after.get('BornX') == '-16' and after.get('BornY') == '0'
    assert after.get('BornBehavior') == 'Divided'
    assert [p.get('Image') for p in poses(after)] == [
        '/shime108.png', '/shime109.png', '/shime110.png', '/shime123.png']
    assert [p.get('Duration') for p in poses(after)] == ['10', '11', '9', '15']
    refs = {p.get('Image') for p in new.xpath('//m:Pose', namespaces=NS)}
    assert refs <= {f'/shime{i}.png' for i in frames}
    print('Validated 123 sprites, unchanged old sprites, Breed final pose and born attrs,')
    print('unchanged pull-up, movement/drag/climb actions, and byte-identical behaviors')


def font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    try:
        return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', size)
    except OSError:
        return ImageFont.load_default()


def paste(sheet: Image.Image, image: Image.Image, x: int, y: int) -> None:
    sheet.paste(image, (x, y), image)


def render_preview(frames: dict[int, Image.Image]) -> None:
    width, height = 1000, 262
    sheet = Image.new('RGB', (width, height), (32, 41, 54))
    draw = ImageDraw.Draw(sheet)
    draw.text((20, 14), 'SPLIT INTO TWO — birth at the new final frame',
              font=font(22), fill=(234, 243, 250))
    for i, (sprite, ticks, label) in enumerate([
        (108, 10, '1  •  brace'),
        (109, 11, '2  •  bud forms'),
        (110, 9, '3  •  two lobes'),
        (123, 15, '4  •  deeper pinch'),
    ]):
        x, y = 24 + i * 246, 56
        final = i == 3
        draw.rounded_rectangle((x, y, x + 217, y + 178), radius=12,
                               fill=(40, 79, 92) if final else (47, 58, 72),
                               outline=(99, 237, 238) if final else (88, 105, 121), width=2)
        paste(sheet, frames[sprite], x + 44, y + 1)
        draw.text((x + 12, y + 128), label, font=font(15), fill=(233, 240, 248))
        draw.text((x + 12, y + 150), f'shime{sprite}  |  {ticks} ticks',
                  font=font(12), fill=(128, 245, 241) if final else (167, 193, 211))
        if final:
            draw.text((x + 27, y + 183), 'NEW COPY SPAWNS HERE',
                      font=font(12), fill=(128, 245, 241))
    sheet.save(PREVIEW)


def render_contact(frames: dict[int, Image.Image]) -> None:
    cellw, cellh, cols = 151, 157, 8
    sheet = Image.new('RGB', (cols * cellw, ((max(frames) + cols - 1) // cols) * cellh),
                      (44, 52, 65))
    draw = ImageDraw.Draw(sheet)
    for i, sprite in sorted(frames.items()):
        x, y = (i - 1) % cols * cellw, (i - 1) // cols * cellh
        paste(sheet, sprite, x + 11, y + 4)
        draw.text((x + 11, y + 138), f'shime{i}', fill=(226, 236, 247))
    sheet.save(CONTACT)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as previous:
        old_actions = previous.read('conf/actions.xml')
        behaviors = previous.read('conf/behaviors.xml')
        original_frame_bytes = {i: previous.read(f'shime{i}.png') for i in range(1, 123)}
        frames = {i: Image.open(io.BytesIO(data)).convert('RGBA')
                  for i, data in original_frame_bytes.items()}
        frames[123] = new_sprite()
        sprite = png_bytes(frames[123])
        SPRITE.write_bytes(sprite)

        actions = update_actions(old_actions)
        validate(old_actions, actions, frames, behaviors, behaviors)
        render_preview(frames)
        render_contact(frames)

        manifest = json.loads(previous.read('sprite_manifest.json'))
        manifest['shime123.png'] = {
            'source': 'v17 generated connected two-lobe division frame',
            'reference': 'shime110.png',
            'purpose': 'final Breed pose; clone spawns during its last tick',
        }
        readme = '''# Koaibo v17 — One more division frame

Install the shime*.png sprites and conf/ folder into your Shimeji mascot
directory. Includes every file from v16, plus shime123.png. Default LEFT.

The SplitIntoTwo action now has FOUR distinct division stages:

  shime108   10 ticks — compress and brace
  shime109   11 ticks — side bud begins
  shime110    9 ticks — two lobes develop
  shime123   15 ticks — two deeper rounded lobes, still one joined body

Shimeji's Breed action creates the new mascot on the penultimate animation
tick, which is now near the END of shime123. The parent then performs its
existing Offset -> Look and chooses its next normal behavior; the newborn
still uses Divided with its landing bounce. No reverse poses.

Everything from v16 remains unchanged apart from the Divide1 animation:
its left-facing default, image anchors, walking/hopping, climbing/crawl,
drag/struggle, pull-up cloning and recoil, rare emotional idles, behavior
frequencies and all original sprites. No visible walls or ceiling are drawn.

The new art is a transparent, cleaned 128x128 RGBA sprite; generated from
v16's shime110 and shime109 references. Each bulge retains one ear and one
eye, but the continuous faceplate and white shell still join them. No tiny
fully detached copies. All 123 PNGs and action XML
references validate. In-app timing has not been run on the Shimeji engine.

Preview: previews/split_preview.png
Builder and full-resolution source: source_art/build_koaibo_v17.py and
source_art/connected_lobes_v17_generated.png
'''
        changes = {
            'shime123.png': sprite,
            'conf/actions.xml': actions,
            'README_V17.md': readme.encode('utf-8'),
            'sprite_manifest.json': json.dumps(manifest, indent=2).encode('utf-8'),
            'previews/split_preview.png': PREVIEW.read_bytes(),
            'previews/contact_sheet.png': CONTACT.read_bytes(),
            'source_art/build_koaibo_v17.py': Path(__file__).read_bytes(),
            'source_art/connected_lobes_v17_generated.png': GENERATED_ART.read_bytes(),
        }
        remove = {'README_V16.md', 'previews/cloning_preview.png'}
        with zipfile.ZipFile(OUTPUT, 'w', compression=zipfile.ZIP_DEFLATED,
                             compresslevel=7) as target:
            for name in previous.namelist():
                if name not in changes and name not in remove:
                    target.writestr(name, previous.read(name))
            for name, data in sorted(changes.items()):
                target.writestr(name, data)

    with zipfile.ZipFile(OUTPUT) as check:
        assert check.testzip() is None
        assert len(check.namelist()) == len(set(check.namelist()))
        assert sum(bool(re.fullmatch(r'shime\d+\.png', name)) for name in check.namelist()) == 123
        assert check.read('conf/behaviors.xml') == behaviors
        assert all(check.read(f'shime{i}.png') == original_frame_bytes[i]
                   for i in range(1, 123))
    print(f'Built {OUTPUT.name}, {OUTPUT.stat().st_size:,} bytes')
    print(f'Preview {PREVIEW.name}; new sprite {SPRITE.name}; contact {CONTACT.name}')


if __name__ == '__main__':
    main()
