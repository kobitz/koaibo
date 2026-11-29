#!/usr/bin/env python3
"""Build Koaibo v20: losslessly deduplicate sprites and catalog unique leftovers.

The source v19 ZIP is never modified. Exact pixel matches alone are removed;
all distinct art is retained, including unreferenced poses for future actions.
"""

from __future__ import annotations

import io
import json
import re
import zipfile
from collections import Counter, defaultdict
from hashlib import sha256
from pathlib import Path

from lxml import etree
from PIL import Image, ImageDraw, ImageFont


HERE = Path(__file__).resolve().parent
SOURCE = HERE / 'Koaibo_v19_Planted_Blob_Sway.zip'
OUTPUT = HERE / 'Koaibo_v20_Deduplicated_and_Reuse_Catalog.zip'
CATALOG = HERE / 'Koaibo_v20_Reuse_Candidates.png'
CONTACT = HERE / 'Koaibo_v20_Contact_Sheet.png'
REPORT = HERE / 'Koaibo_v20_Sprite_Audit.md'
URI = 'http://www.group-finity.com/Mascot'
NS = {'m': URI}

IDEAS = [
    ('Look-around / shy peek', [6, 11, 13, 33, 58, 59, 61, 82, 83, 84, 85],
     'A short turn toward the cursor or an edge, then face forward again.'),
    ('Sleepy flatten / elastic recovery', [38, 39, 41, 62, 66, 67, 69, 70],
     'A slow squash-and-stretch, or a dazed wobble after a heavy landing.'),
    ('Expressive idle / division', [42, 44, 68, 111],
     'Happy chirp, excited lobe wiggle, or a brief post-division smile.'),
    ('Tumble / ceiling transition', [63, 64],
     'A rolling recovery or a smooth face-orientation change while clinging.'),
    ('Curious head tilt', [125, 126, 127, 128, 129, 130],
     'Reuse v18 rigid tilt frames as a rare inquisitive reaction, never Sit.'),
]


def font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    try:
        return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', size)
    except OSError:
        return ImageFont.load_default()


def load_images(prior: zipfile.ZipFile) -> tuple[dict[int, bytes], dict[int, Image.Image]]:
    original = {}
    frames = {}
    for path in prior.namelist():
        matched = re.fullmatch(r'shime(\d+)\.png', path)
        if matched:
            number = int(matched.group(1))
            original[number] = prior.read(path)
            frames[number] = Image.open(io.BytesIO(original[number])).convert('RGBA')
    assert set(original) == set(range(1, 141)), 'Unexpected source sprite inventory'
    assert all(image.size == (128, 128) for image in frames.values())
    return original, frames


def pose_uses(xml: bytes) -> Counter[int]:
    root = etree.fromstring(xml)
    uses: Counter[int] = Counter()
    for pose in root.xpath('//m:Pose', namespaces=NS):
        matched = re.fullmatch(r'/shime(\d+)\.png', pose.get('Image', ''))
        assert matched, pose.get('Image')
        uses[int(matched.group(1))] += 1
    return uses


def deduplicate(frames: dict[int, Image.Image], uses: Counter[int]
                ) -> tuple[set[int], dict[int, int], list[list[int]]]:
    by_pixel_hash: dict[str, list[int]] = defaultdict(list)
    for number, image in sorted(frames.items()):
        by_pixel_hash[sha256(image.tobytes()).hexdigest()].append(number)
    kept = set()
    aliases = {}
    groups = []
    for members in by_pixel_hash.values():
        # Prefer a sprite already used by many actions. This avoids altering
        # as many XML references as possible. Tie -> lowest original number.
        canonical = max(members, key=lambda i: (uses[i], -i))
        kept.add(canonical)
        if len(members) > 1:
            groups.append(sorted(members))
        for number in members:
            if number != canonical:
                assert frames[number].tobytes() == frames[canonical].tobytes()
                aliases[number] = canonical
    assert len(kept) == 106 and len(aliases) == 34
    assert all(aliases[n] in kept and n not in kept for n in aliases)
    return kept, aliases, sorted(groups, key=lambda x: x[0])


def remap_actions(old_xml: bytes, aliases: dict[int, int]) -> bytes:
    root = etree.fromstring(old_xml)
    for pose in root.xpath('//m:Pose', namespaces=NS):
        matched = re.fullmatch(r'/shime(\d+)\.png', pose.get('Image'))
        assert matched
        old_number = int(matched.group(1))
        if old_number in aliases:
            pose.set('Image', f'/shime{aliases[old_number]}.png')
    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def orphan_actions(actions: bytes, behaviors: bytes) -> list[str]:
    a, b = etree.fromstring(actions), etree.fromstring(behaviors)
    named = {action.get('Name'): action
             for action in a.xpath('//m:Action[@Name]', namespaces=NS)}
    behavior_roots = {behavior.get('Name') for behavior in b.xpath('//m:Behavior', namespaces=NS)}
    adjacency = {name: {ref.get('Name') for ref in action.xpath('.//m:ActionReference', namespaces=NS)}
                 for name, action in named.items()}
    reachable = set(named) & behavior_roots
    pending = list(reachable)
    while pending:
        for adjacent in adjacency.get(pending.pop(), ()):
            if adjacent in named and adjacent not in reachable:
                reachable.add(adjacent)
                pending.append(adjacent)
    return sorted(set(named) - reachable)


def validate(old_actions: bytes, new_actions: bytes, behaviors: bytes,
             existing_images: dict[int, bytes], kept: set[int],
             aliases: dict[int, int]) -> None:
    old, new = etree.fromstring(old_actions), etree.fromstring(new_actions)
    before = old.xpath('//m:Pose', namespaces=NS)
    after = new.xpath('//m:Pose', namespaces=NS)
    assert len(before) == len(after) == 193
    for previous, updated in zip(before, after):
        previous_n = int(re.search(r'\d+', previous.get('Image')).group())
        expected_n = aliases.get(previous_n, previous_n)
        assert updated.get('Image') == f'/shime{expected_n}.png'
        assert expected_n in kept
        for attr in ('ImageAnchor', 'Velocity', 'Duration', 'Condition'):
            assert previous.get(attr) == updated.get(attr), (previous_n, attr)

    # All of the edits are exact Image filename substitutions, not animation
    # modifications. Reversing those aliases must reproduce the XML tree.
    original_poses = list(old.xpath('//m:Pose', namespaces=NS))
    new_poses = list(new.xpath('//m:Pose', namespaces=NS))
    for prior_pose, changed_pose in zip(original_poses, new_poses):
        changed_pose.set('Image', prior_pose.get('Image'))
    assert etree.tostring(old, method='c14n') == etree.tostring(new, method='c14n')
    assert len(kept) == 106 and len(aliases) == 34
    assert all(re.fullmatch(r'shime\d+\.png', name) for name in existing_images_as_names(existing_images))
    print('Validated exact pixel identity for 34 removals, 5 XML image rewrites,')
    print('193 preserved poses, 106 kept sprites, and all unchanged action definitions')


def existing_images_as_names(images: dict[int, bytes]) -> set[str]:
    return {f'shime{n}.png' for n in images}


def draw_catalog(frames: dict[int, Image.Image], unused: set[int]) -> None:
    assert sum(len(numbers) for _, numbers, _ in IDEAS) == len(unused) == 31
    assert {i for _, numbers, _ in IDEAS for i in numbers} == unused
    columns, tile_w, tile_h = 6, 170, 158
    total_rows = sum((len(numbers) + columns - 1) // columns for _, numbers, _ in IDEAS)
    section_h = 60
    canvas_h = 50 + len(IDEAS) * section_h + total_rows * tile_h + 17
    sheet = Image.new('RGB', (columns * tile_w, canvas_h), (34, 43, 56))
    draw = ImageDraw.Draw(sheet)
    draw.text((17, 13), '31 unique, currently unreferenced Koaibo sprites — potential uses',
              font=font(19), fill=(233, 243, 251))
    y = 49
    for heading, numbers, description in IDEAS:
        draw.text((17, y), heading, font=font(17), fill=(110, 234, 234))
        draw.text((17, y + 25), description, font=font(12), fill=(180, 204, 220))
        y += section_h
        for j, n in enumerate(numbers):
            row, col = divmod(j, columns)
            x0, y0 = col * tile_w + 9, y + row * tile_h
            draw.rounded_rectangle((x0, y0, x0 + tile_w - 18, y0 + tile_h - 8),
                                   radius=10, fill=(46, 57, 72))
            sheet.paste(frames[n], (x0 + 12, y0 + 2), frames[n])
            draw.text((x0 + 12, y0 + 132), f'shime{n}',
                      font=font(13), fill=(217, 235, 244))
        y += ((len(numbers) + columns - 1) // columns) * tile_h
    sheet.save(CATALOG)


def draw_contact(frames: dict[int, Image.Image], kept: set[int]) -> None:
    numbers = sorted(kept)
    columns, tile_w, tile_h = 8, 151, 157
    sheet = Image.new('RGB', (columns * tile_w, ((len(numbers) + columns - 1) // columns) * tile_h),
                      (44, 52, 65))
    draw = ImageDraw.Draw(sheet)
    for j, n in enumerate(numbers):
        x0, y0 = (j % columns) * tile_w, (j // columns) * tile_h
        sheet.paste(frames[n], (x0 + 11, y0 + 4), frames[n])
        draw.text((x0 + 11, y0 + 138), f'shime{n}', fill=(225, 237, 246))
    sheet.save(CONTACT)


def make_report(kept: set[int], aliases: dict[int, int], groups: list[list[int]],
                uses_before: Counter[int], uses_after: Counter[int],
                orphaned: list[str]) -> str:
    unused = kept - set(uses_after)
    lines = [
        '# Koaibo v20 — duplicate cleanup and reuse audit',
        '',
        'All 140 v19 sprites were compared by decoded 128×128 RGBA pixels.',
        '**34 pixel-identical duplicate files were removed**, retaining exactly',
        'one canonical copy from each duplicate group. The pack now contains',
        f'**{len(kept)} distinct sprites** ({len(uses_after)} referenced,',
        f'{len(unused)} distinct but unreferenced).',
        '',
        'Only five Pose Image paths in `conf/actions.xml` needed updating:',
        '',
    ]
    remapped_used = sorted((n, replacement) for n, replacement in aliases.items() if uses_before[n])
    assert len(remapped_used) == 5
    for old, new in remapped_used:
        lines.append(f'- `shime{old}.png` → `shime{new}.png` ({uses_before[old]} Pose references)')
    lines += [
        '',
        'ImageAnchor, Velocity, Duration, all action/behavior names, action',
        'routing and `conf/behaviors.xml` remain unchanged. No frames are',
        'renumbered; numeric gaps are intentional and safe for XML image paths.',
        '',
        '## Complete lossless duplicate groups',
        '',
    ]
    for group in groups:
        preferred = next(n for n in group if n in kept)
        removed = ', '.join(f'{n}' for n in group if n != preferred)
        lines.append(f'- Keep `shime{preferred}`; remove `{removed}` from group {group}')
    lines += [
        '',
        '## Distinct unused sprites and suggested future actions',
        '',
    ]
    for heading, numbers, idea in IDEAS:
        lines += [f'### {heading}', '',
                  'Frames: ' + ', '.join(f'`shime{n}`' for n in numbers), '', idea, '']
    lines += [
        '## Action reachability',
        '',
        'Starting from every named behavior and following all nested XML',
        f'ActionReferences, {len(orphaned)} named action definitions are orphans:',
    ]
    for name in orphaned:
        lines.append(f'- `{name}`')
    lines += [
        '',
        'These are disconnected from the normal behavior/action-reference graph,',
        'but left intact since external calls or future behaviors might use them.',
        'All other named action definitions are reachable from at least one',
        'behavior definition. This is a structural graph check, not a runtime',
        'claim that all behavior conditions will be satisfied.',
        '',
        '## Installation',
        '',
        'Extract this pack into a **new/empty mascot folder**. Overlaying onto',
        'the existing v19 folder will NOT remove old duplicate files.',
        'Frame numbers now have gaps. Every XML Pose path was checked, but',
        'if your custom fork loads all names consecutively, verify that loader.',
        'Keep v19 as a complete rollback archive.',
        '',
        'Art that differs by even one pixel is preserved. In particular, the',
        '10 small deformation steps of Sit are intentionally not merged.',
        'Animations were not played in the Shimeji runtime after repackaging.',
        '',
    ]
    return '\n'.join(lines)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as prior:
        old_actions = prior.read('conf/actions.xml')
        behaviors = prior.read('conf/behaviors.xml')
        originals, frames = load_images(prior)
        before_uses = pose_uses(old_actions)
        kept, aliases, groups = deduplicate(frames, before_uses)
        actions = remap_actions(old_actions, aliases)
        after_uses = pose_uses(actions)
        validate(old_actions, actions, behaviors, originals, kept, aliases)
        unused = kept - set(after_uses)
        assert len(unused) == 31
        orphaned = orphan_actions(actions, behaviors)
        assert orphaned == ['PullUpShimeji2', 'SitAndLookUp']
        draw_catalog(frames, unused)
        draw_contact(frames, kept)
        REPORT.write_text(make_report(kept, aliases, groups, before_uses,
                                      after_uses, orphaned), encoding='utf-8')

        manifest = json.loads(prior.read('sprite_manifest.json'))
        for dropped in aliases:
            manifest.pop(f'shime{dropped}.png', None)
        assert set(manifest) == {f'shime{i}.png' for i in kept}
        alias_manifest = {
            'duplicate_definition': 'identical decoded 128x128 RGBA pixels',
            'removed_count': len(aliases),
            'canonical_map': {f'shime{n}.png': f'shime{other}.png'
                              for n, other in sorted(aliases.items())},
        }
        updates = {
            'conf/actions.xml': actions,
            'README_V20.md': REPORT.read_bytes(),
            'sprite_manifest.json': json.dumps(manifest, indent=2).encode('utf-8'),
            'sprite_dedup_aliases.json': json.dumps(alias_manifest, indent=2).encode('utf-8'),
            'previews/contact_sheet.png': CONTACT.read_bytes(),
            'previews/unused_unique_catalog.png': CATALOG.read_bytes(),
            'source_art/build_koaibo_v20.py': Path(__file__).read_bytes(),
        }
        dropped_files = {f'shime{i}.png' for i in aliases} | {'README_V19.md'}
        with zipfile.ZipFile(OUTPUT, 'w', compression=zipfile.ZIP_DEFLATED,
                             compresslevel=7) as target:
            for path in prior.namelist():
                if path not in updates and path not in dropped_files:
                    target.writestr(path, prior.read(path))
            for path, value in sorted(updates.items()):
                target.writestr(path, value)

    with zipfile.ZipFile(OUTPUT) as new:
        assert new.testzip() is None
        assert len(new.namelist()) == len(set(new.namelist()))
        contained = {int(re.fullmatch(r'shime(\d+)\.png', path).group(1))
                     for path in new.namelist() if re.fullmatch(r'shime\d+\.png', path)}
        assert contained == kept
        assert new.read('conf/behaviors.xml') == behaviors
        for number in kept:
            assert new.read(f'shime{number}.png') == originals[number]
        assert set(pose_uses(new.read('conf/actions.xml'))) <= contained

    print(f'Built {OUTPUT.name}: {len(kept)} unique sprites, {len(aliases)} removed, '
          f'{len(after_uses)} referenced, {len(unused)} unused unique')
    print(f'Output size {OUTPUT.stat().st_size:,} bytes (v19: {SOURCE.stat().st_size:,})')
    print('Catalog:', CATALOG.name, 'report:', REPORT.name, 'contact:', CONTACT.name)


if __name__ == '__main__':
    main()
