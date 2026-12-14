# Koaibo development instructions

## Working directories and data ownership

Use Stable as the authoritative checkout for code, build scripts, shipped defaults and redistributable artwork. Use Desktop Shimeji Testing as the runtime working directory. Treat the older D-drive Testing checkout as historical unless the user explicitly asks to use it. See LOCAL_ENVIRONMENT.md for this workstation's paths.

The running app resolves conf/, img/ and sound/ relative to its working directory and writes state beside itself. Launch from the runtime or an isolated test installation. Keep the repository's conf/settings.properties suitable for a fresh installation. Before updating a runtime, inspect the exact destination files and compare local changes. Close the app before changing files it writes. Back up affected customized files outside img/ and preserve settings, hotkeys, credentials, mascot packs, artwork, sounds, per-mascot memory and saved instances. Apply only the intended delta. Never mirror a checkout over an installation or use a personal installation as a release template.

## Engine and compatibility

- Main handles startup and application configuration. Manager drives the tick loop. Mascot owns per-instance behavior, state and rendering. Keep the Windows window scanner off the tick path and consume one consistent snapshot. Preserve the image/bounds dirty check and redraw when animated tint or expression changes.
- Configuration resolves mascot XML and script expressions. Keep schema.properties and localized schema aliases consistent with the loader. Preserve existing action and behavior names, defaults, optional elements and legacy pack fallbacks. Exercise existing packs as well as a pack using any new field.
- Assistant components access the mascot through AssistantHost. Keep prompt construction, input, replies, action dispatch and memory in their existing assistant components. Preserve optional-provider and offline behavior, tool opt-ins and absolute executable lookup. Keep blocking inference, audio and sensor work away from rendering.
- Dynamic faces use per-set face configuration, pose orientation, expressions and reaction priorities. Preserve manual overrides, sensor reactions and the trigger shown in Reveal Statistics. See [face controls](docs/FACE_CONTROL.md) and [beam profiles](docs/BEAM_PROFILE.md).
- Keep saved instances compatible, including transforms and multi-instance restore. Preserve pinned keys on disk and per-instance behavior overrides in live settings. Keep memory and journals user-editable and exclude personal state from distribution. See [saved instances](docs/SAVED_INSTANCES.md).
- Trace existing callers and establish the root cause before introducing a workaround. Prefer general, data-driven implementations that preserve compatibility across imagesets. Preserve observable timing, threading, rendering, menu behavior and file formats outside the requested change. Consult [CLAUDE.md](CLAUDE.md) for implementation details, [TECHNICAL.md](TECHNICAL.md) for user-facing contracts and [README.md](README.md) for supported features.

## Mascot XML and sprites

Work in img/<set>/. conf/actions.xml selects poses, sprite paths, anchors, velocities and durations. conf/behaviors.xml selects actions and transitions. Check conf/face.xml for frame-specific orientation. Match path spelling and case exactly. Keep shared /Name.wav references resolvable under sound/. Keep optional features data-driven so existing third-party sets continue to load.

For the supplied koaibo set, retain shime1.png and use descriptive lowercase snake_case with zero-padded sequences. Keep legacy_ sprites, including frames without action references. On renames update runtime XML references, sprite_manifest.json and sprite_renumber_map.json together. Preserve pixel content, dimensions, anchors, timing and rotations for naming-only changes. Historical previews can retain historical names. Validate references and inspect flipped poses, wall and ceiling transitions and face overlays. See [sprite naming](img/koaibo/README_SPRITE_NAMES.md).

Keep movement continuous across floor, wall, ceiling and window transitions. Check approach, contact and departure frames for late wall contact, teleportation, single-frame jumps, reversed facing and discontinuous anchors. Match climbing velocity to planted hands and feet. Preserve intentional asymmetry, independently drawn facing directions and character-specific proportions. Limit isolated animation fixes to the affected frames.

Keep desktop input responsive and scaling interpolation smooth. Preserve forced expressions, reaction priorities, trigger reporting and beam alignment through flips and scale changes. Reuse parsed configuration, transformed images and tick state where valid. Keep unnecessary allocations, repeated lookups, image transformations and blocking calls out of the tick loop.

## Build and regression checks

For routine local changes, run checks targeted to the affected code or assets. Run the full regression suite before a requested push and as part of release verification.

Use the canonical [build, test and release procedure](TECHNICAL.md#building). Report implementation changes, automated results, runtime checks actually performed and visual checks awaiting user confirmation separately. Never silently skip tests or remove functionality to make a build pass.

## Git and release

Review branch, upstream, status and diff before editing or committing. Stage intended paths explicitly and inspect the staged diff for local paths, credentials, personal state, generated output and unrelated user work. Commit a coherent tested change when authorized. Before a requested push, verify origin, target branch and upstream changes. Preserve others' work and verify the pushed commit on GitHub. Treat committing, pushing, tagging and publishing as distinct actions within the user's requested scope.

Follow the release checklist in TECHNICAL.md, including binary staging, parity verification, installer regressions and provenance recording. Record release history in CHANGELOG.md.
