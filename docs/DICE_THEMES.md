# Dice themes

Right-click a die and choose **Dice**:

- **All Dice: Theme / On Highest Roll / On a 1** apply to every die.
- **dN Only** applies to one die type, and can give any single number its own theme.

A choice for the number rolled beats the everyday theme, and a die type's choice beats **All Dice**. The swap happens when the die lands, and it returns to its everyday theme when it moves again. **Classic** forces the die's ordinary color.

## Your own themes

Edit `conf/dice-themes.properties` (**Dice → Edit Custom Themes...**). Save, then reopen the menu. Each line is `id.setting=value`. Only include what you want to change.

| Setting | Value |
|---|---|
| `name` | Menu label |
| `color` | Face color, `#RRGGBB` |
| `accent` | Pattern color |
| `edge` | Line color |
| `edgeWidth` | Line thickness, `0` (none) to `3`; default `1` |
| `number` | Number color |
| `outline` | Outline around numbers |
| `glow` | Effect color |
| `texture` | `none`, `speckle`, `marble`, `scales`, `nebula`, or a PNG file name in `conf/dice-textures/` |
| `effect` | `none`, `cosmic`, `blackhole`, `demonic`, `divine`, `mystic` |

A PNG texture is stretched over each face. Transparent areas show the face color.

Using a built-in id (`ruby`, `sapphire`, `emerald`, `obsidian`, `ivory`, `dragon`, `cosmic`, `blackhole`, `demonic`, `divine`, `mystic`) changes that theme.

```properties
shop.name=Hardware Store
shop.color=#C8102E
shop.edge=#111111
shop.edgeWidth=2
shop.number=#FFFFFF
shop.texture=speckle
shop.accent=#111111

# Recolor the built-in Dragon theme
dragon.color=#1F5C2E
```
