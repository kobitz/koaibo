# XML-driven dynamic face control

Add `conf/face.xml` and optional `conf/face-reactions.xml` to any mascot pack. No experimental menu or mascot-specific Java code is required. Existing geometry, templates and palette settings retain their meanings.

## Pack defaults

```xml
<DynamicFace Enabled="true" DetectOriginalEyes="true"
             DefaultExpression="ORIGINAL" DefaultColorSource="CPU_TEMP"
             AutomaticReactions="true">
    <!-- existing frame geometry -->
</DynamicFace>
```

- `DefaultExpression`: built-in or custom expression ID, default ORIGINAL.
- `DefaultColorSource`: `BASE` (first palette color; `BLUE` legacy alias), `CPU_TEMP`, `CPU_LOAD`, `GPU_LOAD`, `RAM_LOAD`. `CPU_USAGE`, `GPU_USAGE`, `RAM_USAGE` are aliases. Default CPU_TEMP.
- `AutomaticReactions`: true by default; false disables the ambient reaction layer. The Universal Behaviours → Automatic face reactions toggle appears only when a pack supplies enabled, nonempty rules; it is a per-image-set opt-out (`AutomaticFaceReactions.imageset.<set>`). Old experimental expression, shared image-set color and reaction properties are ignored. Legacy pinned color-source keys migrate to Save Data.

## Per-instance baseline tracking

For any enabled face pack, **Universal Behaviours → Default eye tracking** selects this instance’s baseline, without overriding authored actions or automatic reactions. **Save Data** persists the choice along with the other instances of this image set; **Save Location** only saves position, facing and behavior. `Mascot default` clears the override. Old pinned tracking choices migrate into Save Data. See `docs/SAVED_INSTANCES.md`.

## Active actions

```xml
<ActionReference Name="Jumping" Expression="HAPPY" FaceColorSource="GPU_LOAD"/>
<ActionReference Name="Sleeping" Expression="SLEEPY" FaceColor="#8040FF"/>
```

The same attributes work on Action, ActionReference and transition action attributes. They can be script expressions returning strings. The deepest active action wins independently for expression and color; a child source replaces a parent's fixed color and vice versa. Within one action, a valid fixed hex color wins over a source. Missing/invalid values inherit. Overrides expire on completion or interruption. Expression-only overrides hide the ambient reaction's color source and use the instance's baseline source (unless an ancestor has a color override). Color-only overrides leave ambient expression intact. Palette source tracking retains 500 ms sampling and smoothing. Fixed colors share the bounded renderer cache, keyed by RGB.

Visor casts retain their captured pre-cast face color during the cast; a FaceColor or FaceColorSource on the beam action itself selects the captured color (an explicitly chosen sensor is sampled once at cast start). `BeamColor="Face"` uses this color, while a fixed BeamColor remains independent.

## Ambient reactions

```xml
<FaceReactions CheckMs="1000" CooldownMs="8500"
               CalmCpuTemp="75" CalmCpuUsage="60" CalmGpuUsage="50" CalmRamUsage="80">
    <Reaction Expression="HAPPY" Sensor="CALM" Frequency="0.55" Boost="2.8"/>
    <Reaction Expression="ANGRY" Sensor="CPU_TEMP" Above="75" Boost="7"
              FaceColorSource="GPU_LOAD"/>
    <Reaction Expression="SLEEPY" Sensor="RAM_USAGE" Above="80" Boost="5.5"
              FaceColor="#8040FF"/>
</FaceReactions>
```

Without explicit color, a boosted non-CALM reaction tracks its trigger sensor; baseline and CALM reactions use the instance's baseline. Explicit color applies whenever that rule wins, independent of its trigger. Triggered resource moods release when their trigger clears, even if they track another sensor; baseline/CALM moods retain existing probabilistic persistence. CALM thresholds are inclusive upper bounds on available metrics, with at least one available sensor required. `ORIGINAL` may be selected as a reaction too. Frequency and Boost are events per minute, not deterministic transitions.

Transforms reload the destination pack defaults and reaction config, reset sensor smoothing and discard previous-form mood state. A form without face.xml has no face overlay. Reaction configs are cached by file modification time and size at spawn/transform, not read on render ticks. Respawn after editing XML.
