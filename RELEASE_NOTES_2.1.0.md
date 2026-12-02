# koaibo 2.1.0

ShimejiSRC is now **koaibo**! This release introduces a new default mascot,
a unified interface, expressive dynamic faces, and expanded desktop interactions.

## Highlights

- **Meet koaibo:** a new default robot companion, replacing the previously bundled mascot set.
- **Unified interface:** redesigned Settings, tray and mascot menus, dialogs, and Mascot Library, with four color themes plus custom colors.
- **Expressive eyes (experimental):** independent expressions and sensor-driven eye colors that respond to CPU temperature, CPU/GPU usage and RAM usage. Mascot authors can supply expression PNGs and configure frame-specific eye positions and reactions in XML.
- **Mascot Library:** browse, import, and manage companions in one place.
- **Window errands:** ask mascots to move, minimize, maximize, restore, or snap windows, and watch them perform the task.
- **Ambient Lighting:** mascots adapt to on-screen colors with adjustable strength, brightness, and saved profiles.
- **Bring your own AI:** optional OpenAI-compatible APIs or local servers; Ollama remains the default. (Contributed by 26th-Official.)

## Also improved

- Improved voice-name matching and time to finish speaking.
- Fullscreen/taskbar handling and multi-monitor workspace synchronization.
- Browser video tracking and play/pause/fullscreen commands.
- Chat bubble reuse, audio-capture lifecycle, and follow-up animations.
- Clearer icons, more efficient rendering, and smaller install packages.
- Expression and eye-color choices persist across restarts.

## Upgrading from 2.0

- The application files are `koaibo.exe` and `koaibo.jar`; the log is `koaiboLog0.log`.
- *Choose Mascot* and *Get Mascots* are combined in **Mascot Library**.
- NimROD and its theme editor are gone; use **Settings → Appearance → Color Themes**.
- Existing mascot packs still work; dynamic faces are opt-in.
- Reinstall `shimeji-video-tracker.xpi` (v2.4) if you use browser video tracking.

Please report problems with display scaling, multiple monitors, window interactions,
and the experimental dynamic-face features.

Developed by **kobitz, Claude, and Codex**, based on Shimeji-ee by Kilkakon
and the original Shimeji by Group Finity. Special thanks to 26th-Official.
