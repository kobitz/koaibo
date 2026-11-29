#!/usr/bin/env python3
"""Koaibo v19: plant the sitting blob's base and softly shear its upper mass."""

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
SOURCE = HERE / 'Koaibo_v18_Chill_Sitting.zip'
OUTPUT = HERE / 'Koaibo_v19_Planted_Blob_Sway.zip'
GIF = HERE / 'Koaibo_v19_Planted_Sit.gif'
PREVIEW = HERE / 'Koaibo_v19_Sit_Mass_Shift_Preview.png'
CONTACT = HERE / 'Koaibo_v19_Contact_Sheet.png'
URI = 'http://www.group-finity.com/Mascot'
NS = {'m': URI}

# Each new frame is a different soft-body deformation of the same sit pose.
# The positive sign means the top mass leans right; negative means left.
SHIFTS = {131: -2, 132: -4, 133: -6, 134: -8, 135: -10,
          136: 2, 137: 4, 138: 6, 139: 8, 140: 10}
SIT_CYCLE = [
    (124, 24),
    (131, 6), (132, 6), (133, 7), (134, 7), (135, 18),
    (134, 7), (133, 7), (132, 6), (131, 6),
    (124, 18),
    (136, 6), (137, 6), (138, 7), (139, 7), (140, 18),
    (139, 7), (138, 7), (137, 6), (136, 6),
    (124, 24),
]
BOTTOM_LOCK_START = 116


def as_png(image: Image.Image) -> bytes:
    data = io.BytesIO()
    image.save(data, 'PNG', optimize=True)
    return data.getvalue()


def find_action(root: etree._Element, name: str) -> etree._Element:
    matches = root.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS)
    assert len(matches) == 1, (name, len(matches))
    return matches[0]


def get_poses(action: etree._Element) -> list[etree._Element]:
    return action.xpath('./m:Animation/m:Pose', namespaces=NS)


def soft_shift(image: Image.Image, displacement: float) -> Image.Image:
    """Non-rigid elastic deformation with the bottom 12 pixels planted.

    Top horizontal translation eases down to 0 through the white shell.
    A small, smooth side bulge adds a squash-and-stretch impression. Sampling
    uses premultiplied RGBA so the edges do not acquire colored halos.
    """
    source = np.asarray(image.convert('RGBA'), dtype=np.float64)
    assert source.shape == (128, 128, 4)
    yy, xx = np.mgrid[0:128, 0:128].astype(np.float64)
    # The foot/base line (y >= 116) is not moved whatsoever.
    fraction = np.clip((BOTTOM_LOCK_START - yy) / (BOTTOM_LOCK_START - 44), 0, 1)
    ease = fraction * fraction * (3.0 - 2.0 * fraction)
    # A blob bending like a soft rubber-band pyramid: top of the shell moves
    # up to 10px, the base remains at its original x and y.
    dx = displacement * ease
    # Sideways slosh: mid-height body expands ~2.6%, returning to full rest
    # dimensions at both ends of the bend.
    spread = 1.0 + 0.026 * abs(displacement / 10.0) * np.sin(np.pi * fraction)
    sampled_x = 64.0 + (xx - 64.0 - dx) / spread
    coords = (yy, sampled_x)

    alpha = source[:, :, 3] / 255.0
    sampled_alpha = ndi.map_coordinates(alpha, coords, order=3,
                                        mode='constant', cval=0.0, prefilter=True)
    sampled_alpha = np.clip(sampled_alpha, 0, 1)
    out = np.zeros_like(source)
    for channel in range(3):
        premult = source[:, :, channel] * alpha
        sampled_premult = ndi.map_coordinates(premult, coords, order=3,
                                             mode='constant', cval=0.0, prefilter=True)
        out[:, :, channel] = np.divide(sampled_premult, sampled_alpha,
                                       out=np.zeros_like(sampled_alpha),
                                       where=sampled_alpha >= 0.01)
    out[:, :, 3] = sampled_alpha * 255.0
    out = np.clip(np.rint(out), 0, 255).astype('uint8')
    # Force literal byte-identical bottom rows, not just visually similar.
    # This keeps the contact patch perfectly motionless for all 21 poses.
    out[BOTTOM_LOCK_START:, :, :] = source[BOTTOM_LOCK_START:, :, :].astype('uint8')
    out[out[:, :, 3] == 0, :3] = 0
    result = Image.fromarray(out, 'RGBA')
    assert result.getbbox() and result.getbbox()[3] == 128
    return result


def edit_actions(source: bytes) -> bytes:
    root = etree.fromstring(source)
    sit = find_action(root, 'Sit')
    assert sit.get('Type') == 'Stay' and sit.get('BorderType') == 'Floor'
    animation = sit.xpath('./m:Animation', namespaces=NS)[0]
    before = get_poses(sit)
    assert len(before) == 13 and before[0].get('Image') == '/shime124.png'
    assert {p.get('ImageAnchor') for p in before} == {'64,128'}
    assert {p.get('Velocity') for p in before} == {'0,0'}
    for pose in before:
        animation.remove(pose)
    for number, ticks in SIT_CYCLE:
        etree.SubElement(animation, f'{{{URI}}}Pose', {
            'Image': f'/shime{number}.png',
            'ImageAnchor': '64,128',
            'Velocity': '0,0',
            'Duration': str(ticks),
        })
    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def verify(original_xml: bytes, changed_xml: bytes,
           old_behaviors: bytes, new_behaviors: bytes,
           images: dict[int, Image.Image]) -> None:
    original = etree.fromstring(original_xml)
    changed = etree.fromstring(changed_xml)
    assert old_behaviors == new_behaviors
    assert set(images) == set(range(1, 141))
    assert all(i.size == (128, 128) and i.mode == 'RGBA' and i.getbbox()
               for i in images.values())
    original_actions = original.xpath('//m:Action[@Name]', namespaces=NS)
    changed_actions = changed.xpath('//m:Action[@Name]', namespaces=NS)
    assert [a.get('Name') for a in original_actions] == [a.get('Name') for a in changed_actions]
    for prior in original_actions:
        name = prior.get('Name')
        if name == 'Sit':
            continue
        assert etree.tostring(prior, method='c14n') == etree.tostring(
            find_action(changed, name), method='c14n'), f'Changed unrelated action {name}'
    before, after = find_action(original, 'Sit'), find_action(changed, 'Sit')
    assert sorted(before.attrib.items()) == sorted(after.attrib.items())
    assert [(int(re.search(r'\d+', p.get('Image')).group()), int(p.get('Duration')))
            for p in get_poses(after)] == SIT_CYCLE
    assert all(p.get('ImageAnchor') == '64,128' and p.get('Velocity') == '0,0'
               for p in get_poses(after))
    used = {p.get('Image') for p in changed.xpath('//m:Pose', namespaces=NS)}
    assert used <= {f'/shime{i}.png' for i in images}
    base_pixels = np.asarray(images[124])
    for number in SHIFTS:
        candidate = np.asarray(images[number])
        assert np.array_equal(candidate[BOTTOM_LOCK_START:],
                              base_pixels[BOTTOM_LOCK_START:]), number
    print('Verified 140 RGBA images; 10 elastic lean frames; base 12 rows byte-identical;')
    print('only Sit XML changed; all poses/behaviors/other actions preserved')


def font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    try:
        return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', size)
    except OSError:
        return ImageFont.load_default()


def preview(images: dict[int, Image.Image]) -> None:
    sheet = Image.new('RGB', (1170, 451), (32, 41, 54))
    draw = ImageDraw.Draw(sheet)
    draw.text((20, 12), 'SIT — soft mass shifts, bottom planted',
              font=font(23), fill=(230, 244, 250))
    draw.text((20, 43), 'The ears and upper body sway ±10px while the last 12 rows stay fixed.',
              font=font(15), fill=(170, 196, 213))
    display = [
        (135, 'LEFT 10px'), (134, 'LEFT 8px'), (133, 'LEFT 6px'),
        (132, 'LEFT 4px'), (131, 'LEFT 2px'), (124, 'CENTER'),
        (136, 'RIGHT 2px'), (137, 'RIGHT 4px'), (138, 'RIGHT 6px'),
        (139, 'RIGHT 8px'), (140, 'RIGHT 10px'),
    ]
    for j, (number, label) in enumerate(display):
        row, col = divmod(j, 6)
        x, y = 11 + col * 193, 74 + row * 184
        draw.rounded_rectangle((x, y, x + 175, y + 173), radius=11,
                               fill=(45, 59, 74), outline=(78, 99, 115), width=1)
        sheet.paste(images[number], (x + 22, y), images[number])
        draw.text((x + 12, y + 139), label, font=font(12), fill=(220, 237, 245))
        draw.text((x + 118, y + 139), str(number), font=font(11), fill=(109, 231, 232))
    sheet.save(PREVIEW)


def make_gif(images: dict[int, Image.Image]) -> None:
    output = []
    durations = []
    for number, ticks in SIT_CYCLE:
        back = Image.new('RGBA', (384, 384), (32, 40, 54, 255))
        frame = images[number].resize((384, 384), Image.Resampling.NEAREST)
        back.alpha_composite(frame)
        output.append(back.convert('RGB'))
        durations.append(ticks * 35)
    output[0].save(GIF, format='GIF', save_all=True,
                   append_images=output[1:], duration=durations,
                   loop=0, optimize=True, disposal=2)


def contact(images: dict[int, Image.Image]) -> None:
    columns, cw, ch = 8, 151, 157
    sheet = Image.new('RGB', (columns * cw, ((max(images) + columns - 1) // columns) * ch),
                      (44, 52, 65))
    draw = ImageDraw.Draw(sheet)
    for number, image in sorted(images.items()):
        x, y = (number - 1) % columns * cw, (number - 1) // columns * ch
        sheet.paste(image, (x + 11, y + 4), image)
        draw.text((x + 11, y + 138), f'shime{number}', fill=(226, 236, 247))
    sheet.save(CONTACT)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as old:
        old_actions, behaviors = old.read('conf/actions.xml'), old.read('conf/behaviors.xml')
        existing = {i: old.read(f'shime{i}.png') for i in range(1, 131)}
        images = {i: Image.open(io.BytesIO(data)).convert('RGBA')
                  for i, data in existing.items()}
        resting = images[124]
        images.update({n: soft_shift(resting, shift) for n, shift in SHIFTS.items()})
        actions = edit_actions(old_actions)
        verify(old_actions, actions, behaviors, behaviors, images)
        preview(images)
        make_gif(images)
        contact(images)

        manifest = json.loads(old.read('sprite_manifest.json'))
        for number, shift in SHIFTS.items():
            manifest[f'shime{number}.png'] = {
                'source': 'v19 elastic body-shear based on existing sit sprite shime124',
                'top_horizontal_displacement_px': shift,
                'bottom_lock_rows': 12,
                'anchor': [64, 128],
            }
        readme = '''# Koaibo v19 — planted blob-mass sitting sway

Install: extract all shime*.png and conf/ into your Koaibo image set.
Contains all 140 sprites; keep v18 ZIP for rollback. Default faces LEFT.

This corrects v18's rigid rotation, which looked as if the whole mascot
was tipping/lifting up. The bottom of the blob is now firmly planted:

- shime124 is the same relaxed half-lidded base frame from v18.
- Ten additional images shime131–140 use a nonlinear elastic pixel warp.
- The top of the blob moves gradually 2, 4, 6, 8, 10 pixels left/right;
  the center lags behind; the last 12 image rows are byte-identical to
  neutral in every frame. The sides bulge slightly in the middle.
- A 21-pose Sit loop eases gently left to center to right with longer holds
  at each extreme. All poses use ImageAnchor=64,128 and Velocity=0,0.

The old angle-rotated sitting frames 125–130 remain in the complete pack for
compatibility, but Sit no longer references them. Every original PNG from
v18 remains byte-identical. Only the Sit action changed; the rest of
actions.xml, all previous animations and cloning, plus behaviors.xml, are
unchanged. All action images and XML references validate.

In-app playback has not been tested. GIF speed is illustrative.
Previews: previews/planted_sit.gif, previews/sit_mass_shift.png.
Builder: source_art/build_koaibo_v19.py.
'''
        updates = {f'shime{i}.png': as_png(images[i]) for i in SHIFTS}
        updates.update({
            'conf/actions.xml': actions,
            'README_V19.md': readme.encode('utf-8'),
            'sprite_manifest.json': json.dumps(manifest, indent=2).encode('utf-8'),
            'previews/contact_sheet.png': CONTACT.read_bytes(),
            'previews/planted_sit.gif': GIF.read_bytes(),
            'previews/sit_mass_shift.png': PREVIEW.read_bytes(),
            'source_art/build_koaibo_v19.py': Path(__file__).read_bytes(),
        })
        remove = {'README_V18.md', 'previews/sit_sway_storyboard.png', 'previews/sit_sway.gif'}
        with zipfile.ZipFile(OUTPUT, 'w', compression=zipfile.ZIP_DEFLATED,
                             compresslevel=7) as target:
            for name in old.namelist():
                if name not in updates and name not in remove:
                    target.writestr(name, old.read(name))
            for name, data in sorted(updates.items()):
                target.writestr(name, data)

    with zipfile.ZipFile(OUTPUT) as package:
        assert package.testzip() is None
        assert len(package.namelist()) == len(set(package.namelist()))
        assert sum(bool(re.fullmatch(r'shime\d+\.png', n)) for n in package.namelist()) == 140
        assert package.read('conf/behaviors.xml') == behaviors
        assert all(package.read(f'shime{n}.png') == existing[n] for n in range(1, 131))
    print(f'Built {OUTPUT.name} ({OUTPUT.stat().st_size:,} bytes)')
    print('Previews:', PREVIEW.name, GIF.name, CONTACT.name)


if __name__ == '__main__':
    main()
