# Beam attack action (`BeamAttack`)

A mascot pack can cast a Zoltraak-style spell beam with the embedded `BeamAttack` action. The mascot plays its normal casting animation; the spell circle, beam and impact are drawn separately at desktop coordinates, so the beam can fire diagonally and across monitors. No input events or damage are applied. Windows only; elsewhere the animation plays without the beam.

## XML

```xml
<Action Name="ZoltraakDynamicCursor" Type="Embedded"
        Class="com.group_finity.mascot.action.BeamAttack" BorderType="Floor"
        BeamTarget="Cursor" BeamOriginX="-81" BeamOriginY="-77">
    <Animation> ...casting poses... </Animation>
</Action>
```

- `BeamTarget`: `Cursor` (default), `Mascot` (centre of the nearest other visible mascot, or the monitor edge if alone) or `Edge` (edge of the caster's current monitor in its facing direction).
- `BeamOriginX` / `BeamOriginY`: offset from the unscaled, left-facing image anchor to the staff tip. It mirrors automatically and follows `statScale()`.
- `BeamStyle`: `Zoltraak` (default; spell circle, white-blue beam, shockwave) or `Visor` (see below).
- The animation's total pose duration is normalized onto a fixed 48-tick effect timeline (charge, fire, fade), so any pose timing works.

## Visor style (`BeamStyle="Visor"`)

The beam is the face visor's slit swept along the ray: always a horizontal aperture (62 px at 128 px sprite size, so a diagonal shot is a thinner projection), in the colour of the LED face when the cast started. The face expression is driven by the cast (`expressions/visor_beam_dim`, `visor_beam_charge`, `visor_beam_fire`, then back to `NEUTRAL`), and nothing is drawn before the charge ends. The cast holds one standing 128x128 sprite; `BeamOriginX/Y` are measured from that sprite's `64,128` anchor and are applied to the sprite as actually drawn, so dynamic scaling is respected. Koaibo ships `VisorBeamAttack` (cursor), `VisorBeamEdge` and `VisorBeamMascot`, all with Frequency 0 (manual only).

## Behaviour and limits

- The target is sampled once at cast start; moving the cursor dodges the attack and the beam does not track a moving mascot.
- The mascot is not rotated; only the beam and spell circle are.
- The overlay is a transparent, non-focusable, click-through window. If the click-through style cannot be verified it is not shown. Nothing is created while idle; a 400 ms watchdog removes it if a cast is cancelled, and at most four overlays exist at once.

## Tests

`test/.../effect/BeamEffectTest.java` is a headless renderer test (both directions, diagonal targets, negative desktop coordinates, fixed endpoint, transparent recovery). Windows smoke test: cast at a stationary cursor, click through the beam, drag or dismiss the caster mid-cast, test a second monitor and a non-default scale, and confirm no overlay window remains afterwards.
