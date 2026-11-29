# Koaibo v21 — consecutive sprite IDs + new behaviors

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
