#!/usr/bin/env python3
"""Koaibo v23: enlarge only sleepy-squash sprite shime43 vertically."""

from __future__ import annotations

import io
import json
import re
import zipfile
from hashlib import sha256
from pathlib import Path

from lxml import etree
from PIL import Image, ImageDraw, ImageFont

ROOT=Path(__file__).resolve().parent
SOURCE=ROOT/'Koaibo_v22_Art_Proportion_Refinements.zip'
OUTPUT=ROOT/'Koaibo_v23_Fuller_Sleepy_Frame43.zip'
PREVIEW=ROOT/'Koaibo_v23_Frame43_Comparison.png'
CONTACT=ROOT/'Koaibo_v23_Contact_Sheet.png'


def enlarged(frame: Image.Image) -> Image.Image:
    box=frame.getbbox()
    assert box and (box[2]-box[0],box[3]-box[1])==(120,61)
    body=frame.crop(box).resize((120,73),Image.Resampling.LANCZOS)
    result=Image.new('RGBA',(128,128))
    result.alpha_composite(body,(4,55))
    assert result.getbbox()==(4,55,124,128)
    return result


def as_png(frame: Image.Image) -> bytes:
    handle=io.BytesIO()
    frame.save(handle,'PNG',optimize=True)
    return handle.getvalue()


def preview(before: dict[int,Image.Image],after: dict[int,Image.Image]) -> None:
    surface=Image.new('RGB',(990,520),(32,41,54))
    draw=ImageDraw.Draw(surface)
    f=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',18)
    small=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',14)
    draw.text((24,16),'shime43 — fuller sleepy squash, same 128px canvas and floor anchor',font=f,fill=(232,243,252))
    for col,(label,frame) in enumerate((('v22 · 120×61',before[43]),('v23 · 120×73',after[43]))):
        x=190+col*365
        big=frame.resize((256,256),Image.Resampling.NEAREST)
        surface.paste(big,(x,52),big)
        draw.text((x+57,308),label,font=f,fill=(155,220,235))
    draw.text((24,365),'Updated sleepy-flatten sequence (bottoms remain planted):',font=f,fill=(232,243,252))
    for j,n in enumerate((3,131,43,44,43,131)):
        x=100+j*146
        surface.paste(after[n],(x,386),after[n])
        draw.text((x+39,502),f'{n}',font=small,fill=(155,220,235))
    surface.save(PREVIEW)


def main() -> None:
    with zipfile.ZipFile(SOURCE) as source:
        before={i:Image.open(io.BytesIO(source.read(f'shime{i}.png'))).convert('RGBA')
                for i in range(1,132)}
        after=dict(before)
        after[43]=enlarged(before[43])
        assert len({sha256(im.tobytes()).digest() for im in after.values()})==131
        preview(before,after)
        from build_koaibo_v22 import contact_sheet
        import build_koaibo_v22
        build_koaibo_v22.CONTACT=CONTACT
        contact_sheet(after)
        manifest=json.loads(source.read('sprite_manifest.json'))
        manifest['shime43.png']['v23_proportion_fix']={
            'before_visible_bbox':'120x61','after_visible_bbox':'120x73',
            'note':'vertical fullness only; fixed X center and Y floor'
        }
        readme='''# Koaibo v23 — fuller sprite 43

Single sprite adjustment: shime43.png is now 120 x 73 visible pixels
(was 120 x 61), with a fuller visor, ears and body during SleepyFlatten.
The sprite remains 128x128 RGBA, floor aligned at y=128.

All other 130 sprites, both XML files, animation durations, anchors,
hotspot actions, frequencies, direction and movement are byte-identical to
the working v22 package. Sprite numbering stays shime1.png..shime131.png.

Extract into a new mascot directory. A visual comparison is included at
previews/v23_frame43_comparison.png; runtime aesthetics need user review.
'''
        replacements={
            'shime43.png':as_png(after[43]),
            'sprite_manifest.json':json.dumps(manifest,indent=2).encode(),
            'previews/contact_sheet.png':CONTACT.read_bytes(),
            'previews/v23_frame43_comparison.png':PREVIEW.read_bytes(),
            'README_V23.md':readme.encode(),
            'source_art/build_koaibo_v23.py':Path(__file__).read_bytes(),
        }
        with zipfile.ZipFile(OUTPUT,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=7) as result:
            for name in source.namelist():
                result.writestr(name,replacements.pop(name,source.read(name)))
            for name,data in replacements.items():
                result.writestr(name,data)
    with zipfile.ZipFile(SOURCE) as prior,zipfile.ZipFile(OUTPUT) as result:
        assert result.testzip() is None
        for name in prior.namelist():
            if name not in {'shime43.png','sprite_manifest.json','previews/contact_sheet.png'}:
                assert prior.read(name)==result.read(name), name
        assert result.read('conf/actions.xml')==prior.read('conf/actions.xml')
        assert result.read('conf/behaviors.xml')==prior.read('conf/behaviors.xml')
        assert {n for n in result.namelist() if re.fullmatch(r'shime\d+\.png',n)} == {
            f'shime{i}.png' for i in range(1,132)}
        root=etree.fromstring(result.read('conf/actions.xml'))
        found=root.xpath('//*[local-name()="Pose" and @Image="/shime43.png"]')
        assert found
    print('Validated: shime43 vertically fuller; all other 130 sprites and XML unchanged')
    print('Created:',OUTPUT,OUTPUT.stat().st_size)


if __name__=='__main__':
    main()
