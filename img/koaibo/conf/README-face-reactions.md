# Automatic facial reactions for mascot packs

`face-reactions.xml` controls independent facial reactions without changing movement or actions. It can temporarily change both the expression and eye-color source.

Each `<Reaction>` defines:

- `Expression`: built-in or custom PNG ID (including ORIGINAL).
- `Frequency`: baseline expected reactions per minute.
- `Sensor`: optional CPU_TEMP, CPU_USAGE, GPU_USAGE, RAM_USAGE or CALM.
- `Above`: a strictly greater reading triggers the boost.
- `Boost`: additional expected reactions per minute while the condition is met.
- `FaceColorSource` or `FaceColor`: optional explicit color source or fixed hex color, independent of the triggering metric.

`CALM` thresholds default to CPU temperature 75°C, CPU usage 60%, GPU usage 50% and RAM usage 80%. Override with `CalmCpuTemp`, `CalmCpuUsage`, `CalmGpuUsage`, `CalmRamUsage` on `<FaceReactions>`. Missing readings are ignored, but at least one must be valid.

`CheckMs` controls evaluation frequency; `CooldownMs` limits reaction changes. Resource-triggered moods persist while the trigger is active; baseline and CALM moods persist until another rule wins. The older duration attributes do not control expiry. Rules are probabilistic, not deterministic. Without an explicit color, boosted resource reactions track their trigger and other reactions inherit the instance baseline (pack default unless overridden in Universal Behaviours → Default eye tracking). Active action expressions and colors take priority; they expire with the action.

`AutomaticReactions="false"` in face.xml disables the layer. Universal Behaviours → Automatic face reactions provides a per-pack user opt-out. Respawn after editing the XML; transforms use the destination pack configuration.

See [XML-driven face control](../../../docs/FACE_CONTROL.md) for examples and precedence.
