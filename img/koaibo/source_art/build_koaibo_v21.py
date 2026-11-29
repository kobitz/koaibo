#!/usr/bin/env python3
"""Koaibo v21: compact numbering, a head-pat hotspot, and six idle/move behaviors.

Reuses v20 art, adds deterministic 128px sprite transforms, then remaps ALL
runtime sprite Pose paths to consecutive names shime1..shimeN. Keeps a reverse
lookup JSON so historical frame numbers are never lost.
"""

from __future__ import annotations

import copy
import io
import json
import math
import re
import zipfile
from collections import defaultdict
from hashlib import sha256
from pathlib import Path

from lxml import etree
from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parent
SOURCE = ROOT / 'Koaibo_v20_Deduplicated_and_Reuse_Catalog.zip'
OUTPUT = ROOT / 'Koaibo_v21_Renumbered_New_Behaviors.zip'
PREVIEW = ROOT / 'Koaibo_v21_New_Animations.png'
HOTSPOT_PREVIEW = ROOT / 'Koaibo_v21_Head_Hotspot.png'
CONTACT = ROOT / 'Koaibo_v21_Contact_Sheet.png'
MAP_FILE = ROOT / 'Koaibo_v21_Sprite_Renumber_Map.json'
URI = 'http://www.group-finity.com/Mascot'
NS = {'m': URI}
POSE_TAG = f'{{{URI}}}Pose'

ACTIVITY_SPECS = {
    'SleepyFlatten': 7,
    'ExcitedHappyBounce': 8,
    'PeekAround': 8,
    'CuriousTilt': 9,
    'RollLeft': 6,
    'RollRight': 6,
}
SIT_HOTSPOT_ACTIONS = (
    'Stand', 'Sit', 'SitAndLookUp', 'SitAndLookAtMouse',
    'SitWithLegsUp', 'SitWithLegsDown', 'SitAndDangleLegs',
)


def as_png(image: Image.Image) -> bytes:
    handle = io.BytesIO()
    image.save(handle, 'PNG', optimize=True)
    return handle.getvalue()


def font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    try:
        return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', size)
    except OSError:
        return ImageFont.load_default()


def action(root: etree._Element, name: str) -> etree._Element:
    found = root.xpath(f'//m:Action[@Name="{name}"]', namespaces=NS)
    assert len(found) == 1, (name, len(found))
    return found[0]


def poses(act: etree._Element) -> list[etree._Element]:
    return act.xpath('./m:Animation/m:Pose', namespaces=NS)


def crop_normalized(src: Image.Image, target_height: int = 86,
                    bottom_gap: int = 0, force_width: int | None = None) -> Image.Image:
    """Uniformly normalize posture height, then bottom-center anchor."""
    source = src.convert('RGBA')
    bounds = source.getbbox()
    assert bounds
    cut = source.crop(bounds)
    if force_width:
        scale = min(force_width / cut.width, target_height / cut.height)
    else:
        scale = target_height / cut.height
    w, h = round(cut.width * scale), round(cut.height * scale)
    assert w <= 123 and h <= 122
    cut = cut.resize((w, h), Image.Resampling.LANCZOS)
    frame = Image.new('RGBA', (128, 128))
    frame.alpha_composite(cut, ((128 - w) // 2, 128 - h - bottom_gap))
    return frame


def reshaped(src: Image.Image, width: int, height: int,
             bottom_gap: int = 0) -> Image.Image:
    source = src.convert('RGBA')
    body = source.crop(source.getbbox())
    assert width <= 123 and height + bottom_gap <= 122
    scaled = body.resize((width, height), Image.Resampling.LANCZOS)
    frame = Image.new('RGBA', (128, 128))
    frame.alpha_composite(scaled, ((128 - width) // 2, 128 - height - bottom_gap))
    return frame


def rotated_body(src: Image.Image, degrees: int) -> Image.Image:
    body = src.convert('RGBA').crop(src.getbbox())
    turned = body.rotate(degrees, resample=Image.Resampling.BICUBIC, expand=True)
    cropped = turned.crop(turned.getbbox())
    assert cropped.width <= 128 and cropped.height <= 128, (degrees, cropped.size)
    frame = Image.new('RGBA', (128, 128))
    frame.alpha_composite(cropped, ((128 - cropped.width) // 2, 128 - cropped.height))
    return frame


def add_pose(animation: etree._Element, number: int, ticks: int,
             velocity: str = '0,0', anchor: str = '64,128') -> etree._Element:
    assert ticks > 0
    return etree.SubElement(animation, POSE_TAG, {
        'Image': f'/shime{number}.png',
        'ImageAnchor': anchor,
        'Velocity': velocity,
        'Duration': str(ticks),
    })


def add_animation_action(action_list: etree._Element, name: str,
                         sequence: list[tuple[int, int]],
                         action_type: str = 'Animate',
                         velocity: str = '0,0') -> etree._Element:
    a = etree.SubElement(action_list, f'{{{URI}}}Action', {
        'Name': name, 'Type': action_type, 'BorderType': 'Floor'
    })
    animation = etree.SubElement(a, f'{{{URI}}}Animation')
    for number, ticks in sequence:
        add_pose(animation, number, ticks, velocity=velocity)
    return a


def new_sequence_action(action_list: etree._Element, name: str,
                        refs: list[tuple[str, dict[str, str]]]) -> etree._Element:
    a = etree.SubElement(action_list, f'{{{URI}}}Action', {
        'Name': name, 'Type': 'Sequence', 'Loop': 'false'
    })
    for ref_name, kwargs in refs:
        etree.SubElement(a, f'{{{URI}}}ActionReference', {'Name': ref_name, **kwargs})
    return a


def build_new_art(existing: dict[int, Image.Image]
                  ) -> tuple[dict[int, Image.Image], dict[str, list[int]], dict[int, str]]:
    additions: dict[int, Image.Image] = {}
    groups: dict[str, list[int]] = defaultdict(list)
    descriptions: dict[int, str] = {}
    pending = 141

    def allocate(img: Image.Image, label: str, description: str) -> int:
        nonlocal pending
        n = pending
        pending += 1
        assert img.mode == 'RGBA' and img.size == (128, 128) and img.getbbox()
        additions[n] = img
        groups[label].append(n)
        descriptions[n] = description
        return n

    # Profile images from early source sheets floated above the floor and were
    # 20–30% smaller than the current mascot. They now all have height ~86px
    # and the same bottom-center registration as shime1.
    peek = {}
    for src in [33, 6, 11, 13, 58, 59, 61]:
        peek[src] = allocate(crop_normalized(existing[src], 86), 'peek',
                             f'size-corrected, floor-anchored shime{src} profile')

    # Dedicated cheerful squash-and-bounce poses; no clone/division lobes.
    happy_base = crop_normalized(existing[44], 87)
    joy = {
        'base': allocate(happy_base, 'happy_bounce', 'full-size delighted expression'),
        'compress': allocate(reshaped(happy_base, 108, 70), 'happy_bounce', 'pre-hop squash'),
        'launch': allocate(reshaped(happy_base, 94, 94, 4), 'happy_bounce', 'elastic launch'),
        'peak': allocate(crop_normalized(existing[68], 88, bottom_gap=13),
                         'happy_bounce', 'tilted delighted airborne peak'),
        'land': allocate(reshaped(happy_base, 111, 68), 'happy_bounce', 'soft landing squash'),
    }

    # A full continuous revolution with the same physical body throughout.
    # All frames share exactly the same anchor and art scale.
    roll_source = crop_normalized(existing[1], 83)
    roll = [allocate(rotated_body(roll_source, angle), 'roll',
                     f'counterclockwise roll {angle} degrees')
            for angle in range(0, 360, 30)]

    # A transition between relaxed upright and intentionally flattened sleep.
    flat_entry = allocate(crop_normalized(existing[41], 74), 'sleepy_flatten',
                          'slow sleepy squash transition, normalized height')
    assert len(additions) == 7 + 5 + 12 + 1 == 25
    groups['peek_order'] = [peek[n] for n in [33, 6, 11, 58, 59, 61, 13]]
    groups['happy_order'] = [joy[n] for n in ('base', 'compress', 'launch', 'peak', 'land')]
    groups['roll_order'] = roll
    groups['flatten_entry'] = [flat_entry]
    return additions, groups, descriptions


def edit_actions(source: bytes, groups: dict[str, list[int]]) -> bytes:
    root = etree.fromstring(source)
    lists = root.xpath('./m:ActionList', namespaces=NS)
    assert len(lists) >= 1
    main = lists[0]

    # Host-supplied Hornet sample has Hotspot below the animation's Poses,
    # with Behavior pointing to a frequency-0 hidden Behavior definition.
    for name in SIT_HOTSPOT_ACTIONS:
        for animation in action(root, name).xpath('./m:Animation', namespaces=NS):
            assert not animation.xpath('./m:Hotspot', namespaces=NS), name
            sequence = animation.xpath('./m:Pose', namespaces=NS)
            assert sequence
            anchor_y = int(sequence[0].get('ImageAnchor').split(',')[1])
            assert {p.get('ImageAnchor') for p in sequence} == {f'64,{anchor_y}'}
            y = 44 - (128 - anchor_y)
            etree.SubElement(animation, f'{{{URI}}}Hotspot', {
                'Shape': 'Ellipse',
                'Origin': f'38,{y}',
                'Size': '52,27',
                'Behavior': 'HeadPat',
            })

    flat = groups['flatten_entry'][0]
    add_animation_action(main, 'SleepyFlatten', [
        (3, 20), (flat, 15), (69, 24), (70, 34),
        (69, 22), (flat, 15), (3, 20), (1, 16)
    ])

    cheer = groups['happy_order']
    add_animation_action(main, 'ExcitedHappyBounce', [
        (4, 8), (cheer[0], 10), (cheer[1], 7), (cheer[2], 6),
        (cheer[3], 10), (cheer[2], 6), (cheer[4], 8),
        (cheer[0], 10), (1, 14)
    ])

    peek = groups['peek_order']
    add_animation_action(main, 'PeekAround', [
        (1, 17), (peek[0], 12), (peek[1], 12),
        (peek[2], 13), (peek[3], 14), (peek[4], 14),
        (peek[5], 14), (peek[6], 18), (peek[2], 12),
        (peek[1], 12), (peek[0], 12), (1, 17)
    ])

    add_animation_action(main, 'CuriousTilt', [
        (124, 14), (125, 7), (126, 7), (127, 17),
        (126, 7), (125, 7), (124, 18),
        (128, 7), (129, 7), (130, 17),
        (129, 7), (128, 7), (124, 24),
    ])

    # Roll is an actual moving action, not a stationary sprite spin. The
    # original/default image faces left. `Look` mirrors it for moving right.
    add_animation_action(main, 'RollMove', [(n, 4) for n in groups['roll_order']],
                         action_type='Move', velocity='-5,0')
    new_sequence_action(main, 'RollLeft', [
        ('Look', {'LookRight': 'false'}),
        ('RollMove', {'TargetX': '${mascot.anchor.x - 240}'}),
        ('Bouncing', {}),
    ])
    new_sequence_action(main, 'RollRight', [
        ('Look', {'LookRight': 'true'}),
        ('RollMove', {'TargetX': '${mascot.anchor.x + 240}'}),
        ('Bouncing', {}),
    ])

    # Add new happy reactions to this Select action to extend the hotspot's
    # pool in future. First condition has 50% chance; second is fallback.
    selector = etree.SubElement(main, f'{{{URI}}}Action', {
        'Name': 'HeadPat', 'Type': 'Select'
    })
    etree.SubElement(selector, f'{{{URI}}}ActionReference', {
        'Name': 'Happy', 'Condition': '${Math.random() < 0.5}'
    })
    etree.SubElement(selector, f'{{{URI}}}ActionReference', {
        'Name': 'ExcitedHappyBounce'
    })

    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def edit_behaviors(source: bytes) -> bytes:
    root = etree.fromstring(source)
    behavior_lists = root.xpath('./m:BehaviorList', namespaces=NS)
    assert len(behavior_lists) == 1
    parent = behavior_lists[0]
    existing = {e.get('Name') for e in root.xpath('//m:Behavior', namespaces=NS)}
    for name, frequency in ACTIVITY_SPECS.items():
        assert name not in existing
        etree.SubElement(parent, f'{{{URI}}}Behavior', {
            'Name': name, 'Frequency': str(frequency),
            'Condition': '#{mascot.environment.floor.isOn(mascot.anchor)}'
        })
    assert 'HeadPat' not in existing
    etree.SubElement(parent, f'{{{URI}}}Behavior', {
        'Name': 'HeadPat', 'Frequency': '0', 'Hidden': 'true',
        'Condition': '#{mascot.environment.floor.isOn(mascot.anchor)}',
    })
    return etree.tostring(root, encoding='UTF-8', xml_declaration=True)


def renumber(actions: bytes, old_frames: dict[int, Image.Image],
             new_frames: dict[int, Image.Image]
             ) -> tuple[bytes, dict[int, int], dict[int, Image.Image]]:
    all_frames = {**old_frames, **new_frames}
    ordered = sorted(all_frames)
    mapping = {old: new for new, old in enumerate(ordered, start=1)}
    assert set(mapping.values()) == set(range(1, len(all_frames) + 1))
    root = etree.fromstring(actions)
    for pose in root.xpath('//m:Pose', namespaces=NS):
        matched = re.fullmatch(r'/shime(\d+)\.png', pose.get('Image', ''))
        assert matched, pose.get('Image')
        old_id = int(matched.group(1))
        assert old_id in mapping
        pose.set('Image', f'/shime{mapping[old_id]}.png')
    return (etree.tostring(root, encoding='UTF-8', xml_declaration=True),
            mapping, {mapping[n]: im for n, im in all_frames.items()})


def validate(old_actions: bytes, old_behaviors: bytes,
             actions: bytes, behaviors: bytes,
             mapping: dict[int, int], frames: dict[int, Image.Image],
             old_count: int) -> None:
    prior, final = etree.fromstring(old_actions), etree.fromstring(actions)
    prior_b, final_b = etree.fromstring(old_behaviors), etree.fromstring(behaviors)
    assert set(frames) == set(range(1, len(frames)+1))
    assert old_count == 106 and len(frames) == 131
    assert all(im.mode == 'RGBA' and im.size == (128, 128) and im.getbbox()
               for im in frames.values())
    used = [p.get('Image') for p in final.xpath('//m:Pose', namespaces=NS)]
    assert all(re.fullmatch(r'/shime\d+\.png', name) for name in used)
    assert set(used) <= {f'/shime{i}.png' for i in frames}
    # Original actions' poses and reference semantics survive the migration.
    for before in prior.xpath('//m:Action[@Name]', namespaces=NS):
        after = action(final, before.get('Name'))
        assert before.attrib == after.attrib, before.get('Name')
        prior_poses = before.xpath('.//m:Pose', namespaces=NS)
        new_poses = after.xpath('.//m:Pose', namespaces=NS)
        assert len(prior_poses) == len(new_poses), before.get('Name')
        for b, a in zip(prior_poses, new_poses):
            old_num = int(re.search(r'shime(\d+)', b.get('Image')).group(1))
            assert a.get('Image') == f'/shime{mapping[old_num]}.png'
            for attr in ('ImageAnchor', 'Velocity', 'Duration', 'Condition'):
                assert b.get(attr) == a.get(attr), (before.get('Name'),attr)
        # Old action sequences must retain all their existing references.
        prior_refs = [(p.get('Name'),tuple(sorted(p.attrib.items())))
                      for p in before.xpath('.//m:ActionReference', namespaces=NS)]
        new_refs = [(p.get('Name'),tuple(sorted(p.attrib.items())))
                    for p in after.xpath('.//m:ActionReference', namespaces=NS)]
        assert prior_refs == new_refs, before.get('Name')
    old_b_names = [b.get('Name') for b in prior_b.xpath('//m:Behavior', namespaces=NS)]
    new_b_names = [b.get('Name') for b in final_b.xpath('//m:Behavior', namespaces=NS)]
    assert new_b_names[:len(old_b_names)] == old_b_names
    assert set(new_b_names)-set(old_b_names) == set(ACTIVITY_SPECS) | {'HeadPat'}
    for old_b in prior_b.xpath('//m:Behavior', namespaces=NS):
        matches = final_b.xpath(f'//m:Behavior[@Name="{old_b.get("Name")}"]', namespaces=NS)
        assert len(matches)==1 and etree.tostring(old_b,method='c14n')==etree.tostring(matches[0],method='c14n')
    for name in SIT_HOTSPOT_ACTIONS:
        animations = action(final, name).xpath('./m:Animation', namespaces=NS)
        for animation in animations:
            h = animation.xpath('./m:Hotspot',namespaces=NS)
            assert len(h)==1 and h[0].get('Behavior')=='HeadPat'
            assert h[0].get('Shape')=='Ellipse'
    for name in [*ACTIVITY_SPECS, 'HeadPat']:
        assert action(final,name) is not None
    refs = [r.get('Name') for r in final.xpath('//m:ActionReference', namespaces=NS)]
    all_action_names = {a.get('Name') for a in final.xpath('//m:Action[@Name]',namespaces=NS)}
    assert set(refs) <= all_action_names
    assert len({sha256(im.tobytes()).hexdigest() for im in frames.values()}) == len(frames), 'Duplicate pixel art introduced'
    print(f'Validated {len(frames)} consecutive uniquely rendered images and all XML Pose refs;')
    print('all 107 legacy actions and 73 behaviors preserved, seven clickable idle states,')
    print('six visible new behaviors, HeadPat selection and 25 new art frames')


def contact(frames: dict[int, Image.Image]) -> None:
    columns, cw, ch = 8, 151, 157
    sheet = Image.new('RGB', (columns*cw, ((len(frames)+columns-1)//columns)*ch),
                      (44,52,65))
    draw = ImageDraw.Draw(sheet)
    for n, image in sorted(frames.items()):
        x, y = (n-1)%columns*cw, (n-1)//columns*ch
        sheet.paste(image,(x+11,y+4),image)
        draw.text((x+11,y+138),f'shime{n}',fill=(222,238,246))
    sheet.save(CONTACT)


def new_animation_preview(frames: dict[int, Image.Image], actions: bytes) -> None:
    root = etree.fromstring(actions)
    rows = [
        ('Sleepy flatten','SleepyFlatten'),
        ('Excited happy bounce','ExcitedHappyBounce'),
        ('Look / peek','PeekAround'),
        ('Curious head tilt','CuriousTilt'),
        ('Rolling (first 8 of 12)','RollMove'),
    ]
    cw, left, row_h, columns = 145, 174, 160, 8
    sheet = Image.new('RGB', (left+cw*columns+15, row_h*len(rows)+20),
                      (32,41,54))
    draw = ImageDraw.Draw(sheet)
    for row,(label,name) in enumerate(rows):
        y=row*row_h+6
        draw.text((14,y+51),label,font=font(16),fill=(233,243,251))
        poses_list=action(root,name).xpath('./m:Animation/m:Pose',namespaces=NS)
        for i,pose in enumerate(poses_list[:8]):
            n=int(re.search(r'\d+',pose.get('Image')).group())
            x=left+i*cw
            sheet.paste(frames[n],(x+6,y),frames[n])
            draw.text((x+7,y+125),f'{n}  {pose.get("Duration")}t',
                      font=font(12),fill=(153,210,226))
    sheet.save(PREVIEW)


def hotspot_preview(frames: dict[int, Image.Image], mapping: dict[int,int]) -> None:
    sheet = Image.new('RGB',(620,224),(32,41,54))
    draw=ImageDraw.Draw(sheet)
    draw.text((16,9),'CLICKABLE HEAD REGION — Stand and Sit',font=font(19),fill=(231,243,250))
    for j,old_number in enumerate([1,124]):
        x=55+j*290
        y=45
        image=frames[mapping[old_number]]
        large=image.resize((256,256),Image.Resampling.NEAREST)
        # Crop the top part to make the hotspot easy to inspect.
        sheet.paste(large.crop((0,35,256,187)),(x,y),large.crop((0,35,256,187)))
        # Transform [38,44,52,27] from source coordinates after cropping.
        draw.ellipse((x+76,y+88-35,x+180,y+142-35),outline=(100,243,234),width=3)
        draw.text((x+51,y+157),'STAND' if j==0 else 'SIT',font=font(14),fill=(207,232,241))
    sheet.save(HOTSPOT_PREVIEW)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as prior:
        existing_bytes = {int(re.fullmatch(r'shime(\d+)\.png',n).group(1)):prior.read(n)
                          for n in prior.namelist() if re.fullmatch(r'shime\d+\.png',n)}
        assert len(existing_bytes)==106
        existing_frames={n:Image.open(io.BytesIO(raw)).convert('RGBA')
                         for n,raw in existing_bytes.items()}
        old_actions=prior.read('conf/actions.xml')
        old_behaviors=prior.read('conf/behaviors.xml')
        new_art,groups,descriptions=build_new_art(existing_frames)
        actions=edit_actions(old_actions,groups)
        behaviors=edit_behaviors(old_behaviors)
        actions,mapping,frames=renumber(actions,existing_frames,new_art)
        validate(old_actions,old_behaviors,actions,behaviors,mapping,frames,len(existing_bytes))
        contact(frames)
        new_animation_preview(frames,actions)
        hotspot_preview(frames,mapping)

        manifest=json.loads(prior.read('sprite_manifest.json'))
        new_manifest={}
        for old,n in mapping.items():
            key=f'shime{old}.png'
            provenance=manifest.get(key, {}) if old in existing_frames else {
                'source':'v21 new generated/normalized art',
                'description':descriptions[old]
            }
            new_manifest[f'shime{n}.png']={**provenance,'legacy_v20_id':old if old in existing_frames else None}
        dedup=json.loads(prior.read('sprite_dedup_aliases.json'))['canonical_map']
        from_v19={}
        for old,now in mapping.items():
            if old in existing_frames:
                from_v19[f'shime{old}.png']=f'shime{now}.png'
        for dead,old_canonical in dedup.items():
            original_id=int(re.search(r'\d+',old_canonical).group())
            from_v19[dead]=f'shime{mapping[original_id]}.png'
        mapping_info={
            'old_v20_to_v21':{f'shime{k}.png':f'shime{v}.png' for k,v in sorted(mapping.items())},
            'old_v19_to_v21':dict(sorted(from_v19.items(),key=lambda item:int(re.search(r'\d+',item[0]).group()))),
            'new_animation_frame_groups':{
                k:[f'shime{mapping[n]}.png' for n in values] for k,values in groups.items()
            },
        }
        MAP_FILE.write_text(json.dumps(mapping_info,indent=2),encoding='utf-8')
        readme='''# Koaibo v21 — consecutive sprite IDs + new behaviors

Full standalone pack, with consecutively named shime1.png through shime131.png.
All conf/actions.xml Pose Image paths and the sprite manifest are updated.
Default character facing direction remains LEFT. No duplicate PNGs remain.

## New floor-only low-frequency, selectable behaviors

- SleepyFlatten (frequency 7): droopy, then flatten to a sleepy puddle,
  linger, and slowly recover; no side wall or ceiling graphics.
- ExcitedHappyBounce (8): happy eyes, compress, hop up, tilted airborne smile,
  squishy landing, settle. No division/lobe images.
- PeekAround (8): turn toward side and peek, using seven dedicated copies of
  old profile art that have normalized ~86px height and bottom-center anchors.
- CuriousTilt (9): gentle head tilt left and right, reuses old distinct frames.
- RollLeft (6), RollRight (6): actual Type=Move roll over 240px, 12 sequential
  rotation frames and landing bounce. Look flips the rightward direction.

## Head-click hotspot

The Hornet sample's Hotspot XML format is used. Stand and the six sitting
variants have an elliptical head hotspot (52x27 px; upper head between ears).
Its Behavior=HeadPat is zero-frequency and hidden. Clicking it executes a
Select action: Happy or ExcitedHappyBounce at an intended 50/50 chance. Add
future happy-style animations as more choices in the HeadPat Select action.

## Safe renumbering and provenance

All 106 v20 pixel-unique frames were retained byte-identically, plus 25 new
frames (131 total). Every XML Image path resolves to exactly one PNG; no gaps,
duplicate images or stale references. Legacy action durations, velocities,
anchors, Look states, dragging, jumping, wall/crawl, cloning, prior idle
frequencies and previous behaviors are preserved. New behavior frequency
numbers are deliberately low. Historical source_art scripts remain archived
and refer to their own version's numbering, not v21's runtime images.

sprite_renumber_map.json translates every surviving v20 sprite ID, all v19
duplicate aliases, and the 25 newly generated old temporary IDs to v21.

## Install + caveat

Extract the archive into a NEW, empty mascot folder. Overlaying over v20
leaves obsolete filenames and could introduce duplicate files. Keep v20 as a
rollback. XML and sprites were validated statically, but a live Shimeji
engine pass is still needed to verify hotspot hit-testing, Select branching,
and rolling direction/physics.

Previews: previews/new_animations.png and previews/head_hotspot.png.
Build script: source_art/build_koaibo_v21.py.
'''
        # Existing sprites are copied byte-for-byte; only new art gets PNG
        # encoding. The map identifies exactly which source each current ID has.
        updates={f'shime{new_id}.png': (
            existing_bytes[old_id] if old_id in existing_bytes else as_png(new_art[old_id])
        ) for old_id,new_id in mapping.items()}
        updates.update({
            'conf/actions.xml':actions,
            'conf/behaviors.xml':behaviors,
            'README_V21.md':readme.encode('utf-8'),
            'sprite_manifest.json':json.dumps(new_manifest,indent=2).encode('utf-8'),
            'sprite_renumber_map.json':MAP_FILE.read_bytes(),
            'previews/contact_sheet.png':CONTACT.read_bytes(),
            'previews/new_animations.png':PREVIEW.read_bytes(),
            'previews/head_hotspot.png':HOTSPOT_PREVIEW.read_bytes(),
            'source_art/build_koaibo_v21.py':Path(__file__).read_bytes(),
        })
        with zipfile.ZipFile(OUTPUT,'w',compression=zipfile.ZIP_DEFLATED,
                             compresslevel=7) as out:
            for path in prior.namelist():
                # Do not retain old numbered PNGs, stale v20 preview labeling,
                # or the old alias table at the runtime package root.
                if (re.fullmatch(r'shime\d+\.png',path)
                    or path.startswith('previews/')
                    or path in {'README_V20.md','sprite_manifest.json',
                                'sprite_dedup_aliases.json','conf/actions.xml','conf/behaviors.xml'}):
                    continue
                if path not in updates:
                    out.writestr(path,prior.read(path))
            for path,data in sorted(updates.items()):
                out.writestr(path,data)
    with zipfile.ZipFile(OUTPUT) as final:
        assert final.testzip() is None
        assert len(final.namelist())==len(set(final.namelist()))
        names={p for p in final.namelist() if re.fullmatch(r'shime\d+\.png',p)}
        assert names=={f'shime{i}.png' for i in range(1,132)}
        assert final.read('conf/actions.xml')==actions
        assert final.read('conf/behaviors.xml')==behaviors
    print('Created',OUTPUT,'size',OUTPUT.stat().st_size)
    print('Previews:',PREVIEW.name,HOTSPOT_PREVIEW.name,CONTACT.name)


if __name__=='__main__':
    main()
