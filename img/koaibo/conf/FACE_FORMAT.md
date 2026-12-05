# Optional dynamic faces for mascot authors

A mascot pack opts in to independent expressions by adding
`img/<your-mascot>/conf/face.xml`. Without it, nothing changes.

For XML defaults, action color overrides, and reaction color rules, see
[XML-driven face control](../../../docs/FACE_CONTROL.md).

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
- Without explicit anchors, automatic detection is attempted only when
  `DetectOriginalEyes="true"`. Otherwise the pose is left unchanged.
- `Rotation` is a clockwise-on-screen angle in degrees, useful for wall,
  ceiling and rolling frames. Flipping reverses the angle.
- `EraseOriginalEyes="true"` inpaints old LEDs; use `false` for art with an
  already empty visor. Koaibo uses `true`.
- The Original expression only recolors the eyes if the frame has explicit
  anchors or automatic detection. `DetectOriginalEyes="true"` opts into automatic eye detection
  for all expressions on frames without anchors (Koaibo uses this); leave it off if your
  sprite contains blue clothing or decorations.
- Add transparent grayscale PNG masks to `expressions/` or
  `expressions/custom/`, exactly `TemplateWidth` × `TemplateHeight` pixels.
  Their center is the midpoint between the eyes; `TemplateEyeSpacing` is the
  center-to-center eye distance in template pixels. White is brightest,
  transparency sets coverage. The filename becomes the XML expression ID.
- An optional `conf/face-reactions.xml` (see Koaibo's example) controls
  ambient moods, weighted frequencies and sensor triggers for that mascot.

The *Original animation expression* preserves the original artist's eyes and
recolors the configured source eye color only. Other expressions can render on an eye-free
visor with manual anchors. Detection is a fallback, not a generic face finder.

## Color and detection profile

All attributes below are optional on `<DynamicFace>`. The legacy defaults preserve
existing packs. For a different eye color, use a hex color and explicit thresholds:

```xml
<DynamicFace Enabled="true" DetectOriginalEyes="true"
             SourceEyeColor="#FF40A0" EyeColorTolerance="0.22"
             EyeDetectMinBrightness="140" EyeRecolorMinBrightness="40"
             SensorPalette="#FF40A0,#A020F0,#FFAA33"
             TemperatureMin="40" TemperatureMax="85"
             UsageMin="10" UsageMax="90"
             PreserveBrightRim="false" EyeEraseMaxBrightness="255">
    <!-- Optional per-frame anchors and rotations go here. -->
</DynamicFace>
```

- `SourceEyeColor`: `LegacyCyan` (default) retains the original cyan thresholds;
  or `#RRGGBB` (nonblack) matches relative RGB channel ratios, including dim glow.
- `EyeColorTolerance` (0–1, default 0.22), `EyeDetectMinBrightness` (0–255,
  default 140) and `EyeRecolorMinBrightness` (default 40) apply to hex source
  colors. Alpha gates remain 80 for detection and 40 for recoloring.
- `SensorPalette`: 1–16 comma-separated `#RRGGBB` colors, equally spaced and
  interpolated across 29 cached steps. One color gives a constant palette.
  Default: `#60EDFF,#4DE17A,#F5DE47,#FF8E33,#FF4040`. The existing Blue menu
  option and missing sensor readings use the first color, not necessarily blue.
- `TemperatureMin/Max` (50/78 °C) and `UsageMin/Max` (0/100 percent) control
  mapping to the palette; upper bound must exceed lower. CPU/RAM/GPU usage
  share the usage range. Existing sampling and smoothing are unchanged.
- `PreserveBrightRim` defaults true for legacy light-colored visor art. Set false
  for other designs. `EyeEraseMaxBrightness` (95 by default) controls when
  bright inpainting samples are rejected; 255 permits bright samples.
- Use manual eye anchors when other art shares the eye color. This remains an
  optional two-eye LED overlay, not a general anatomical face detector.
- `BeamColor="Face"` on a visor beam captures the actual configured face color.

Invalid profile values disable that face definition and log an error, as with
invalid frame geometry. The body animation continues. Restart after editing to
refresh all cached state; existing file polling also refreshes definitions.
