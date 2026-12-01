# Optional dynamic faces for mascot authors

A mascot pack opts in to independent expressions by adding
`img/<your-mascot>/conf/face.xml`. Without it, nothing changes.

```xml
<DynamicFace Enabled="true" TemplateWidth="128" TemplateHeight="64"
             TemplateEyeSpacing="48" EraseOriginalEyes="false">
  <Frame Image="shime1.png" LeftX="34" LeftY="36"
         RightX="64" RightY="36" EyeWidth="12" EyeHeight="8" />
  <Frame Image="shime8.png" Rotation="180" />
</DynamicFace>
```

- Eye coordinates are pixels in the **original unscaled PNG**; the renderer
  scales them as the mascot resizes. Specify all four anchors together.
  `EyeWidth` and `EyeHeight` default to 12 × 9. Flips mirror positions.
- Without explicit anchors, cyan-LED eye detection is attempted. For sprites
  with no cyan eyes, give each needed frame explicit anchors.
- `Rotation` is a clockwise-on-screen angle in degrees, useful for wall,
  ceiling and rolling frames. Flipping reverses the angle.
- `EraseOriginalEyes="true"` inpaints old LEDs; use `false` for art with an
  already empty visor. Koaibo uses `true`.
- The Original expression only recolors the eyes if the frame has explicit
  anchors. `DetectOriginalEyes="true"` opts into automatic cyan-eye detection
  for Original frames without anchors (Koaibo uses this); leave it off if your
  sprite contains blue clothing or decorations.
- Add transparent grayscale PNG masks to `expressions/` or
  `expressions/custom/`, exactly `TemplateWidth` × `TemplateHeight` pixels.
  Their center is the midpoint between the eyes; `TemplateEyeSpacing` is the
  center-to-center eye distance in template pixels. White is brightest,
  transparency sets coverage. The filename becomes the XML expression ID.
- An optional `conf/face-reactions.xml` (see Koaibo's example) controls
  ambient moods, weighted frequencies and sensor triggers for that mascot.

The *Original animation expression* preserves the original artist's eyes and
currently recolors cyan LEDs only. Other expressions can render on an eye-free
visor with manual anchors. Detection is a fallback, not a generic face finder.
