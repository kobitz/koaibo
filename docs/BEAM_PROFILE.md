# Beam attack action (`BeamAttack`)

Any mascot pack can use the embedded `BeamAttack` action. The caster animation owns the body; an independent click-through overlay draws the beam at screen coordinates. The action can optionally affect mascots along its path through `BeamHitEffect`. Windows only; elsewhere the animation plays without the overlay. See [Forced mascot actions](FORCED_MASCOT_ACTIONS.md).

## XML example

```xml
<Action Name="CustomBeam" Type="Embedded"
        Class="com.group_finity.mascot.action.BeamAttack" BorderType="Floor"
        BeamStyle="Visor" BeamTarget="Cursor" BeamOriginX="-20" BeamOriginY="-50"
        BeamAperture="40" BeamThickness="6" BeamImpactRadius="30" BeamColor="#FF8800"
        BeamChargeTicks="15" BeamFireTicks="25" BeamFadeTicks="8"
        BeamExpressionDim="DEFAULT" BeamExpressionCharge="charge"
        BeamExpressionFire="fire" BeamExpressionRecover="DEFAULT">
    <Animation><Pose Image="/cast.png" ImageAnchor="40,90" Velocity="0,0" Duration="48"/></Animation>
</Action>
```

- `BeamTarget`: `Cursor` (default), `Mascot` (nearest visible other mascot, edge if none), or `Edge` (current monitor).
- `BeamStyle`: `Zoltraak` (default, white-blue spell sigil and shockwave) or `Visor` (horizontal aperture swept along the target ray). Neither checks the mascot's name.
- `BeamOriginX/Y`: unscaled left-facing offsets from the animation's actual anchor. X mirrors automatically. Visor follows the last rendered pose's anchor and scale, including non-square frames and dynamic scaling. Spell origin retains its logical-anchor behavior.
- `BeamChargeTicks`, `BeamFireTicks`, `BeamFadeTicks`: positive relative phase weights, defaults `26`, `17`, `5`; the full animation duration is apportioned across them for both styles. The existing effect keyframes are remapped within each phase. Very short animations may skip effect frames.

## Visor parameters (native sprite pixels)

| Attribute | Default | Meaning |
| --- | --- | --- |
| `BeamAperture` | 62 | Width of the horizontal emitter slit, 0–512. |
| `BeamThickness` | 5 | Minimum visible stroke thickness, 0.5–128. |
| `BeamImpactRadius` | automatic (37 with defaults) | Circular contact radius; raised as needed to hide both beam cap corners. |
| `BeamColor` | `Face` | Captured face palette, or fixed `#RRGGBB` beam color (does not recolor the face). Invalid colors fall back to Face. |
| `BeamExpressionDim` | `visor_beam_dim` | Face expression ID at start/end of cast. |
| `BeamExpressionCharge` | `visor_beam_charge` | Charge expression ID. |
| `BeamExpressionFire` | `visor_beam_fire` | Fire expression ID. |
| `BeamExpressionRecover` | `NEUTRAL` | Recovery expression ID. |

Use `DEFAULT` for any expression phase to inherit the action/normal expression. Expression IDs refer to the pack's own face expression PNGs or built-in names; face support is optional. The legacy defaults preserve older packs. The bundled koaibo pack explicitly declares its own geometry, timing and expressions. The spell preset retains its original artwork and palette; the visor visual parameters do not alter it.

## Behaviour and limits

- Target is locked at cast start; the overlay is transparent, click-through and non-focusable. A 400 ms watchdog removes it if the cast is cancelled; maximum four overlays. Oversized native surfaces are rejected by existing overlay limits.
- A visor edge shot stays horizontal. The effect is visual only; the mascot body does not rotate.
- A visible shot lights mascots with **Ambient Lighting** enabled. The shaft has a narrower glow and the contact point has a stronger, wider glow that follows the impact fade. Zoltraak uses its spell blue and a visor uses its cast colour. This applies automatically to every pack using this action. The global **Emit Light** range and intensity sliders in **Settings → Appearance → Mascot Display & Effects** scale both the beam's light and the contact glow.
- Tests: `BeamProfileTest`, `BeamEffectTest`, `VisorBeamStyleTest` (headless, `java -ea`). On Windows, verify cursor/edge/mascot casts, both facings, non-default scaling, drag/dismiss cleanup and multi-monitor behavior.
