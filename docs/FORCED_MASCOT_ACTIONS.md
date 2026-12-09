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

Set a positive whole number on the mascot pack's root element, for example `<Mascot HP="3" …>` in `actions.xml`. The default is 1. A self-destruct attempt costs one point. A `Damage` effect costs `ForceDamage` points, or `BeamHitDamage` points for a beam, one by default, and never takes a mascot below zero. At zero HP the mascot is removed. The menu's **Dismiss** command and XML's explicit `Dismiss` effect remove the mascot immediately.

Damage belongs to the instance. A new clone starts at full HP, and a transformation carries the damage into the new form's maximum. **Save Data** preserves accumulated damage per copy. **Reveal Statistics → Variables** shows **HP** as remaining/maximum and **Damage** as the total points of damage taken.

## Battle stats

Add `Attack`, `Defense` and `Type` to the pack's root element:

```xml
<Mascot HP="100" Attack="70" Defense="45" Type="Fire" …>
```

Attack and Defense are whole numbers from 1 and default to 50. Without `Type`, the pack's type is guessed from the average colour of its `shime1.png`: red is Fire, blue Water, green Grass, yellow Electric, cyan Ice, violet Psychic, pink Fairy, dark brown Ground, near black Dark, grey Steel and white Normal. A bad or missing sprite gives Normal. Names can be any of the 18 Pokemon types, case-insensitive. A name outside them is neutral against everything.

A move with `ForcePower` above 0 (or `BeamHitPower` on a beam) takes points by the Pokemon formula at level 50: `(22 x power x attack / defense / 50 + 2)`, times 1.5 when the move's type matches the attacker's, times the type chart (2x, 0.5x or 0x), times a random 85 to 100 percent. Every hit takes at least 1 point unless the target is immune. Power 0 keeps the flat `ForceDamage` hit, which ignores stats and types. Scale HP to match: a power 40 hit between equal 50-stat mascots takes about 16 to 28 points. `ForceAccuracy` (or `BeamHitAccuracy`) is a percentage chance to land, and a miss still uses up the hit, so a beam is not rerolled while it passes.

```xml
<ActionReference Name="VisorBeamAttack" BeamHitEffect="Damage" BeamHitPower="60" BeamHitType="Electric" BeamHitAccuracy="90"/>
```

## Shared moves

Moves can live in one hidden image set that every mascot casts from, so each effect is drawn once. The bundled `img/moves` set holds an `Ember` fireball. A caster spawns one with `Breed`:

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
