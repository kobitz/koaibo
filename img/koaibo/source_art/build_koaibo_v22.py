#!/usr/bin/env python3
"""Koaibo v22: correct a pinched peek and four undersized blob poses.

Art-only update to the tested v21 pack: preserve all runtime XML, timings,
velocity, sprite IDs, and click hotspot behavior byte-for-byte.
"""

from __future__ import annotations

import io
import json
import re
import zipfile
from hashlib import sha256
from pathlib import Path

from lxml import etree
from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parent
SOURCE = ROOT / 'Koaibo_v21_Renumbered_New_Behaviors.zip'
OUTPUT = ROOT / 'Koaibo_v22_Art_Proportion_Refinements.zip'
COMPARISON = ROOT / 'Koaibo_v22_Before_After.png'
PREVIEW = ROOT / 'Koaibo_v22_Updated_Animations.png'
CONTACT = ROOT / 'Koaibo_v22_Contact_Sheet.png'
NS = {'m': 'http://www.group-finity.com/Mascot'}


def png(image: Image.Image) -> bytes:
    output = io.BytesIO()
    image.save(output, format='PNG', optimize=True)
    return output.getvalue()


def font(size: int):
    try:
        return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', size)
    except OSError:
        return ImageFont.load_default()


def resize_on_floor(image: Image.Image, width: int, height: int) -> Image.Image:
    """Scale only the visible character, keep the X center and Y=128 floor."""
    box = image.getbbox()
    assert box is not None and 0 < width <= 123 and 0 < height <= 122
    body = image.crop(box).resize((width, height), Image.Resampling.LANCZOS)
    result = Image.new('RGBA', (128, 128))
    result.alpha_composite(body, ((128-width)//2, 128-height))
    assert result.getbbox() == (((128-width)//2), 128-height,
                                ((128-width)//2)+width, 128)
    return result


def contact_sheet(images: dict[int, Image.Image]) -> None:
    cw, ch, columns = 151, 157, 8
    sheet = Image.new('RGB', (columns*cw, ((len(images)+columns-1)//columns)*ch),
                      (44, 52, 65))
    draw = ImageDraw.Draw(sheet)
    for n, im in images.items():
        x, y = (n-1)%columns*cw, (n-1)//columns*ch
        sheet.paste(im, (x+11,y+4), im)
        draw.text((x+11,y+138), f'shime{n}', fill=(222,238,246))
    sheet.save(CONTACT)


def before_after(old: dict[int, Image.Image], new: dict[int, Image.Image]) -> None:
    targets = [(42,'Tilted happy'), (43,'Sleep squash'), (44,'Deep flatten'),
               (131,'Sleep transition'), (111,'Side peek')]
    sheet=Image.new('RGB', (655, 5*160+44), (32,41,54))
    d=ImageDraw.Draw(sheet)
    d.text((18,11),'v21 → v22 | unchanged floor anchors',font=font(18),fill=(236,244,253))
    for row,(n,label) in enumerate(targets):
        y=42+row*160
        d.text((16,y+45),f'{n}: {label}',font=font(15),fill=(225,239,250))
        for i,frame in enumerate((old[n],new[n])):
            x=282+i*165
            sheet.paste(frame,(x,y),frame)
            bb=frame.getbbox()
            d.text((x+12,y+132),f'{"before" if i==0 else "after"}: {bb[2]-bb[0]}×{bb[3]-bb[1]}',
                   font=font(11),fill=(135,214,225))
    sheet.save(COMPARISON)


def animation_preview(images: dict[int, Image.Image], actions: bytes) -> None:
    root=etree.fromstring(actions)
    choices=[('Sleepy flatten','SleepyFlatten'),('Happy bounce','ExcitedHappyBounce'),
             ('Look / peek','PeekAround')]
    columns, cw, left, rh = 10, 126, 170, 174
    sheet=Image.new('RGB',(left+cw*columns+12, rh*len(choices)+12),(32,41,54))
    d=ImageDraw.Draw(sheet)
    for row,(label,act) in enumerate(choices):
        y=row*rh+8
        d.text((14,y+55),label,font=font(16),fill=(238,245,251))
        matches=root.xpath(f'//m:Action[@Name="{act}"]/m:Animation/m:Pose',namespaces=NS)
        for j,p in enumerate(matches[:columns]):
            n=int(re.search(r'\d+',p.get('Image')).group())
            x=left+j*cw
            sheet.paste(images[n],(x,y),images[n])
            d.text((x+8,y+130),f'{n} · {p.get("Duration")}t',
                   font=font(12),fill=(142,211,227))
    sheet.save(PREVIEW)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as z:
        old={n:Image.open(io.BytesIO(z.read(f'shime{n}.png'))).convert('RGBA')
             for n in range(1,132)}
        updated={n:im.copy() for n,im in old.items()}

        # Earlier normalized variants lost visor/ear scale. Widen and enlarge
        # their entire shape, retaining the intentional relative compression.
        size_corrections={
            42:(93,93),    # old 80×80: more expressive tilted happy shape
            43:(120,61),   # old 108×55: wider, fuller sleepy compression
            44:(119,50),   # old 105×44: still flat, not miniature
            131:(113,82),  # old 102×74: recover near-normal face/ear scale
            111:(82,86),   # old 64×86: retain side view without thin-body pop
        }
        for n,(width,height) in size_corrections.items():
            updated[n]=resize_on_floor(old[n],width,height)

        assert len({sha256(im.tobytes()).digest() for im in updated.values()})==131
        assert all(im.mode=='RGBA' and im.size==(128,128) for im in updated.values())
        assert all(updated[n].getbbox()[3]==128 for n in size_corrections)
        before_after(old,updated)
        contact_sheet(updated)
        actions=z.read('conf/actions.xml')
        behaviors=z.read('conf/behaviors.xml')
        animation_preview(updated,actions)

        root=etree.fromstring(actions)
        used={p.get('Image') for p in root.xpath('//m:Pose',namespaces=NS)}
        assert all(re.fullmatch(r'/shime\d+\.png',x) for x in used)
        assert used <= {f'/shime{i}.png' for i in range(1,132)}

        manifest=json.loads(z.read('sprite_manifest.json'))
        for n,(w,h) in size_corrections.items():
            manifest[f'shime{n}.png']['v22_proportion_fix']={
                'visible_body_width':w,'visible_body_height':h,
                'positioning':'bottom center, existing ImageAnchor unchanged',
            }
        notes='''# Koaibo v22 — proportion refinement of five frames

This is the complete standalone v21 mascot with art-only updates to five PNGs.
Install into a fresh mascot folder, not over v21 (to avoid stale artifacts).

- shime42.png: fuller tilted happy pose, 80x80 → 93x93 visible bbox.
- shime43.png: fuller sleepy compression, 108x55 → 120x61.
- shime44.png: fuller flattened puddle, 105x44 → 119x50.
- shime131.png: larger sleepy transition, 102x74 → 113x82.
- shime111.png: side peek broadened from 64x86 → 82x86 to avoid
  a suddenly pinched silhouette between neighboring side poses.

These images were independently enlarged within transparent 128x128 frames,
with center-X and floor-Y anchors preserved. The flattened poses still look
flattened, and the peek stays a side view. No movement or timings changed.

conf/actions.xml and conf/behaviors.xml are byte-for-byte unchanged since
v21. The working hotspot, rolling direction, cloning, and other animations
have not been altered. Filenames shime1.png through shime131.png stay stable.

Preview images are in previews/v22_before_after.png and
previews/v22_updated_animations.png. The historical renumbering map from
v20 and v19 remains valid. Runtime aesthetics still merit user review.
'''
        replacements={
            **{f'shime{n}.png':png(updated[n]) for n in size_corrections},
            'sprite_manifest.json':json.dumps(manifest,indent=2).encode(),
            'README_V22.md':notes.encode(),
            'previews/contact_sheet.png':CONTACT.read_bytes(),
            'previews/v22_before_after.png':COMPARISON.read_bytes(),
            'previews/v22_updated_animations.png':PREVIEW.read_bytes(),
            'source_art/build_koaibo_v22.py':Path(__file__).read_bytes(),
        }
        with zipfile.ZipFile(OUTPUT,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=7) as out:
            for name in z.namelist():
                out.writestr(name,replacements.pop(name,z.read(name)))
            for name,data in replacements.items():
                out.writestr(name,data)

    with zipfile.ZipFile(OUTPUT) as result,zipfile.ZipFile(SOURCE) as original:
        assert result.testzip() is None
        assert result.read('conf/actions.xml')==original.read('conf/actions.xml')
        assert result.read('conf/behaviors.xml')==original.read('conf/behaviors.xml')
        assert {n for n in result.namelist() if re.fullmatch(r'shime\d+\.png',n)} == {
            f'shime{i}.png' for i in range(1,132)}
        for path in original.namelist():
            if path not in {f'shime{n}.png' for n in size_corrections}|{'sprite_manifest.json','previews/contact_sheet.png'}:
                assert original.read(path)==result.read(path), path
    print('Validated v22: 5 corrected images, 131 distinct sprites, all XML unchanged')
    print('Created:',OUTPUT,OUTPUT.stat().st_size,'bytes')


if __name__=='__main__':
    main()
