# Automatic Koaibo facial reactions

`face-reactions.xml` controls **independent facial reactions**. It does not change
movement, actions, the manually selected expression, or eye-color tracking.

Each `<Reaction>` defines:

- `Expression`: built-in ID (`ANGRY`, `HAPPY`, etc.) or an installed custom PNG ID.
- `Frequency`: baseline expected reactions per minute (not a fixed interval).
- `Sensor`: optional `CPU_TEMP`, `CPU_USAGE`, `GPU_USAGE`, `RAM_USAGE`, or `CALM`.
- `Above`: optional threshold for the named sensor; a reading **strictly greater** triggers the boost.
- `Boost`: additional expected reactions per minute while the condition is met.

Examples:

```xml
<Reaction Expression="ANGRY" Frequency="0.15" Sensor="CPU_TEMP" Above="75" Boost="7.0" />
<Reaction Expression="heart_eyes" Frequency="0.1" Sensor="CALM" Boost="1.0" />
```

`CALM` means every available reading is below or equal to CPU 75°C, CPU usage
60%, GPU usage 50%, and RAM usage 80%. Missing sensors are ignored, but at
least one sensor must report a valid reading. Sensor errors never count as hot.

`CheckMs` sets the random evaluation period, `CooldownMs` sets the break after
each expression, and `MinDurationMs`/`MaxDurationMs` set its random duration.
All values are bounded when loaded. The engine chooses a reaction using the
weighted event rates; high sensor readings increase the *chance*, not guarantee
that the corresponding face appears. Rules are read at startup; restart after
editing this XML.

**Matching eye-color source:** If a reaction is selected while its CPU/GPU/RAM
condition is active, the eyes temporarily track that same resource. For example,
an Angry reaction caused by CPU heat tracks CPU temperature until it ends.
Baseline random reactions and `CALM` reactions keep the user's chosen color
source. When a reaction expires, the previous expression **and** tracked
resource return. Explicit XML action expressions take priority over automatic
reactions and keep the chosen color source while active.

The **Automatic reactions** checkbox in *Desktop & Tools → LED Face* disables
this independent mood layer. The menu-selected expression is always the
baseline, while an active XML action `Expression="..."` has higher priority
than automatic reactions. The checkbox state is saved per image set.
