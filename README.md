# Dynamic Zoltraak — Koaibo engine addition

This adds a generic embedded `BeamAttack` action, a deterministic beam renderer and a short-lived Windows overlay. No existing Java source files need replacement. The approved Frieren casting pose and animation timing are preserved, but the beam, sigil and impact are now drawn at the locked target's desktop coordinates. No input events or damage are applied.

## Install in a development checkout

1. Back up your current Frieren image set; keep the old reference pack available for rollback. In the Koaibo source checkout, use a separate test branch (`git switch -c feature/dynamic-zoltraak`). Do not switch branches if another collaborator has uncommitted work.
2. Extract this engine source ZIP into the checkout root, preserving the `src/` and `test/` paths. It contains only three new production Java files, one standalone regression test, and this README.
3. Run `ant jar` from the checkout root (Koaibo's current build uses Java 17 and includes src_win). Run the new `target/koaibo.jar` with your normal install/development resources, not an older executable or jar. This does not install the new classes into existing packaged releases by itself.
4. Extract the separate `Frieren_dynamic_Zoltraak.zip` into the active image-set directory, replacing the previous Frieren directory after backing it up. Do not merge an older ZIP over it. The action class is required before the new pack is loaded. Restart/reload Koaibo.
5. With Frieren on a floor or window top, use F3 to cast at the cursor's position at the start of the cast, F6 to fire toward the edge of the current monitor, and F7 to fire at the nearest other mascot's bounds center (or monitor edge if alone). F4 and F5 retain their prior summon/mimic actions. The F6/F7 modes are manual only; the existing autonomous Zoltraak frequency of 30 now targets the cursor. Change the scoped hotkeys if they conflict with your existing binds.

## Implementation and limitations

* The XML uses `Type="Embedded" Class="com.group_finity.mascot.action.BeamAttack"`. `BeamTarget` accepts `Cursor`, `Edge`, or `Mascot`. `BeamOriginX`/`BeamOriginY` are offsets from the unscaled left-facing pose anchor to the staff orb; they mirror automatically and follow Koaibo's `statScale()`. The action's pose durations are normalized to a 48-tick effect.
* Targets are sampled once at cast start; moving the cursor can dodge the attack. The chosen point does not track a moving mascot. Edge mode chooses the caster's monitor in the current facing direction; no window ray-casting or real collisions are implemented.
* The spell circle rotates with the beam; the original horizontal staff pose is preserved rather than rotating Frieren's head or body. The beam itself can fire diagonally. The impact is a screen-space visual shockwave, not an actual surface deformation or damage system.
* On Windows, a transparent non-focusable Swing window uses existing JNA User32 bindings to request and verify layered, transparent, tool-window and no-activate styles. It fails closed if the styles cannot be established. No persistent effect window or timer is created while idle. On cancellation a 400 ms watchdog removes the overlay if no frame arrives; at most four simultaneous overlays are allowed. This protects against runaway effects from many clones. Actual native click-through, high-DPI behavior and latency still require testing on Windows. The dynamic effect is intentionally disabled on other OSes.
* Keep the original static pack for fallback. The older static assets and action remain in the dynamic archive, but the `Zoltraak` behavior now points to the embedded action.

## Validation

The pure renderer and headless test compiled with Java 17 compatibility and passed assertions for both horizontal directions, diagonal targeting, negative desktop coordinates, fixed endpoint impact, and transparent recovery. All three production source files compiled against minimal signature stubs matching the inspected Koaibo APIs. The full application build was not run: the environment could not clone the repository or access its dependency JARs. The XML is well-formed and all image paths exist in the updated ZIP.

Run the renderer test independently from the checkout root after building:

```powershell
javac --release 17 -cp target/classes -d target/beam-test test/com/group_finity/mascot/effect/BeamEffectTest.java
java -ea -Djava.awt.headless=true -cp "target/classes;target/beam-test" com.group_finity.mascot.effect.BeamEffectTest
```

Windows smoke test: F3 at a stationary cursor, move cursor during charge, click through the beam and impact, test both monitors and negative coordinates, test F6/F7 with and without a second mascot, interrupt a cast by dragging or dismissing Frieren, test at non-default scale, and inspect CPU/mouse responsiveness. Confirm no effect window remains after cancel/recovery. If a click is intercepted or mouse lag appears, revert to the static pack and report the behavior rather than enabling any input-blocking workaround.
