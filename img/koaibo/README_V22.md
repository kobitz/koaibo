# Koaibo v22 — proportion refinement of five frames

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
