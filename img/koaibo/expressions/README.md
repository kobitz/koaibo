# Koaibo custom LED expressions

Create a **128×64 transparent PNG** and place it here or in `custom/`.

- The two eye centers are at **(40, 32)** and **(88, 32)**. `_template.png` is a positioning guide; copy it into your editor and remove its guides before exporting.
- Draw in white on transparency. Pixel **alpha** controls the shape and opacity; white is brightest, gray is dimmer. The selected sensor color is applied automatically.
- Keep expressions near the eye centers. Shapes are scaled and rotated to follow the current mascot animation, and masked to the original visor/body.
- Files named `heart_eyes.png` become **Heart eyes** in *Desktop & Tools → LED Face → Expression*.
- Filenames are XML identifiers: lowercase letters, digits, underscores or hyphens, beginning with a letter (up to 48 characters). `_template.png` and `original.png` are reserved.
- **Built-in expressions are editable too:** `happy.png`, `angry.png`, `sad.png`, etc. in this folder define the standard shapes. Replace their contents to customize them. Keep the same 128×64 format and eye centers. If a built-in PNG is absent or invalid, Koaibo falls back to its original Java-drawn version.
- On the next menu opening the list refreshes. Image changes are picked up within about three seconds. Unknown or deleted expression names fall back to the original animation eyes.

To trigger a custom expression from an animation:

```xml
<ActionReference Name="Jumping" Expression="heart_eyes" />
```

When the action finishes or is interrupted, the mascot's menu-selected expression returns. An action's `Expression` attribute overrides its parent's expression; sensor-driven eye color remains independent.

To regenerate the default built-in PNGs from the Java fallback shapes, compile and run `com.group_finity.mascot.image.BuiltInExpressionGenerator` with this directory as its sole argument. This overwrites all nine built-in PNGs, so back up your own edits first.
