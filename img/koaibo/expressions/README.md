# Koaibo custom LED expressions

Create a **128×64 transparent PNG** and place it here or in `custom/`.

- The two eye centers are at **(40, 32)** and **(88, 32)**. `_template.png` is a positioning guide; copy it into your editor and remove its guides before exporting.
- Draw in white on transparency. Pixel **alpha** controls the shape and opacity; white is brightest, gray is dimmer. The selected sensor color is applied automatically.
- Keep expressions near the eye centers. Shapes are scaled and rotated to follow the current mascot animation, and masked to the original visor/body.
- Files named `heart_eyes.png` become **Heart eyes** in *Desktop & Tools → LED Face → Expression*.
- Filenames are XML identifiers: lowercase letters, digits, underscores or hyphens, beginning with a letter (up to 48 characters). `_template.png` and names of built-in expressions are reserved.
- On the next menu opening the list refreshes. Image changes are picked up within about three seconds. Unknown or deleted expression names fall back to the original animation eyes.

To trigger a custom expression from an animation:

```xml
<ActionReference Name="Jumping" Expression="heart_eyes" />
```

When the action finishes or is interrupted, the mascot's menu-selected expression returns. An action's `Expression` attribute overrides its parent's expression; sensor-driven eye color remains independent.

The built-in expressions remain available through the Java renderer during this first stage. Their migration to editable PNGs can follow once custom template alignment is visually verified on Windows.
