# Forced mascot actions

Put the attributes on the acting mascot's action or its action reference. Targets use their existing images and configuration. You can use the same action against other packs.

```xml
<Action Name="Stand" Type="Stay" BorderType="Floor"
        ForceEffect="Hop" ForceTarget="Contact" ForceRange="3">
    <Animation>
        <Pose Image="/shime1.png" ImageAnchor="64,128" Velocity="0,0" Duration="1"/>
    </Animation>
</Action>
```

| Attribute | Meaning |
| --- | --- |
| `ForceEffect` | `Hop` sends the target away and up, `Stumble` gives it a smaller lurch, `Behavior` starts an existing enabled target behavior, `Carry` picks up one target, `Damage` takes one hit point, and `Dismiss` immediately removes the target instance. |
| `ForceTarget` | `Nearby` selects the closest eligible mascot once per action. `Contact` acts when each mascot enters range. Carry selects one eligible mascot in either mode. |
| `ForceRange` | Positive values allow a gap between opaque sprite bounds. Zero allows edge contact. Negative values require at least that many pixels of overlap on both axes. All values are at actor scale 1. Defaults to 100 for Nearby and 2 for Contact. |
| `ForceTargetSet` | Optional image-set name to select from. |
| `ForceBehavior` | The exact target behavior name for `ForceEffect="Behavior"`, for example a pack's `Run` or `Trip`. A target without that behavior is skipped. |
| `ForceTick` | First eligible tick in the actor's action, starting at 0. The action can still wait for a target to come into range. |
| `ForceCarryX`, `ForceCarryY` | Held mascot anchor relative to the carrier's anchor, in pixels at carrier scale 1. X follows facing and positive Y is down. Defaults to 42 and -54. |
| `ForceDamage` | Hit points a `Damage` effect takes, a whole number from 1. Defaults to 1. |
| `ForcePower`, `ForceType`, `ForceAccuracy` | Make a `Damage` effect a battle move. See Battle stats. Power defaults to 0 (a flat `ForceDamage` hit), type to Normal and accuracy to 100. |
| `ForceConsume` | `true` removes the acting mascot after its hit lands. For spawned projectiles. |
| `ForceDropTick` | Optional drop tick within the carrying action. Ending or interrupting the carrying action also releases the target. |

During a hop or carry, the target reuses its fall artwork where available. After release it resumes normal falling and landing. A user grab can take over. A paused mascot or a mascot being dragged by the user is ineligible as a new target. Contact is independent of the Collision setting. If a mascot is still touching when the user lets go, it can react on release.

## Hit points

Set a positive whole number on the mascot pack's root element, for example `<Mascot HP="3" …>` in `actions.xml`. The default is 50. A self-destruct attempt costs one point. A `Damage` effect costs `ForceDamage` points, or `BeamHitDamage` points for a beam, one by default, and never takes a mascot below zero. At zero HP the mascot is removed. The menu's **Dismiss** command and XML's explicit `Dismiss` effect remove the mascot immediately.

Damage belongs to the instance. A new clone starts at full HP, and a transformation carries the damage into the new form's maximum. **Save Data** preserves accumulated damage per copy. **Reveal Statistics → Variables** shows **HP** as remaining/maximum and **Damage** as the total points of damage taken.

## Battle stats

Add `Attack`, `Defense` and `Type` to the pack's root element:

```xml
<Mascot HP="100" Attack="70" Defense="45" Type="Fire" …>
```

Attack and Defense are whole numbers from 1 and default to 50. A pack with no `HP` gets the HP from its `roster.txt` line (`; stats` lists HP, Attack, Defense, Special Attack, Special Defense, Speed), and 1 when there is none. `; moves A, B` lists the moves the pack can learn (the pack's `Moveset` or the profile's `Learnset` wins) and `; build A, B` the moves it starts with. Roster names also match every image set that starts with them (`Eevee` covers `Eevee_Male_Shiny`). `python3 tools/make_roster.py 1` writes a generation of the Pokedex (types, abilities, stats, moves) into the roster from PokeAPI's data, one generation per run. Without `Type`, the pack's types come from `img/moves/conf/roster.txt` (see Battle data files). A pack listed nowhere gets a type guessed from the average colour of its `shime1.png`: red is Fire, blue Water, green Grass, yellow Electric, cyan Ice, violet Psychic, pink Fairy, dark brown Ground, near black Dark, grey Steel and white Normal. A bad or missing sprite gives Normal. Names are not case sensitive. A name that is not in `types.txt` is neutral against everything.

A move with `ForcePower` above 0 (or `BeamHitPower` on a beam) takes points by the Pokemon formula at level 50: `(22 x power x attack / defense / 50 + 2)`, times 1.5 when the move's type matches the attacker's, times the type chart (2x, 0.5x or 0x), times a random 85 to 100 percent. Every hit takes at least 1 point unless the target is immune. Power 0 keeps the flat `ForceDamage` hit, which ignores stats and types. Scale HP to match: a power 40 hit between equal 50-stat mascots takes about 16 to 28 points. `ForceAccuracy` (or `BeamHitAccuracy`) is a percentage chance to land, and a miss still uses up the hit, so a beam is not rerolled while it passes.

```xml
<ActionReference Name="VisorBeamAttack" BeamHitEffect="Damage" BeamHitPower="60" BeamHitType="Electric" BeamHitAccuracy="90"/>
```

## Battle data files

The rules live in three plain-text files in `img/moves/conf`, so they ship with the installer and need no code change. Each is read once at startup, so restart to apply edits. Lines starting with `#` are comments, and each file explains its own format at the top.

| File | Holds |
|---|---|
| `types.txt` | The type chart: one line per attacking type listing what it hits for double damage, half damage and none. A defender with two types takes the product of both. Add a line to add a type. |
| `roster.txt` | Types and abilities by image set name, for example `Paimon = Fairy / Flying` or `Mossfly (Orange), Mossfly (White) = Bug / Grass ; ability Levitate`. A pack's own `Type`, `SecondaryType` and `Ability` in its `actions.xml` win over the roster. |
| `abilities.txt` | What each ability does. `immune: Ground` makes moves of those types do nothing. `absorb: Ground 25%` makes a landing move of that type do nothing and heal that percent of maximum HP. The `text:` line is what the Build window shows. An ability with no effect listed can still be chosen and shown. |

`abilities.txt` ships about 35 abilities. Its header lists every key: `immune`, `absorb`, `absorb-stat` (Lightning Rod, Sap Sipper), `absorb-boost` (Flash Fire), `halve` (Thick Fat), `contact` and `hit` (Static, Flame Body, Intimidate, Stamina), `status-immune` (Limber, Insomnia), `every` (Speed Boost), `sturdy`, `technician`, `stab` (Adaptability), `attack` (Huge Power) and `guts`. `contact` and `hit` effects use the move effect grammar and roll against the attacker, or the holder with `self.`. Moves with the `contact` style carry a `contact` marker (shown as "Makes contact" in the Build window) that contact abilities react to. Intimidate is adapted for a desktop: it lowers the Attack of whatever lands a move on the holder, since there is no battle entry. A new kind of effect needs engine code first and then a new key in `abilities.txt`.

## Move catalog

Shared moves are one line each in `img/moves/conf/moves.txt`, read at startup (restart to apply). Each line becomes an action and a hidden behavior of the `moves` set, so a new move needs no XML and shows up in every mascot's Moves list.

```
Name | Type | Physical/Special/Status | Power | Accuracy | Style [| color=#RRGGBB, speed=N]
Ember | Fire | Special | 40 | 100 | orb
```

| Style | What it does |
|---|---|
| `orb` | A glowing sphere flies from the caster to the aimed point. A sphere looks the same from every direction, so it works at any angle. |
| `contact` | The same sphere, faster and shorter lived, until casters can lunge. |
| eam | The existing beam attack at the caster, coloured by the move's type. |
| rea | An orb travels to the aimed point and hits each eligible mascot in a circle there. Use 
adius=N to set its radius at scale 1 (default 120 px). |

Each type's colour is a line in `type-colors.txt`. Orb sprites (`orb_<type>_0..2.png`) and the transparent beam host are drawn by `python3 tools/make_orbs.py`, so run it after adding a type. A line with a bad number, an unknown style or no matching colour is skipped with a warning in the log, or falls back to the Normal orb. The `self` style is for Status moves that apply to the caster, such as Swords Dance. Secondary effects are the `effect=` option (see Status effects below). A mascot with no saved build starts with the first four moves alphabetically, so give a pack a `Moveset` or use the Build window to choose.

### Substitute

Equip Substitute in **Build**, select it under **Moves**, then click in the direction of the opponent. The caster spends a quarter of its maximum HP, rounded down to a minimum of 1, and leaves a doll with that much HP at its starting position. The caster slides away from the click along the floor, window edge, wall or ceiling it occupies. It can cast in midair, where there is no supporting surface to slide along.

The doll absorbs enemy move damage and blocks target-side status effects while it stands. A hit that breaks it leaves the caster's HP untouched, and the doll disappears if its caster faints or leaves. Drag the doll with the mouse to leave it at another spot. A successful recast pays the usual HP cost and replaces the previous doll. If the caster has too little HP, the current doll stays. A local 250 × 250 sprite at `img/moves/substitute_doll.png` replaces the default green marker.

## Status effects and stat stages

A move's `effect=` option (`ForceEffects` on an action, `BeamHitEffects` on a beam) lists effects joined with `/`. Each is `kind:chance`, for example `burn:10`, `flinch:30/burn:10` or `spdef-1:20`. Put `self.` first to aim at the caster (`self.atk+2`, `self.def-1:100` for Close Combat). Without a chance it is 100. A move with `Status` as its category and power 0 does no damage and only applies its effects.

| Effect | What it does |
|---|---|
| `burn` | Loses 6% of max HP every 6 seconds and does half physical damage. Fire types cannot burn. |
| `poison` | Loses 12% of max HP every 6 seconds. Poison and Steel types cannot be poisoned. |
| `paralysis` | Half Speed, and 25% of move attempts fail. Electric types cannot be paralyzed. |
| `freeze` | Cannot use moves. Thaws 20% of the time each second, or at once when hit by a Fire move. Ice types cannot freeze. |
| `sleep` | Cannot use moves for 4 seconds, then wakes by itself. A damaging hit does not wake it. |
| `confusion` | Lasts 5 seconds. A third of move attempts hurt the user instead (40 power, no type). |
| `flinch` | Loses the next move attempt within 1.5 seconds. |
| `heal+N` | Restores N% of max HP. With `self.` it is the user (Recover is `self.heal+50`). |
| `drain+N` | Restores N% of the damage the move dealt, to the user with `self.` (Giga Drain is `self.drain+50`). |
| `hits+N` | Hits a fixed number of times from 2 to 10. Power is the power of each strike. |
| `multihit` | Hits 2–5 times, with probabilities of 35%, 35%, 15% and 15%. |
| `recoil+N` | The caster loses 1/N of the HP the target actually lost, rounded to the nearest HP with a minimum of 1 on a damaging hit. |
| `protect` | With `self.`: every move aimed at the user fails for 6 seconds (a blue PROTECT tag shows). Burn and poison still tick. |
| `cure` | Clears a major status. Rest is `self.cure/self.heal+100/self.sleep`. |
| `atk` `def` `spatk` `spdef` `speed` `accuracy` with `+N` or `-N` | Moves that stat's stage, from -6 to +6. Each stage multiplies the stat by (2+n)/2, or 2/(2-n) below zero. Accuracy uses (3+n)/3. |

Multi-hit checks accuracy once and rolls damage for each strike. The strikes resolve at impact, and secondary effects roll once per impact. Misses, protection and immunity cause zero recoil. Recoil follows the same fainting rule as the cast that caused it.

In `abilities.txt`, `recoil: immune` prevents the caster from taking move recoil (Rock Head). `hits: max` uses the maximum strike count on a variable multi-hit move that connects (Skill Link). Volt Absorb and Water Absorb heal from their corresponding move types. A pack can name these abilities through its `Ability` or `Abilities` XML, or through `roster.txt`.

**Speed changes how fast the mascot moves.** Its Speed stage multiplies how far it travels each tick: +2 is double, +4 triple, +6 quadruple, and -2 is half down to a quarter at -6. Paralysis halves it again. Dragging, falling, being thrown or carried and spawned move effects are not affected. The extra distance is added after the behavior moves, so a fast mascot can stop a few pixels past an edge it would normally turn at.

A mascot has one major status at a time (burn, poison, paralysis, freeze, sleep), and a new one does not replace it. Status and stages are per instance, clear when it recovers from fainting, and are not saved. Only moves cast from the Moves submenu apply them, and the status gates only those casts: a frozen or flinching mascot does not lose its own idle behaviors.

While a mascot has a status, a stage change or has taken damage it shows a small badge on its top-left corner. A health bar sits on top (green above half, yellow above a fifth, red below) and shows whenever the mascot is hurt, even with no status. Under it: a coloured square with an icon for the major status (yellow bolt, red flame, purple drop, blue snowflake, grey-blue Z), purple tags for confusion and flinch, and pills in the style of Pokemon Showdown for stages (green `Atk +2`, red `SpD -1`). The badge is a click-through window that follows the mascot and exists only while there is something to show.

## Weather and terrain

Time rule: 1 turn = 6 seconds, so a 30 second field lasts 5 turns, burn and poison tick every 6 seconds and Protect lasts 6 seconds.

`img/moves/conf/field.txt` (header documents every key) defines the weather (`Rain`, `Sun`, `Sandstorm`, `Snow`) and terrain (`Electric`, `Grassy`, `Misty`, `Psychic`). A move starts one with `effect=self.<name>`, where the name is the effect name lowercased with letters only (`self.rain`, `self.electricterrain`). Only one weather and one terrain are active; a new one replaces the old of the same kind, and everything is global. Rules: `boost` scales damage by move type, `defend` scales Defense by the defender's type, `chip` and `heal` apply every 6 seconds, `block` stops new status conditions.

Terrain `sprite:` (an image in `img/moves`, plus `motion`, `rate`, `life`, `size`, `alpha`, `frames`, `speed`, `range`, `sway`; see the header of `field.txt`) adds an effect layer over the desktop floor, stacked like weather; the terrain colour is also a thin line above the taskbar. Weather `tint`/`screen`/`mascots` keys wash the desktop and add a small tint to mascots with Ambient Lighting on (`Mascot.updateAmbientTint`). The terrain line goes just above the taskbar edge (or the screen bottom when the taskbar is hidden or a fullscreen app is up).

### Moves and abilities that use the field

Inside a move's `effect=` list (all non-`self.`, and allowed on Status moves too): `fpower<field>+N` or `-N` changes power by N%, `facc<field>+N` sets accuracy to N%, `fheal<field>+N` replaces the move's `heal+N` while that field runs, and the markers `weatherball` and `terrainpulse` make the move take the active weather's or terrain's `ball:` type from `field.txt` and double its power. A field key is the effect name lowercased with letters only (`rain`, `electricterrain`). The orb colour stays the move's listed type.

Abilities use `field-set`, `field-speed`, `field-heal`, `field-power`, `field-evasion`, `field-immune` and `field-cure` (see the header of `abilities.txt`). `field-set` applies at spawn and then every N seconds (default 60) only while that weather/terrain slot is empty.

## Status configuration

`img/moves/conf/status.txt` (header documents every key) holds each status's numbers: `damage` and `interval` (burn, poison), `stat` scaling (burn `atk 50%`, paralysis `speed 50%`), `fail` (paralysis cast failure), `thaw`, `seconds` (sleep, confusion, flinch, Protect), `self-hit` and `power` (confusion), plus `color` and `icon`. Icons are 22x22 white-on-transparent PNGs in `img/moves` (`status_burn.png` and so on); a status without a file draws the built-in glyph. Speed stages change how many behavior steps run per tick, so transitions and animations keep their timing.

## Held items

`img/moves/conf/items.txt` (header documents every key) lists the held items; a mascot holds one, picked in the Build window and saved as `battleItem` next to its ability. Rules: `boost` (type damage), `damage` (all, physical or special), `super`, `stat` (atk/def/spatk/spdef scaling), `speed`, `self-damage` (Life Orb), `regen` (Leftovers; with types, other types lose it), `retaliate` (Rocky Helmet, touching moves only), `sash`, `use-when` + `use` (berries), `choice`, `field-immune` and `field-extend`. Used-up items return 60 seconds later. A Choice item locks the Moves menu to the last cast move for 30 seconds.

## Battle builds

Right-click a mascot and choose **Build** to inspect its live HP and battle profile, choose an ability and assign up to four distinct moves. The **Moves** menu follows the slot order. Builds are per instance and use the pack's existing **Save Data** setting for persistence across restarts.

The Build window also shows the selected ability's description and, for the move selected in either list, its type, category (Physical, Special or Status), power, accuracy and secondary effects. They are read from the move's action attributes, so they cannot drift from what the move does. Add `MoveEffects="Pushes back; Flinches 10%"` to an action to list secondary effects. That text is only a label: it does not make anything happen, and effects the engine already applies (a non-damage `ForceEffect`) are listed automatically.

A mascot pack can declare ability choices and restrict the shared moves it can learn in the root of `actions.xml`.

~~~xml
<Mascot Ability="Earth Eater">
    <Abilities>
        <Ability Name="Earth Eater"/>
        <Ability Name="Static"/>
    </Abilities>
    <Moveset>
        <Move Name="Ember"/>
    </Moveset>
    <!-- ActionList goes here -->
</Mascot>
~~~

An omitted `Moveset` gives access to the shared library and the pack personal moves. An empty `Moveset` allows no moves. The root `Ability` is the default when present. Ability names without an engine implementation can be selected and displayed.

## Personal moves

A pack can expose an existing behavior as a personal move:

```xml
<PersonalMoves>
    <Move Name="Visor Beam" Behavior="VisorBeamAttack"/>
</PersonalMoves>
```

A menu cast supplies the clicked aim point to beams and damaging scans. Use `BeamMoveHitEffect="Damage"` for menu casts and `BeamHitEffect="Damage"` for beams that also damage outside the move menu. They share `BeamHitPower`, `BeamHitType`, `BeamHitAccuracy`, and `BeamHitCategory="Special"` for special damage. A `ScanMove` with positive `ScanPower` deals battle damage at the end of the target reaction when it defines the requested behavior. Its terminal `SelfDestruct` resolves the attack. Targets without the reaction take damage on contact. Set `ScanPull` to use actor-authored movement for any target, for example `ScanPull="20:0,2:-10,6:0,8:8,8:16,8:4,17:0"`. Each phase gives its duration in ticks and horizontal speed at scale 1. Positive speeds pull toward the attacker, negative speeds push away, and damage resolves after the final phase. It also accepts `ScanType` and `ScanAccuracy`. Menu scans pursue the clicked mascot. Natural scans use their authored affordance. When both casts deal damage, they use the same damage rules. Lethal natural hits follow the pack's normal death handling.

## Shared moves

The **Moves** submenu can include personal actions and the shared attacks defined in `img/moves`. Select a move and left-click a screen location to aim. The reticle consumes that click. Escape or right-click cancels. Ember flies toward the selected point and can hit a mascot in its path. A self-targeted move (style `self` in `moves.txt`, such as Swords Dance or Recover) skips the aiming step and happens on the caster as soon as it is chosen, without turning it.

Koaibo's base HP, Attack, Defense, Special Attack, Special Defense and Speed are all 100. The pack's `HP` setting is its maximum health. Steel and Electric both count for matchup and same-type bonuses. Earth Eater absorbs a Ground move that lands and heals a quarter of maximum HP (`abilities.txt`). `ForceCategory="Special"` selects Special Attack and Special Defense.

Moves can live in one hidden image set that every mascot casts from, so each effect is drawn once. The bundled `img/moves` set holds the shared moves, which are lines in `img/moves/conf/moves.txt` (see Move catalog below), for example `Ember`. A caster spawns one with `Breed`:

```xml
<Action Name="CastEmber" Type="Embedded" Class="com.group_finity.mascot.action.Breed"
        BornMascot="moves" BornBehavior="Ember" BornOwned="true" BornX="-70" BornY="-70">
```

`BornOwned="true"` makes the spawned mascot fight with its caster's Attack and Type, copied at the moment of casting. It never hits its caster, other mascots' effects are never targets, and it ignores the Breeding and Transients switches. Give the move's action `ForceEffect="Damage" ForceTarget="Contact" ForcePower="40" ForceType="Fire" ForceConsume="true"` and end it with a `SelfDestruct` so a miss fizzles out. Mark the set hidden with an empty `conf/hidden.txt`. The set also needs `Fall`, `Dragged` and `Thrown`; in `moves` they just put the effect out. Sounds go in the pose XML of the move's own set.

## Fainting

A mascot that loses its last point to a `Damage` effect can play an animation before it is removed. Name a behavior on the pack's root element:

```xml
<Mascot HP="3" FaintBehavior="Faint" …>
```

A lethal hit from a cast started in the **Moves** submenu leaves the target gray and motionless at 0 HP. After one minute or a click on the mascot, it gets back up at full HP. A saved copy starts healthy after an application restart.

Define that behavior as a menu-free one with `Frequency="0"` and `Hidden="true"` and no `NextBehaviorList`. Its action plays once and the mascot is removed as soon as the action ends, without picking another behavior. While it plays the mascot cannot be targeted, damaged again or saved, and **HP** shows 0. If the mascot is grabbed, loses the floor or the behavior cannot start, it is removed immediately, and nothing can keep it alive past about 30 seconds. Without `FaintBehavior`, or when the behavior fails to start, the mascot is removed at once, as before. A self-destruct or the **Dismiss** command skips the faint.

## Beam hits

On a `BeamAttack`, add `BeamHitDamage="2"` to make a `Damage` hit take more than one point, or `BeamHitPower`, `BeamHitType` and `BeamHitAccuracy` to make it a battle move. Use `BeamHitEffect="Hop"`, `"Stumble"`, `"Behavior"`, `"Damage"`, or `"Dismiss"`. For the Behavior effect, supply `BeamHitBehavior`. By default the shaft and impact can each reach a target. Add `BeamHitZone="Impact"` to hit only the sphere where the beam lands, so mascots the shaft passes through are untouched. Each target is affected at most once per cast. The charging sigil and recovery frames have no hit effect.

```xml
<Action Name="VisorBeamDismiss" Type="Sequence" Loop="false">
    <ActionReference Name="VisorBeamMascot" BeamHitEffect="Damage"/>
</Action>
```

A beam aimed at the mouse that only hurts what its sphere touches:

```xml
<Action Name="VisorBeamMouseKill" Type="Sequence" Loop="false">
    <ActionReference Name="VisorBeamAttack" BeamHitEffect="Damage" BeamHitZone="Impact"/>
</Action>
```

The aim is locked on the cursor position when the cast starts. Use `BeamHitEffect="Dismiss"` instead to remove a hit mascot regardless of its HP.

Register the action in the actor's behavior list. Use `Frequency="0"` for a menu-only behavior. The bundled Koaibo pack includes the menu behaviors **CarryMascot**, **VisorBeamDismiss** and **VisorBeamMouseKill**. The ordinary visor attacks remain visual. The bundled **VisorBeamDismiss** behavior ID is retained for hotkey compatibility. That cast deals one damage per target hit.

For a lit campfire, put `ForceEffect="Hop" ForceTarget="Contact" ForceRange="3"` on the action that actually animates the fire. For the temperature-reactive packs, the regular idle goes through `ScaleWithLoad`. For a Frieren pack with `ZoltraakDynamicMascot`, the same beam example works by referencing that action.
