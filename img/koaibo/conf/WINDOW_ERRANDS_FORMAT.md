# Custom window errand choreography

The current voice and chat commands use [individual window actions](../../../docs/WINDOW_ACTIONS.md) in ctions.xml and ehaviors.xml. This file describes the earlier errand animation format.

Each mascot may provide `img/<mascot name>/conf/window-errands.xml`. This file is **optional**:
existing Shimeji sets continue to use built-in `Jumping`, `Walk`, and `Fall` actions.

The file selects **actions defined in that mascot's `conf/actions.xml`**. For example:

```xml
<WindowErrands>
    <Leg Stage="Press" Action="ErrandJump" TimeoutMs="15000"/>
    <Leg Stage="BeforePress" Action="PressButton" TimeoutMs="5000"/>
    <Leg Stage="GrabFloor" Action="Run" TimeoutMs="60000"/>
    <Leg Stage="GrabAir" Action="ErrandJump" TimeoutMs="15000"/>
    <Leg Stage="Carry" Action="Walk" TimeoutMs="60000"/>
    <Leg Stage="Land" Action="Fall" TimeoutMs="8000"/>
    <Leg Stage="Recover" Action="Fall" TimeoutMs="8000"/>
    <PressTiming BeforeMs="100"/>
</WindowErrands>
```

The `Press` and `GrabAir` stages are given `TargetX` and `TargetY` values (screen coordinates),
and `GrabFloor` and `Carry` receive `TargetX`. Use actions that understand these parameters:
the built-in `Jumping` and `Walk` already do. `BeforePress`, `Land`, and `Recover` receive no
target parameters. Define custom actions in `actions.xml` using existing Shimeji XML syntax;
their poses, velocity, duration, and movement physics can be tuned there. For a different jump
speed, for example, create an `ErrandJump` action with your preferred `VelocityParam` and
point the corresponding stages at it. For a button press, create `PressButton` using a short
stationary animation; Java runs the native window operation **after that action finishes**.

`PressTiming BeforeMs` adds a short pause (0 to 5000 ms) between the approach/press animation
and the operation. Leg timeouts range from 100 to 120000 ms. Omitted stages retain their
built-in behavior; `BeforePress` is omitted by default. Invalid XML falls back to defaults.

A stage naming an action that is not in `actions.xml` uses its default instead (an
operation-specific stage uses the general `Press` or `BeforePress`), and the log names the mascot,
stage and action. A `Press` or `BeforePress` animation that fails or runs past its timeout never
stops the window operation. Grabbing or dismissing the mascot before the operation cancels it.

You can also customize the button animation **per operation** by adding `PressMinimize`,
`PressMaximize`, or `PressRestore` stages, and similarly `BeforePressMinimize`,
`BeforePressMaximize`, or `BeforePressRestore`. For instance, a mascot can play a different
button-pushing animation when minimizing versus maximizing. Unspecified operations use
`Press` and `BeforePress` as fallback. `PressFocus`/`BeforePressFocus` are also accepted.

Java still decides which window to target, which operation to execute, where the mascot should
go, and how to safely hold and release windows. The mascot XML controls **how** it moves and
performs the action, not its permission to manipulate windows. In particular, the native
minimize/maximize/restore operations are not XML commands. Existing Window Interaction settings
continue to apply.

The file is read when a window errand begins. Editing it or `actions.xml` while koaibo is
running may require restarting the mascot or application to load changes to the action set.
