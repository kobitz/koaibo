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
| `ForceTarget` | `Nearby` selects the closest eligible mascot once per action. `Contact` acts when each mascot enters range. `Sweep` acts at most once per target during the action. Carry selects one eligible mascot in any mode. |
| `ForceHitBox` | Optional rectangle `x,y,width,height` at actor scale 1, relative to the anchor. Positive X is forward and positive Y is down. With `ForceRange="0"`, the target must overlap the rectangle. |
| `ForceRange` | Positive values allow a gap between opaque sprite bounds. Zero allows edge contact. Negative values require at least that many pixels of overlap on both axes. All values are at actor scale 1. Defaults to 100 for Nearby and 2 for Contact. |
| `ForceTargetSet` | Optional image-set name to select from. |
| `ForceBehavior` | The exact target behavior name for `ForceEffect="Behavior"`, for example a pack's `Run` or `Trip`. A target without that behavior is skipped. |
| `ForceActorBehavior` | Optional enabled behavior to start on the actor after a successful Nearby, Contact, or Sweep effect. The actor continues its current action on a miss. |
| `ForceTick`, `ForceEndTick` | First and optional last eligible tick in the actor's action, starting at 0. Both endpoints are inclusive. |
| `ForceCarryX`, `ForceCarryY` | Held mascot anchor relative to the carrier's anchor, in pixels at carrier scale 1. X follows facing and positive Y is down. Defaults to 42 and -54. |
| `ForceDamage` | Hit points a `Damage` effect takes, a whole number from 1. Defaults to 1. |
| `ForcePower`, `ForceType`, `ForceAccuracy` | Make a `Damage` effect a battle move. See Battle stats. Power defaults to 0 (a flat `ForceDamage` hit), type to Normal and accuracy to 100. |
| `ForceConsume` | `true` removes the acting mascot after its hit lands. For spawned projectiles. |
| `ForceDropTick` | Optional drop tick within the carrying action. Ending or interrupting the carrying action also releases the target. |

During a hop or carry, the target reuses its fall artwork where available. After release it resumes normal falling and landing. A user grab can take over. A paused mascot or a mascot being dragged by the user is ineligible as a new target. Contact is independent of the Collision setting. If a mascot is still touching when the user lets go, it can react on release.

## Knockback and throws

Each mascot starts at 0% knockback. A hit uses the target's **previous** percentage to scale both launch velocities, then adds points for the next hit. At 80%, a 24-pixel launch starts at about 43 pixels per tick. The meter is independent of HP and walking speed. It is saved with the instance and shown as **KB** in the battle overlay and **Knockback** in Reveal Statistics. XML expressions can read `mascot.knockbackPercent`.

The speed multiplier is `1 + min(percent, 200) / 100`. The meter can record up to 999%, and each velocity component is limited to 256 pixels per tick after scaling. Ordinary landings, lost footing and screen wrapping preserve the meter. It clears immediately after repositioning above the screen and on recovery from a faint. A launch that takes the entire sprite beyond an outside edge can trigger this reset. Hits and throws can cross a shared monitor edge even when Multiscreen is off. Screen Loop keeps its normal edge handling.

| XML attribute | Default and units |
| --- | --- |
| `ForceKnockbackX` | Horizontal pixels per tick at scale 1. Positive pushes away from the attacker, negative pulls toward it. For a carry, positive follows the carrier's facing. |
| `ForceKnockbackY` | Vertical pixels per tick. Negative launches upward. |
| `ForceKBDamage` | Whole percentage points added to the target once per successful impact. Zero leaves the meter unchanged. |
| `ForceThrowVX`, `ForceThrowVY` | Carry release velocity in pixels per tick at carrier scale 1. Defaults to a gentle drop. The corresponding knockback axes take precedence if supplied. |

For beams use `BeamHitKnockbackX`, `BeamHitKnockbackY` and `BeamHitKBDamage`. Scan actions use `ScanKnockbackX`, `ScanKnockbackY` and `ScanKBDamage`. In `moves.txt`, the equivalent options are `kbx=24, kby=-24, kbdamage=80`. Each field can be overridden independently. These options also follow a shared move into a personal move using `Like`.

Powered moves default to +1 point per point of listed power and a velocity of (15, -15) times power / 50. A power of 80 gives (24, -24) and +80 points. Status moves default to zero. Unpowered hops and flat hits default to (15, -15) and +5, stumbles to (8, -6) and +3. Damage moves respect the target pack's Hurt animation, reaction cooldown and opt-out. A forced `Behavior` can specify a launch before its requested behavior. Use `Hop` for an attack that never takes HP.

```xml
<Action Name="Uppercut" Type="Animate" ForceEffect="Hop" ForceTarget="Sweep"
        ForceTick="1" ForceEndTick="3" ForceHitBox="-38,-155,76,86" ForceRange="0"
        ForceKnockbackX="6" ForceKnockbackY="-33" ForceKBDamage="80">
    <Animation>
        <Pose Image="/shime1.png" ImageAnchor="64,128" Velocity="0,0" Duration="8"/>
    </Animation>
</Action>
```

Koaibo's **Throw Mascot** menu choice reuses **Carry Mascot**. The original action picks up a nearby target at tick 4 and releases it at tick 36. A throw adds 10 points by default. An interruption, an omitted drop tick or two zero velocities release the target without launching it or adding points.

```xml
<Behavior Name="ThrowMascot" Action="CarryMascot" Frequency="0"
          ForceThrowVX="24" ForceThrowVY="-18" ForceKBDamage="10"/>
```

## Hit points

Set a positive whole number on the mascot pack's root element, for example `<Mascot HP="3" …>` in `actions.xml`. The default is 50. A self-destruct attempt costs one point. A `Damage` effect costs `ForceDamage` points, or `BeamHitDamage` points for a beam, one by default, and never takes a mascot below zero. At zero HP the mascot is removed. The menu's **Dismiss** command and XML's explicit `Dismiss` effect remove the mascot immediately.

Damage belongs to the instance. A new clone starts at full HP, and a transformation carries the damage into the new form's maximum. **Save Data** preserves accumulated damage per copy. **Reveal Statistics → Variables** shows **HP** as remaining/maximum and **Damage** as the total points of damage taken.

## Battle stats

Add `Attack`, `Defense` and `Type` to the pack's root element:

```xml
<Mascot HP="100" Attack="70" Defense="45" Type="Fire" …>
```

Attack and Defense are whole numbers from 1 and default to 50. A pack with no `HP` gets the HP from its `roster.txt` line (`; stats` lists HP, Attack, Defense, Special Attack, Special Defense, Speed), and 1 when there is none. `; moves A, B` lists the moves the pack can learn (the pack's `Moveset` or the profile's `Learnset` wins) and `; build A, B` the moves it starts with. Roster names also match every image set that starts with them (`Eevee` covers `Eevee_Male_Shiny`). `python3 tools/make_roster.py 1` writes a generation of the Pokedex (types, abilities, stats, moves) into the roster from PokeAPI's data, one generation per run. Without `Type`, the pack's types come from `img/moves/conf/roster.txt` (see Battle data files). A pack listed nowhere gets a type guessed from the average colour of its `shime1.png`: red is Fire, blue Water, green Grass, yellow Electric, cyan Ice, violet Psychic, pink Fairy, dark brown Ground, near black Dark, grey Steel and white Normal. A bad or missing sprite gives Normal. Names are not case sensitive. A name that is not in `types.txt` is neutral against everything.

Speed sets the pace of movement and action animation. Packs with no Speed in their battle profile, XML or roster entry start at 100. Speed 50 runs at half pace, and Speed 200 runs at double pace. Training points add to Speed, then stat stages and paralysis scale it. At +6 stages, Speed 200 becomes 800, or eight times normal pace. Speed bonuses from held items and field abilities also apply. Dragging, falling, forced motion, fainting and spawned move effects keep their usual timing.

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
| `contact` | The caster leaps at the aimed point in a short arc. A glowing orb rides on the caster during the leap and deals the damage to the first mascot it touches. A pack's `CastMove` behavior is not used for contact moves. |
| `beam` | A ray coloured by the move's type. Use `beam=visor` for a straight ray, `beam=lightning` for a bolt, or `beam=wavy` for a wave. A beam with `from=sky` lands vertically and hits at its endpoint. |
| `area` | An orb travels to the aimed point, then a ring bursts there and hits each eligible mascot inside it. `radius=N` sets the ring radius at scale 1 (default 120 px, 1-512). |
| `self`, `substitute` | See below. |

Other options: `range=N` is how far from its target a caster may cast, in pixels at scale 1. The defaults are 300 for contact, 500 for orb and area, 1000 for beam, and unlimited for self and substitute. Set `range=0` for unlimited reach. Positive `priority=N` multiplies a finite base range by `1 + N`, including explicitly configured ranges. Zero and negative priority leave the range unchanged. Beyond range, a caster can move along its floor or ceiling, or jump into range from an attached surface. A repositioning jump stays within the current monitor. The cast is cancelled if the target remains out of reach. `sprite=name` uses `img/moves/name.png` or a numbered sprite sequence instead of the type orb. An orb or area projectile can also start over the aimed point with `from=sky`. An area move with `center=self` bursts around the caster without prompting for a target. `effect=pass` is Baton Pass: the target receives the caster's stat stages (added, kept within -6 to +6) and its confusion, and the caster loses them. Baton Pass throws a red baton (`baton.png`). A repositioning jump uses the pack’s jumping animation when available.

An omitted `Moveset` gives access to the shared library and the pack personal moves. An empty `Moveset` allows no moves. The root `Ability` is the default when present. Ability names without an engine implementation can be selected and displayed.

## Personal moves

A pack can expose an existing behavior as a personal move. Add `Like="Shared Move"` to give it that move's type, power, accuracy, category and effects (they replace the numbers on the action and the actions it plays, so the Build window and the damage agree) while the animation stays the pack's own:

```xml
<PersonalMoves>
    <Move Name="Visor Beam" Behavior="VisorBeamAttack"/>
    <Move Name="Hunt Mosscreep" Behavior="HuntMosscreep" Like="X-Scissor"/>
</PersonalMoves>
```

A pack can also choose which of its own behaviors plays when a move of each style is used. The behaviors must exist in the pack (hidden is fine) and should be pure animations, not attacks, because the shared move already deals the damage:

```xml
<MoveAnimations Orb="CastPose" Beam="CastPose" Area="CastPose" Contact="SwingPose" Self="CastPose" Hurt="OuchPose"/>
```

Every attribute is optional. Contact plays after the jump lands; the others play as the move is cast and replace the pack's `CastMove`. `Hurt` plays on this mascot when a move damages it without fainting it (at most once every 1.5 s); with none set it hops away from the attacker like the fireplaces do, and `Hurt="none"` turns that off. Stats do not need to be in the pack XML: use `battleprofile.txt` or `roster.txt` (XML `HP`/`Type` on the root still work for older packs).

A menu cast supplies the clicked aim point to beams and damaging scans. Use `BeamMoveHitEffect="Damage"` for menu casts and `BeamHitEffect="Damage"` for beams that also damage outside the move menu. They share `BeamHitPower`, `BeamHitType`, `BeamHitAccuracy`, and `BeamHitCategory="Special"` for special damage. A `ScanMove` with positive `ScanPower` deals battle damage at the end of the target reaction when it defines the requested behavior. Its terminal `SelfDestruct` resolves the attack. Targets without the reaction take damage on contact. Set `ScanPull` to use actor-authored movement for any target, for example `ScanPull="20:0,2:-10,6:0,8:8,8:16,8:4,17:0"`. Each phase gives its duration in ticks and horizontal speed at scale 1. Positive speeds pull toward the attacker, negative speeds push away, and damage resolves after the final phase. It also accepts `ScanType` and `ScanAccuracy`. Set `ScanHop="true"` to use the Hop reaction at impact and apply the existing damage after the hop finishes. For legacy hunts, the target reaction must end in `SelfDestruct` to signal impact. Menu scans pursue the clicked mascot. Natural scans use their authored affordance. When both casts deal damage, they use the same damage rules. Lethal natural hits follow the pack's normal death handling.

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

Register the action in the actor's behavior list. Use `Frequency="0"` for a menu-only behavior. The bundled Koaibo pack includes the menu behaviors **CarryMascot**, **ThrowMascot**, **VisorBeamDismiss** and **VisorBeamMouseKill**. The ordinary visor attacks remain visual. The bundled **VisorBeamDismiss** behavior ID is retained for hotkey compatibility. That cast deals one damage per target hit.

For a lit campfire, put `ForceEffect="Hop" ForceTarget="Contact" ForceRange="3"` on the action that actually animates the fire. For the temperature-reactive packs, the regular idle goes through `ScaleWithLoad`. For a Frieren pack with `ZoltraakDynamicMascot`, the same beam example works by referencing that action.

## Avoiding forced zones

Add `AvoidForcedZones="true"` to a `Move`-type action (Walk, Run, Dash, `MoveWithTurn` and the like) or its `ActionReference` and the mover will not walk into the reach of another mascot's active forced action. Its target is shortened so it stops `AvoidMargin` pixels (default 8, scaled with the mover) before the zone. Example:

```xml
<ActionReference Name="Walk" TargetX="${mascot.environment.workArea.left + Math.random() * 400}" AvoidForcedZones="true"/>
```

A zone is the `ForceHitBox`, or the actor's sprite bounds grown by `ForceRange` when there is no hit box (`Area` damage uses its radius). Every `ForceEffect` counts. A zone only counts while its trigger is live, that is between `ForceTick` and `ForceEndTick`, and for one-shot triggers until they have fired. Zones whose `ForceTargetSet` excludes the mover, or whose effect it is already immune to, are ignored. This covers the horizontal move only: `TargetY` and jumps are not checked. A mover that already stands inside or within the margin of a zone is not blocked, so it can walk out. A walk that ends at the zone edge finishes like any other arrival, so the behavior picks again next.
