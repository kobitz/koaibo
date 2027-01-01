# Changelog

Per-version release history for koaibo. Windows installers ship from **github.com/kobitz/koaibo/releases**; this file and the GitHub release notes are the changelog of record. Release mechanics live in `CLAUDE.md` → Distribution / Releases.

## Next

- Dice menu: roll a d20 with advantage or disadvantage, and set a bonus from -10 to +10 for each kind of die.

## v2.2.3

- A mascot with missing or unplayable sounds now runs without them and warns once, instead of failing to load.

## v2.2.2

- Linux: GNOME runs in compatibility mode again, so right-click menus open at the mascot, no longer raise the controls window, and mascots can pass the top of the screen.
- Linux: fixed mascots blinking on every frame change in compatibility mode.
- Linux: fixed flashes of boxes and leftover images behind mascots whose frames differ in size.
- Keep mascot and application menus separate: the Windows tray menu remains tied to tray-icon clicks, and a Wayland mascot right-click no longer raises the controls window.

## v2.2.1

- Linux: select native Wayland automatically for Wayland sessions, including sessions that also expose `DISPLAY`. `KOAIBO_WAYLAND=0` keeps the compatibility path available.
- Linux: place right-click menus at the native mascot click location, fixing popup placement on Wayland.
- Linux: avoid redundant native-surface resizes and update mascot input regions only when sprite opacity changes.
- Linux: mascots reach the true screen edges on GNOME, outside clicks close menus, and mascots stay above the desktop icons layer.
- Linux: the GNOME control window minimizes when closed, and its menus stay interactive in compatibility mode.

## v2.2.0

- Add Linux packages for Ubuntu 24.04 x86-64, GNOME and KDE Plasma on Wayland, and X11. Linux support is technically viable but has not been fully tested across hardware and desktop sessions.
- Add inventions, saved routines, held props, configurable mascot pickup and throws, and per-mascot knockback with cross-screen launches.
- Let GNOME mascots reach screen edges. Closing the Linux control window now minimizes it; use Quit to exit.
- Keep synthetic collision surfaces out of desktop-window pickup actions and include editor and dice reporting improvements.

## v2.1.6 Linux RC8

- Share one GTK helper across native Wayland mascots and overlays, route input per surface and restart stalled renderers. Refresh the GNOME extension for pooling. Older extensions retain per-window rendering.
- Clear per-instance wake targets and last inventions on disposal. Load saved routines asynchronously in pages and skip damaged files individually.
- Warm behavior conditions on the animation thread, reduce watchdog allocations and avoid a second full image during face recoloring. Reuse unchanged X11 input masks.

## v2.1.6 Linux RC7

- Add inventions, saved routines and held props with click-through rendering on native Wayland and X11.
- Support mascot pickup, carrying and throws, configurable knockback and per-mascot KB%. Launches can cross shared display edges.
- Keep mascot collision surfaces out of desktop window pickup actions. Include editor and dice reporting improvements.
- Run full regressions on Ubuntu and Windows and check prop placement, mirroring and dismissal on both Linux display backends.

## v2.1.6 Linux RC6

- Support stable updates from candidate installations. Preserve a previous runtime and remove only verified unchanged older copies.
- Check the GNOME session bus sender and helper role. Pin the dated AppImage runtime and exercise the audio opt-in lifecycle in CI.

- Use compositor logical monitor coordinates for physics, carrying, screen sampling and overlays. Refresh the layout on display changes.
- Honor Always on Top on native GNOME and Plasma surfaces. Stop treating fully covered background mascots as collision surfaces.
- Anchor native right-click menus to the controls window. Reuse pixel buffers and preserve authorized sharing when frames pause.

## v2.1.6 Linux RC5

- Read global pointer positions and per-monitor work areas from GNOME Shell and Plasma 6.
- Allow carrying across displays, reject stale window owners and reconcile blocked movement after 250 ms.
- Exit the GTK renderer cleanly when the input stream closes between frames.
- Share a consent-based ScreenCast portal session between ambient lighting and assistant vision. Keep X11 capture unchanged.

## v2.1.6 Linux RC4

- Bundle JetBrains Runtime for native Wayland controls and editor. Remove the mandatory XWayland package.
- Add a session-scoped Plasma 6 KWin script for native window detection, movement and actions.
- Render click-through badges, beams, field effects and console overlays on native GTK surfaces.
- Retry disconnected mascot surfaces and tolerate missing X displays in the window scanner.

## v2.1.6 Linux RC3

- Added native GTK Wayland mascot pointer handling, Plasma layer-shell placement and optional managed GNOME extension setup.
- Added firmware cooling profiles, GPU board power and NVIDIA DRM fallback monitoring.
- Swing tools still require XWayland. Native Plasma windows are outside the GNOME window bridge.

## v2.1.6 Linux RC2

- Added optional GTK Wayland mascot surfaces with GNOME positioning and retained XWayland input.
- Scheduled text now uses AT-SPI on both desktops with a draft fallback and no automatic submission.
- Added opt-in ThinkPad cooling with a kernel watchdog and automatic mode restoration.

## v2.1.6 Linux RC1

- Added trayless companion controls, per-display work areas, foreground application context and confirmed window close requests.
- Reconnect assistant audio after output changes and offer scheduled messages as editable drafts.
- Accept release candidate updates and retain the managed Linux profile. Preview 10 requires a one-time manual launcher upgrade.

## v2.1.6 Linux Preview 10

- Add an Ubuntu amd64 package with desktop launchers and dependency resolution, plus a Type 2 AppImage and standalone tarball.
- Add first-run setup, optional local speech setup and opt-in automatic Linux preview updates with digest checks and deferred activation.
- Keep installed app data in a persistent per-user profile, separate from portable copies.

## v2.1.6 Linux Preview 9

- Add reusable accelerated surfaces for weather and terrain on X11 and GNOME Wayland through XWayland. Add renderer selection and direct painting fallback.
- Reuse unchanged mascot window masks during movement and draw particles directly from the sprite sheet.
- Show per-GPU statistics, fan speeds, temperature and power readings in Reveal Statistics. Select a monitored adapter with KOAIBO_GPU.

## v2.1.6 Linux Preview 8

- Bundle the llama.cpp b13408 CPU and Vulkan runtime and enable local GGUF chat, vision projector and embedding controls.
- Add offline eSpeak NG, optional wake word setup and default microphone switching.
- Use the desktop keyring for new AI and integration credentials and live chat refresh tokens on Linux.

## v2.1.6 Linux Preview 7

- Route scanning, input selection and assistant desktop controls through shared desktop services.
- Add active-workspace window actions, selective restore, focus, snapping, volume and MPRIS controls on Linux.
- Update the optional GNOME extension for native window actions and explicitly allowed mouse and modifier shortcuts.

## v2.1.6 Linux Preview 6

- Capture the default microphone for local Whisper commands on X11 and GNOME Wayland. Run ./setup-voice.sh to set up recognition.
- Choose system audio separately in Voice & Audio. Fresh Linux installations leave both inputs and AI disabled.
- Default to the local Ollama provider on Linux and hide the Windows-only embedded engine.

## v2.1.6 Linux Preview 5 (combines Previews 1 to 5)

- Run Koaibo and Mascot Editor on x86-64 Ubuntu, on X11 or GNOME Wayland through XWayland, with transparent mascots on Java 17 and newer.
- Land on exposed app edges and carry movable windows when the pack supports it. A GNOME Shell extension adds native Wayland windows.
- Show click-through status badges, beams, weather and terrain.
- Configure keyboard shortcuts through X11 or the Wayland desktop portal, with a GNOME custom shortcut fallback.
- Sample the screen for ambient lighting and assistant capture, using OpenJDK 21 screen sharing on Wayland.
- Assistant mascots hear system audio through the default output monitor (needs pulseaudio-utils). Voice recognition uses a voice-env placed beside the app.
- Read CPU temperature, laptop battery and available NVIDIA, AMD and Intel GPU counters.
- Build and launch-check the Linux package in GitHub Actions alongside the Windows installer regression.

## v2.1.6 (Dec 2026)

- Add optional Hermes Agent conversations, local wake-word recognition, and Fish Audio and ElevenLabs replies.
- Import supported JSON Shimeji packs with PNG or WebP sprites.
- Check for updates to the official Koaibo release and verify the installer before running it.
- Preserve user files on uninstall and require running apps to close before updates.
- Check Java startup and verify the editor wrapper against its build.
- Share one video boundary snapshot per target search.
- **Counter stances.** An action with `CounterBehavior` takes no damage or knockback from an attack and answers with the named behavior.
- **Crouch on Down.** Packs with a `SteerCrouch` behavior crouch while Down is held on a floor. Down on a window still drops through it.
- Mascots no longer go after targets on the other side of a video's edge (inside to outside or the reverse).

## v2.1.5 (Dec 2026)

- **Dice themes.** Right-click a die and choose **Dice** to give all dice, or one die type, a theme: gems, Dragon, or the animated Cosmic, Black Hole, Demonic, Divine and Mystic.
- **A different look for a lucky or unlucky roll.** Pick another theme for the highest number, a 1, or any single number on one die type.
- **Make your own themes.** Set face, pattern, edge, number and glow colors, edge thickness, a PNG texture and an effect in `conf/dice-themes.properties`. See `docs/DICE_THEMES.md`.
- **Fix: AI replies stay out of live chat.** An AI message could reuse an idle Twitch or YouTube bubble, so replying to it posted your text to the stream.
- **Dragging holds chat fades.** Grabbing a mascot restores its visible messages, and they stay solid until you let go.
- **Chatter names stay with the mascot.** The name sits just above the mascot (below it when there is no room) and no longer moves with bubble stacking.

## v2.1.4 (Dec 2026)

- **Standalone Mascot Editor.** Open an `img` folder to create and edit Koaibo and Shimeji-ee mascot packs. Edit actions, behaviors, XML, frame order, timing and anchors. The preview supports scrubbing, half-speed playback, zoom, pan and onion skinning. The editor remembers your workspace between sessions.
- **Windows Setup includes Mascot Editor.** Launch it from Koaibo or the Start menu, or select the optional desktop shortcut during installation. The separate Windows editor download runs on 64-bit Java 17 or later and can open mascot packs without a Koaibo installation.
- **Movement and battle updates.** Directional movement and crest attacks use the appropriate animation paths. Speed affects mascot movement and actions, dice rolls scatter more naturally, and terrain effects and item-drop gravity have been tuned.
- **Independent Whisper voice commands.** Use local Whisper for voice commands while AI replies are disabled.

## v2.1.3 (Dec 2026)

- **Complete popup labels.** Menu rows reserve enough room for full captions alongside switches and submenu arrows.

- **Optional local AI download.** Windows Setup can download the official Gemma 4 E2B IT QAT model and vision projector with checksum verification. The task starts unchecked and keeps existing model files. Chat & AI points users to model setup when files are missing.
- **Clearer Chat & AI settings.** Provider-specific controls are grouped, and embedded model files and performance controls have separate sections.
- **Gentle drops and taskbar clearance.** A gentle release can settle a mascot on a nearby exposed floor. Bubbles keep the monitor work area as their fallback when a nearby window leaves too little room.
- **Mascot menu label.** The menu says Keep Only This Mascot.

- **Imported zips keep their sounds.** A `sound/` folder beside `img/` is now installed with the mascot, and classic `img/<name>/` packs without their own `conf/` import too.
- **Head pats beat short clicks.** A quick tap on a hotspot runs it instead of opening the battle panel.
- **Speech text stops at walls.** It stays inside the work area (not under a side taskbar) and on the mascot's side of a window it is holding.
- **Desktop responsiveness during local inference.** With desktop pacing enabled, direct requests can wait briefly for CPU and GPU headroom while the existing thinking dots animate. Smaller text batches and cooperative pauses give desktop rendering more room. Background requests yield under load, and pacing can be turned off in settings.

- **Built-in local AI on Windows x64.** Koaibo runs Gemma 4 E2B IT QAT through llama.cpp, with Vulkan GPU acceleration and CPU support. Use Chat Bubbles settings to download the default model and its matching vision projector or select your own compatible GGUF. Optional Ollama and OpenAI-compatible providers are still available.
- **Local model controls.** Choose GPU layers, CPU threads, and context size. Fresh installs use a 4096-token context. A separate compatible embedding model can power semantic drive search.
- **Assistant startup and replies.** Embedded background requests wait for the desktop to settle after launch. Direct prompts stay available during startup. Gemma's internal thought text stays out of mascot bubbles.
- **Upgrades preserve setup.** Existing provider choices and local customization carry forward. Switch to Built-in llama.cpp in settings to use the new engine.

- **Lower memory: mirrored sprites on demand.** A pack with no separate right-facing art used to keep every frame twice, once facing left and once mirrored, each with its own heap and native bitmap. The mirrored copy is now built the first time a mascot shows that frame facing right and released once nothing is showing it, which roughly halves the image memory of such packs (about 80 MB with a couple dozen mascots loaded). Mirroring is also faster.

- **Dice mascots.** Windows Setup includes d4, d6, d8, d10, d12 and d20. Enable them in the Mascot Library, then drag and release to roll. They tumble and bounce off exposed desktop and tracked video edges. Each die keeps its landing pose and announces the number on its largest visible face; when faces look about the same size, the higher one wins. A single d20 also calls out natural 20s and 1s.
- **Roll up to ten dice.** Right-click a die and choose **Dice** → **Roll**, **Roll 2**, through **Roll 10**. Extra dice match the original. One total appears when they have all settled. Click, pick up, or right-click any die in the batch to keep that die and clear the others. Batch dice pass through each other until the total appears, then normal collisions resume.
- **Stacking.** Enable **Mascot Collision** for the dice you want to stack. Release a die gently over the center of a settled die and it will seat on top. Off-center drops still tumble, and stacked dice fall if you take away their support.

- **Solid layered windows now cover what is behind them.** Surfaces hidden behind apps such as Claude's desktop app no longer catch mascots.
- **Quick Battle.** Short-click a mascot for HP, status, stat stages, and a two-column move menu. Assistant Mode adds the command field below the moves.
- **Orb Capsule storage popup.** Short-click the capsule to see captured mascots and release one directly from the list.
- **Individual movesets.** Copies of the same mascot can equip and save different moves without changing the image set's defaults.
- **Move visuals and range.** The shared catalog has new impact sprites, beams, streams, falling projectiles, and bursts. Bonemerang lands two strikes on a successful hit and flies back. Contact moves start their leap from up to 300 px at base scale, positive priority extends range, and mascots can jump into range from walls without wrapping across the screen.

- **Orb Capsule ships with Windows Setup.** Enable the installed Orb Capsule once in the Mascot Library. Throw it directly at a mascot on the floor, a wall, or the ceiling to store it. Right-click the ball and choose **Release** to bring that mascot back. Idle rolls and rebounds cannot capture.
- **Tidier tray menu.** Its switches are grouped into *Appearance & Sound* (now with Always On Top and the image filter) and *Windows & Interactions*. *Agent Tools* is renamed *Assistant Actions*, and *Reduce to One* is now *Keep Only One Mascot*.
- **Storage from the right-click badge.** Click **Storage** to see captured mascots, their saved HP and status, and any held items. Each ball keeps its own inventory across restarts. Stored mascots stay off the desktop until released.
- **Item mascots.** Orb Capsule rolls on its own between throws and ignores battle damage and forced battle effects. It has no HP bar, battle stats, ability, held-item slot, or move slots. Pack authors can opt into item behavior with `ItemMascot="true"`.
- **Battle effects and saves.** Windows Setup ships the shared move catalog and its sprites. Orb and ring sprites use shared neutral frames tinted by the move type or a configured color. Saved instances retain status, confusion, stat stages, and type boosts.

## v2.1.2 (Dec 2026)

- **Shared move effects:** Windows setup includes the hidden Moves pack. Its transparent thumbnail lets the app load it without a visible mascot portrait.

- **Windows startup:** packaged builds can load their installed language and schema files on Java 17.

- **Window contacts:** exposed walls, roofs and ceilings stay usable when windows overlap. Browser video walls keep the four climbable strips and their interior floor.
- **Background performance:** field overlays stop polling when idle, native weather draws more efficiently, and local speech resources are released when the last assistant switches off.
- **Mascot menu:** appearance controls are grouped together. A single sound row combines per-pack volume and mute, with the previous volume restored when unmuting.

- **Cast origin:** a pack can add `<MoveOrigin Condition= X= Y=/>` lines (first match wins; expressions see `mascot` and `target`) to say where a move's projectile or beam leaves the mascot, as a screen offset from its anchor. Without one, shots still leave the middle of the sprite. Frieren uses it for her staff on the floor, walls and ceiling.
- **Approach:** a mascot clinging to a wall no longer climbs toward an out-of-range target before casting an orb; it casts from where it is.
- **Move effects:** orb moves gain `tail=` (trail of shrinking sprites, optional `tailsprite=`), `stream=` (keeps firing for a few seconds) and `reverse=yes` (starts at the target and flies to the caster); beams gain `beam=wavy`, `width=` and `span=`. Rock and Fire types now use the new rock.png and fire1-3.png sprites. Flamethrower streams, Will-O-Wisp and Confuse Ray have tails, Absorb/Mega Drain/Giga Drain are reversed, Hydro Pump/Psybeam/Psywave are wavy beams, Moonblast falls from the sky.
- **Sleep:** a sleeping mascot plays its Sleep behavior (else Sit, else Stand), can't use moves or run automatic behaviors other than rest and falling, and the Moves menu is greyed out. Dragging or picking a behavior from the menu still works.
- **Badges:** health bars, status symbols and stat badges follow the mascot's anchor like chat bubbles, so they no longer drift when the sprite width changes.
- **Stat points:** each mascot has 63 points to spend in the Build window, at most 31 on one stat. Drag a bar (or use the wheel, or Up/Down and Left/Right) to spend them; Apply keeps them. The budget and limit are the `@points` and `@max` lines at the top of roster.txt. Points are saved per mascot, and with Save data on Apply also writes them to the battle profile's `HPChange`, `AttackChange` and so on, which are now the default points for that mascot instead of a creator-only bonus.
- **Build window:** descriptions word-wrap and the base stats are drawn as coloured bars with a total.
- **Abilities:** all 142 roster abilities that had no description now have one, and about 45 of them work (Blaze/Torrent/Overgrow/Swarm, Multiscale, Fur Coat, Solid Rock, Tinted Lens, Wonder Guard, Hyper Cutter, Clear Body, Defiant, Competitive, Moxie, Contrary, Simple, Compound Eyes, No Guard, Rough Skin, Pixilate and the other converters, Serene Grace, Shield Dust, Magic Guard, Poison Heal and more). The rest say "Not active yet." Keys are listed at the top of abilities.txt.
- **Hurt animation:** a mascot damaged without fainting plays its pack's `MoveAnimations Hurt` behavior, or hops away from the attacker by default (`Hurt="none"` disables it).
- **Move animations per style:** `<MoveAnimations Orb= Contact= Beam= Area= Self=/>` in a pack picks the behavior played for each move style (Contact plays after the jump). Casters now approach with their own Run/Walk/Dash facing the target and contact moves jump with the pack's Jumping action.
- **Baton Pass in rosters; lean battle-profile template:** `make_roster.py` output includes Baton Pass where eligible, Gardevoir is added by hand until generation 3, and new battle profiles no longer carry the per-move comment block.
- **Move range, leaps and bursts:** moves have a `range=` option (defaults: contact 90 px, orb and area 500). A caster aimed too far away walks along its surface until in range, then casts. Contact moves now make the caster leap at the target, dealing damage to whatever the orb on it touches. Area moves fly to the target and burst into a visible ring of the move's `radius=`.
- **Baton Pass:** a Status move that throws a baton; the target receives the thrower's stat stages and confusion.
- **Lightning beams:** `beam=lightning` draws a jagged bolt; `from=sky` drops it from the top of the screen onto the target. Thunderbolt and Psyshock use the bolt (Psyshock is now a beam) and Thunder falls from the sky.
- **Personal moves can copy a shared move:** `<Move Name="..." Behavior="..." Like="X-Scissor"/>` takes the shared move's type, power, accuracy, category and effects and keeps the pack's own animation, so Hunt Mosscreep and Zoltraak can be X-Scissor and Psyshock clones with their own animations.
- **Fix: mascots without a battle-profile Moves line failed to load** (NullPointerException in the default build, added with roster builds). They load again; with no profile Moves line they use the roster's `; build`, else all available moves as before.
- **Pokedex generations 1 and 2 in the roster, with movesets:** roster lines take `; moves ...` (what the pack can learn, only moves that exist in moves.txt) and `; build ...` (starting moves). A pack's `Moveset`, a profile's `Learnset` and a profile's `Moves` still win. `tools/make_roster.py <generation>` fills in a generation's types, abilities, stats and moves from PokeAPI's data (learnsets from the newest main-series game each Pokemon is in; starting build is its last four level-up moves by level 50). Generations 1 and 2 are in; run `python3 tools/make_roster.py 3` for the next.
- **Roster names can be less specific, and roster entries carry stats:** `Eevee` in `roster.txt` now covers `Eevee_Male`, `Eevee_Female_Shiny` and the rest (a longer name wins; matching ends at a separator or capital, so `Mew` does not cover `Mewtwo`). New `; stats HP/Atk/Def/SpA/SpD/Spe` gives base stats, used when the pack's XML and battle profile do not set them. The default HP of a mascot with no HP anywhere is back to 1. Charmander, Eevee, Espeon and Umbreon have Pokedex types, abilities and stats.
- **Weather default 15 fps:** `WeatherFrameRate` now ships as 15. It divides evenly into the 30 Hz overlay timer, so frames are evenly spaced, and it costs noticeably less Desktop Window Manager GPU than 20.
- **Partial updates for GPU effects:** weather and terrain tell Windows which parts of their window changed each frame (old and new position of every flake, streak, sand grain or sprite) so Desktop Window Manager recomposites only those. The sun glow and any settings change still update the whole window. `GpuDirtyRects=false` in `settings.properties` turns it off if a stale streak ever lingers on screen.
- **Less waiting on the GPU thread:** the GPU weather and terrain renderers ask Windows for the monitor layout twice a second instead of every 33 ms tick (it was a blocking call into the render thread each time).
- **Enable AI switch (Settings, Chat & AI):** `AiEnabled` (default on). Off means no model calls (requests fail at once with a message), the microphone, audio loopback and whisper process are stopped, and the situation model, drive indexer and reactions go back to sleep through the same path used when no mascot is in Assistant Mode. Takes effect when you press Done, no restart needed, and turning it back on wakes everything.
- **Overlays no longer fed back into ambient lighting:** weather/terrain windows are excluded from screen capture (`WDA_EXCLUDEFROMCAPTURE`, Windows 10 2004+), so full-screen animation no longer makes the desktop capture recompute every frame or tint the light with the weather. Side effect: screenshots and screen recordings don't show the weather/terrain overlays. GPU terrain floor effects (grass, mist, sparks) now use a window only as tall as their strip instead of the whole work area, which is much less for Desktop Window Manager to composite.
- **GPU terrain effects (prototype, off by default):** `GpuTerrain=true` in `conf/settings.properties` draws grass, mist, sparks and psychic glyphs with the native Direct2D renderer. Java still works out every sprite position (`FieldPainter.layoutTerrainEffect`, pixel-identical to before in the Java renderer) and the GPU draws them; any failure falls back to the Java windows. The terrain line stays in Java. `GpuWeather` and `GpuTerrain` are independent switches.
- **Cheaper ambient lighting:** the desktop capture now copies only the regions Windows reports as changed (the full copy remains for the first frame and moved regions), and changes under 0.5% of the screen wait up to 250 ms before the average is recomputed. New optional `AmbientLightingFps` (10-120, default 60) caps the capture rate.
- **GPU weather (prototype, off by default):** `GpuWeather=true` in `conf/settings.properties` draws rain, snow, sand, sun and their screen wash with Direct2D (`native/koaibo_gpu.cpp`) instead of Java windows, falling back to Java if it cannot start.
- **Separate frame rates:** weather uses `WeatherFrameRate` and terrain effects `TerrainFrameRate` (`settings.properties`, 1-30, default 20), and any field can set its own `fps` in `field.txt` (grass 15, mist 10 by default). Frames are paced from the previous due time so 12 fps really is 12, not 10. Terrain effects with nothing on screen (psychic eyes with no mascots nearby) are only checked a few times a second instead of being redrawn.
- **Health bars and status badges behave like chat bubbles:** they sit centred above the mascot with a small tail pointing at it, drop below the mascot when there is no room above, and clip against the screen edge with the tail sliding toward the mascot. Badges of nearby mascots stack away from the mascot (up when above, down when below).
- **Grass sways in waves:** nearby blades share a phase, so gusts roll along the floor with a slowly varying strength, with a small difference per blade.
- **Lighter terrain effects on the GPU:** floor effects (grass, mist, sparks) now use a thin window along the bottom instead of the whole monitor, and mascot effects (psychic eyes) only a box around the mascots on that monitor. Weather still covers the monitor; `WeatherFrameRate` in `settings.properties` (5-30, default 20) lowers its cost.
- **Health bars and status badges stack:** when mascots stand close together their badges no longer overlap; the older badge keeps its place and newer ones stack above it (below it when there is no room at the top of the screen), like chat bubbles.
- **Misty Terrain is twice as frequent and paler:** the mist spawns twice as often (so about twice as much of the screen is misty at once) and the sprite is half as saturated, closer to white than pink.
- **Grass lasts longer:** each blade stays 8 s (was 2.5 s) and they spawn about a third as often, keeping the same thickness but changing much more slowly.
- **Grassy Terrain is a low bed of grass:** blades are 5-12 px tall and far denser, and their count scales with the width of the monitor, so the grass blends into the terrain line instead of sprouting up from it.
- **Grassy Terrain grass is single blades:** short, sharp, tapered blades that spawn far more often and sway independently, instead of tall reed-like tufts (`fx_grass.png` is now a 3-frame strip of blades; `rate`, `life` and `size` in `field.txt`).
- **Electric sparks run on the terrain line:** the bolt's baseline now lies exactly on the line (it floated a few pixels above it) and jags upward from there.
- **Electric Terrain sparks sit on the terrain line:** each bolt now starts and ends on the floor line and jags upward from it instead of floating above.
- **Settings, Mascot Library and Build are independent windows:** each has its own taskbar button, they can all be open together, and Settings no longer blocks while open. Save/Cancel in one never touches another; after Settings is saved, or the Library applies a selection, the other open windows refresh (restyle, installed/active counts, Build readouts). Opening the Library from Settings no longer closes Settings. One Build window per mascot (opening it again focuses it).
- **Terrain effects:** Grassy Terrain grows and fades tufts of grass along the floor, Misty Terrain spreads banks of mist, Electric Terrain runs sparks across the floor, Psychic Terrain opens glowing eyes around mascots. Each is an image in `img/moves` (`fx_*.png`, regenerate with `tools/make_fx.py` or replace with your own) and `field.txt` sets its `sprite`, `motion`, `anchor`, `rate`, `life`, `size`, `alpha`, `frames`, `speed`, `range` and `sway`.
- **Weather tints mascots:** `tint`, `screen` and `mascots` keys in `field.txt` set the ambient light colour, how strongly it washes the desktop, and how strongly it colours mascots with Ambient Lighting on (rain dark blue, sun yellow, sandstorm tan, snow pale blue). Sandstorm's desktop haze is now the `screen` key.
- **Battle profiles:** `img/<set>/conf/battleprofile.txt` lists a mascot's type, stats, abilities, learnset and default build, and any line set there wins over `roster.txt` and the pack XML. It is written once if missing (all lines off). With Save data on, Apply in the Build window rewrites its Ability, HeldItem and Moves.
- **Default held items** in `roster.txt` with `; item <name>`.
- **`MaxMoves`** in `conf/settings.properties` sets how many moves can be equipped (default 4).
- **Terrain** is now a 2 px line just above the taskbar, moving to the screen edge under fullscreen, instead of a tint over the taskbar.
- **Weather stacking** is checked every frame: directly behind the highest normal window on each monitor. It stops redrawing while that window covers it, and `WeatherFrameRate` (default 20) can lower GPU use further. Overlay windows no longer share an owner, so restacking rain no longer disturbs the terrain line.
- **Sandstorm** screen tint is far fainter.
- **Terrain line is 2 px**, and weather no longer covers the whole monitor (it stops at the taskbar and a pixel short of the edge): a monitor-sized window is treated like a fullscreen app by Windows, which made the taskbar tint flicker whenever weather started, ended or was re-stacked.
- **Terrain tint:** a thread now keeps the tint above the taskbar every few milliseconds (the taskbar was putting itself back on top for a frame at random), and under a fullscreen application or video the tint drops to the same thin line along the bottom of the screen that is shown for a hidden taskbar.
- **Terrain tint flicker with weather:** weather re-stacked itself behind the active window once a second even when already in place, which made the screen redraw (a one-frame flicker). It now only re-stacks when the active window changes or when it is out of place.
- **Terrain tint no longer flickers:** the taskbar re-raises itself when another window is clicked and covered the tint until the next refresh. The tint is now re-raised above the taskbar every tick, and the thin line shown for a hidden taskbar is stronger.
- **Status numbers and icons are data:** `img/moves/conf/status.txt` sets burn/poison damage and interval, which stats a status changes (burn halves Attack, paralysis halves Speed), paralysis cast failure, thaw chance, sleep/confusion/flinch/Protect durations, confusion self-hit chance and power, and each badge colour and icon. The five badge icons are now images (`img/moves/status_*.png`) you can replace.
- **Speed changes no longer break transitions:** a Speed change now runs the whole behavior faster or slower in time (two steps per tick at +2) instead of pushing the mascot along, so floor-to-wall, fall-to-wall and jump transitions complete normally.
- **Weather and Always-on-Top stacking:** weather now stays directly behind the window you are using (above the desktop and inactive windows), and a mascot taken off Always on Top is placed behind the active window instead of jumping in front of it.
- **Assault Vest** stops its holder using Status moves (moves with no direct damage). **Weather rocks and Terrain Extender** now last twice as long, and a weather or terrain ability renews its own field, so Drizzle or Drought with a rock never lapses.
- **Held items:** pick one item per mascot in the Build window (49 in `img/moves/conf/items.txt`). Type boosters (Charcoal, Mystic Water and 16 more, +20%), Choice Band/Specs/Scarf (+50% but locked to the last Moves-menu move for 30 s), Life Orb, Expert Belt, Muscle Band, Wise Glasses, Leftovers, Black Sludge, 13 berries (Oran, Sitrus, Lum, the status berries, the stat berries), Focus Sash, Assault Vest, Rocky Helmet, Safety Goggles and the weather and terrain extending rocks. Berries and the Sash are used up and come back after 60 seconds. Saved with the mascot like its ability.
- **Toggleable behaviors in Set Behaviour:** a behavior with `Toggleable="true"` can be started from Set Behaviour again (while its checkbox is on) as well as toggled; only `Hidden` keeps one out of that list.
- **Field abilities and weather moves:** 22 new abilities in `abilities.txt`. Drizzle, Drought, Sand Stream, Snow Warning and the four Surge abilities bring weather or terrain when the mascot appears and again whenever it has ended (checked every 60 s). Swift Swim, Chlorophyll, Sand Rush, Slush Rush and Surge Surfer double movement speed in their field. Rain Dish, Ice Body, Dry Skin and Hydration recover or cure in it, Solar Power and Sand Force boost damage, Sand Veil and Snow Cloak dodge, and Overcoat, Sand Rush, Sand Force and Sand Veil take no sandstorm damage. Moves react too: Thunder and Hurricane always hit in rain and are 50% accurate in sun, Blizzard always hits in snow, Solar Beam and Solar Blade are halved in rain, sandstorm and snow, Moonlight, Synthesis and the new Morning Sun heal more in sun and less elsewhere, and Weather Ball, Terrain Pulse, Hydro Steam, Rising Voltage and Expanding Force follow the weather or terrain.
- **Weather and terrain:** new moves Rain Dance, Sunny Day, Sandstorm, Snowscape, Hail and Electric, Grassy, Misty and Psychic Terrain. One weather and one terrain run at a time for 30 seconds (5 turns); a new one replaces the old. Terrain tints the taskbar, weather draws on the desktop behind your windows so you mostly see it with everything minimized. Rules (damage boosts, sandstorm chip, grassy heal, status blocking) are in `img/moves/conf/field.txt`. Timing now follows 1 turn = 6 seconds: burn and poison tick every 6 s and Protect lasts 6 s.
- **228 more moves:** a second batch in `moves.txt` fills out every type (Earthquake, Fly, Volt Tackle, Leaf Storm, Dragon Dance-style buffs, Dark Void and more), using the area, multi-hit, recoil, drain, sleep and stat-change features. The catalog now has about 420 moves.
- **Abilities that do something:** about 30 new abilities in `abilities.txt` work, including Static, Flame Body, Poison Point, Intimidate, Flash Fire, Lightning Rod, Sap Sipper, Thick Fat, Speed Boost, Sturdy, Technician, Adaptability, Huge Power, Guts and the status-blocking ones (Limber, Insomnia and more). Contact moves now carry a contact marker for them.
- **Health bar on hurt mascots:** a mascot that has taken damage shows a green, yellow or red health bar on its top-left corner, above any status icon and stat pills.
- **Protect and more self moves:** Protect and Detect block every move aimed at the user for 6 seconds, and 15 more self buffs join Swords Dance and Agility (Barrier, Cosmic Power, Quiver Dance, Shell Smash and others).
- **Self moves skip aiming:** choosing a self-targeted move such as Swords Dance or Recover from the Moves submenu applies it at once instead of asking for a target.
- **Speed stages move mascots:** a Speed boost or drop now changes how far a mascot travels each tick (+2 double, +4 triple, +6 quadruple, -2 half), and paralysis halves it. New sleep status, Rest, healing moves (Recover, Roost and more) and draining moves (Giga Drain, Absorb and more).
- **Status effects and stat stages:** moves can burn, poison, paralyze, freeze, confuse, make flinch and raise or lower stats, with the chances from `moves.txt` (Ember burns 10% of the time). A badge on the mascot's top-left corner shows the status as a coloured icon square and each stat stage as a Showdown-style pill. Status moves (Thunder Wave, Swords Dance and 25 more) and self-lowering moves like Close Combat are in.
- **127 shared moves:** `moves.txt` now covers every type with common physical and special attacks, and lists secondary effects such as `effect=burn:10` for Ember. The effects are recorded but not applied yet.
- **Move catalog:** shared moves are now one line each in `img/moves/conf/moves.txt` (name, type, category, power, accuracy, style) with `orb`, `contact` and `beam` styles. Orbs are spheres, so they fly in any direction. Ember, Tackle, Water Gun and Thunderbolt are the first four, and `roster.txt` now uses the install's folder names.
- **Battle data in text files:** the type chart, mascot types (`roster.txt`) and ability effects now live in `img/moves/conf` instead of code, with dual types for Paimon, Mosscreeps, Mossflies and the Eevee line. Levitate makes Ground moves do nothing, and Earth Eater heals 25% instead. The Build window shows each ability's description and each move's type, category, power, accuracy and effects.

- **Default HP:** packs without an explicit HP value start with 50 maximum HP.

- **Personal moves:** a pack can register its own actions alongside shared moves such as Ember. Koaibo uses Visor Beam with Thunderbolt's damage profile.
- **Move fainting:** a lethal hit from the Moves submenu leaves the mascot gray and still. Actions that already dealt damage use the same damage rules and follow normal death handling outside the Moves submenu. It recovers at full HP after a minute or a click.

- **Mascot Build window:** inspect the live battle profile, choose an ability and equip up to four moves. Packs can restrict their moves in XML.

- **Targeted mascot moves:** Koaibo's Moves submenu aims Ember at the next left-click. Koaibo has Steel/Electric typing, Earth Eater, and six base stats of 100.

- **Koaibo Transform:** choose another installed mascot or a random form from the right-click menu. Koaibo keeps his glowing eyes and can transform back manually or occasionally on his own.

- **Mascot window actions:** Koaibo can jump to minimize, maximize, restore or close a window, snap or center it, or move it to another monitor. Voice and chat commands use the selected mascot's XML behavior.

- **Mascot hit points:** packs can set `HP` in XML. Damage is tracked per mascot and shown under Reveal Statistics. Koaibo starts with 3 HP, and its mascot-targeted beam deals one hit.
- **Battle stats and moves:** packs can set `Attack`, `Defense` and `Type` (guessed from the sprite's colour when absent), and a `Damage` hit with `ForcePower` or `BeamHitPower` takes points by a Pokemon-style formula with type effectiveness, same-type bonus and accuracy.
- **Shared moves:** a hidden `moves` set holds spawned effects such as the new `Ember` fireball. `BornOwned="true"` on `Breed` makes a spawn fight with its caster's stats, and koaibo gets a `CastEmber` behavior to try it.
- **Variable damage and fainting:** `ForceDamage` and `BeamHitDamage` set how many hit points a hit takes, and a pack can name a `FaintBehavior` that plays before a mascot is removed at zero HP.
- **Mouse-targeted kill beam:** Koaibo's new **VisorBeamMouseKill** menu behavior aims a visor beam at the cursor and damages only mascots caught in the sphere where it lands. Packs can do the same with `BeamHitZone="Impact"`.
- **One-way mascot actions:** packs can trigger hops, stumbles, named behaviors, carries and dismissal from their own XML. Beams can opt in to hitting mascots.
- **Emit Light controls:** adjust the range and intensity of sprite and beam lighting in **Settings → Appearance → Mascot Display & Effects**. The sliders preview live, and Done saves the changes.
- **Nearby mascot lighting:** enable **Emit Light** under a mascot's **Universal Behaviours** to share the colour of its animated sprite with nearby mascots that have **Ambient Lighting** enabled. Beam attacks light their path by default and glow more strongly at the contact point.
- **Faster Ambient Lighting response:** Windows can sample desktop colour on the GPU at up to about 60 Hz and repaint mascot lighting between animation ticks. Choose **GPU (more responsive)** or **CPU** under Ambient Lighting. Unsupported displays use CPU capture automatically.

## v2.1.1 (Dec 2026)

- **Independent Save Data:** per-image-set saved populations and individual settings are independent of per-mascot location pins. Existing pinned eye-tracking preferences migrate.
- **Individual face tracking:** choose a baseline sensor per mascot instance under Universal Behaviours; Save Data preserves it independently of other instances and temporary XML/reaction overrides.
- **XML-driven dynamic faces:** mascot packs define their default expression, tracked sensor, action color overrides and ambient reaction rules. The experimental LED Face menu is replaced by an optional automatic face reactions toggle under Universal Behaviours. Transforms reload the destination face policy.
- **Custom dynamic face colors:** mascot packs can configure source eye colors, detection thresholds, sensor palettes and ranges in `face.xml`; visor beams inherit the displayed face color. Frames without anchors respect the automatic detection opt-out.
- **Smoother scaling on animated mascots:** any mascot pack can opt into exact-size rendering with `ScaleRenderExact="true"` on its `<Mascot>` XML root, keeping animated resizing and transformations smooth without hardcoded mascot names. Existing Campfire packs need this attribute in each form or a per-set settings override; other packs keep asynchronous rendering by default.
- **Voice recognition recovers from a stuck server:** if speech recognition times out twice in a row, koaibo now restarts it instead of timing out on every later command.
- **Beam attack:** mascot packs can now cast a spell beam at the cursor, the screen edge or another mascot (Frieren's Zoltraak uses it).
- **Customizable visor beams:** any pack can choose aperture, thickness, impact radius, colour and cast expressions; beam phase timing is configurable in either style. Visor origins now follow the actual rendered sprite anchor and scale.
- **Sleepy blob matches koaibo's size:** the flattened poses (frames 43 and 87) were drawn smaller than the rest; the blob is now scaled up so its head matches.
- **Ambient Lighting:** renamed the screen-reactive lighting feature and its built-in Default profile, including configuration keys.
- **Custom window errands:** mascot packs can choose their own errand animations in `conf/window-errands.xml`. A misspelled action falls back to the default, a failed button animation no longer blocks the window command, and grabbing or dismissing the mascot cancels it.
- **Faster Ambient Lighting:** mascots follow changes in on-screen lighting much sooner.
- **Smoother surface transitions:** new squash, roll,
  attachment and detachment animations for koaibo's
  floor, wall and ceiling interactions.
- **Airborne wall contact:** configurable early wall
  detection during jumps and falls.
- **Saved mascot restoration:** fixed duplicate mascot
  spawning when restoring transformed instances.
- **Legacy mascot compatibility:** improved importing
  older Shimeji ZIP packages.
- **Voice commands:** improved recognition and routing
  of window and browser playback commands.
- **Window detection:** fixed invalid jump targets
  when no active window is available.
- **Documentation:** redesigned README, official
  website and expanded mascot creator guides.

## v2.1.0 (Dec 2026)

- **Fullscreen/taskbar recovery:** Mascots now refresh their work-area boundaries from the shared monitor cache even while interacting with a locked window, preventing individual mascots from retaining stale taskbar edges.
- **Mascot pack safety:** Original faces now recolor only known eye areas; user-selected expressions disable automatic reactions, invalid face XML is throttled, more mascot folder names work, face-authoring guides ship with builds, and voice aliases match whole words. Removed the bundled short `ko` alias.
- **Persistent LED moods:** Sensor-triggered expressions remain while the triggering system metric stays above its XML threshold. Random expressions remain until another reaction takes over; cooldowns still prevent rapid switching. XML duration settings are now ignored.
- **Mascot-authored LED faces:** Optional `conf/face.xml` enables independent expressions for any mascot pack, with automatic eye detection or per-frame coordinates and rotations, configurable PNG mask dimensions and optional ambient reactions. Koaibo's pose hints now live in XML.
- **Matching LED sensor colors:** Sensor-triggered facial reactions temporarily track the resource that caused them (CPU temperature, GPU load, RAM load or CPU load), then restore the mascot's selected eye-color source when the reaction ends. Random/calm reactions keep the existing color tracking.
- **Context-aware LED moods:** Koaibo changes expression without interrupting movement. Configurable XML frequencies favor Angry above 75°C CPU temperature, Squint above 50% GPU load, Sleepy above 80% RAM load, Surprised above 60% CPU load, and Happy when the system is calm. Sensor-triggered moods persist while their condition remains active, and automatic reactions can be toggled off in the mascot's LED Face menu.
- **Remember LED faces:** Mascots restore the last selected expression and sensor-driven eye color after restart; pinned mascots keep individual saved choices, while ordinary mascots inherit their image-set's last selection. Temporary XML action expressions are never saved.
- **Editable Koaibo LED expressions:** All nine non-original built-in expressions are now 128×64 PNG masks that users can edit, and custom PNGs under `expressions/custom/` appear automatically in the mascot menu and work in XML actions. Includes a positioning guide and sample heart eyes; Java drawings remain as fallback if built-in files are missing.
- **XML-driven LED expressions:** An action or action reference can set `Expression="HAPPY"` (or another LED expression) temporarily; when it ends or is interrupted the mascot's selected expression returns automatically. Eye-color tracking continues independently.
- **Experimental dynamic Koaibo face:** All 131 frames support independent expressions (original, neutral, happy, squint, sleepy, angry, sad, relaxed, surprised and exclamation) and eye colors, including climbing, ceiling and rolling poses. The original setting retains authored eye shapes; the other expressions draw over a clean visor. Eye colors can remain blue or track CPU temperature (50–78°C), CPU usage, RAM usage or GPU usage (0–100%) along a blue → green → yellow → orange → red gradient. Options are under *Desktop & Tools → LED Face*.
- **Clearer navigation:** Each Settings section and both Mascot Library pages have their own theme-aware icon.
- **Readable disabled buttons:** Inactive *Call Another* labels remain legible across all four color themes.
- **Redesigned interface:** Settings, the tray menu, mascot menus, dialogs and controls share one modern style. The NimROD theme library and its Theme Editor are gone. Redesign by Codex.
- **Color themes** (Settings -> Appearance -> Color Themes): Koaibo Dark, Midnight Violet, Arctic Blue, Light or your own colors. Previews live; *Done* saves, *Cancel* restores.
- **Settings has a sidebar** with eight pages, including a language selector and an Advanced page (bubble window reuse, Ollama keep-alive and CPU cap, log folder). Opening Settings no longer pauses the mascots.
- **Mascot Library** replaces *Choose Mascot* and *Get Mascots* in the tray: select installed mascots, browse the catalog or import a ZIP.
- **Mascot menu:** click the mascot's portrait or name to call another. Toggles moved under *Desktop & Tools* and *More Dismiss Options*; *Follow Cursor* was removed (the behaviour is still under *Set Behaviour*).
- **Chat bubbles reuse their windows** for back-to-back reactions, and are redrawn before reappearing so old text cannot flash.
- **Audio capture stays off:** a reaction already in flight can no longer restart system-audio capture after the last assistant is turned off.
- **Sharper About icon:** Settings -> About shows the 112 px art at full size, and stays sharp with Windows display scaling.
- **The program is now koaibo:** `koaibo.exe` / `koaibo.jar`, tray tooltip, log file `koaiboLog0.log`. *Choose Shimeji* is now *Choose Mascot* and *Call Shimeji* is *Call Mascot* (English). Settings and mascots are unaffected.
- **Follow-up animations work again** (koaibo and the default `conf/behaviors.xml`): the 7 `<NextBehavior>` blocks were being ignored. *Chase Mouse* now appears under Set Behaviour, and a mascot facing the cursor sometimes jumps to it.
- **Smaller download:** builds include only the images each mascot's XML uses and its `conf` files.
- **New default mascot: koaibo.** The previous bundled mascots (the original Shimeji, Hornet and her needle, Holo, Paimon, 2B, the campfires, Mosscreeps and Mossflies) are no longer included, and a fresh install starts with koaibo.
- **Ambient Lighting settings** on Appearance -> Mascot Display & Effects: Strength and Brightness sliders and a profile list with *Save* / *Save as...*. The built-in profile is **Default** (0.50 / 0.90); the defaults change from strength 0.45, brightness 1.00. Slider and profile changes show live; *Cancel* or closing the window puts the old values back. Saving or deleting a profile (red X in the dropdown, not on Default or the selected one) takes effect at once.
- **Clones start tinted** under Ambient Lighting instead of appearing untinted and fading in.
- **Settings and the mascot windows are normal windows:** taskbar button, minimize and maximize.
- **Get Mascots remembers the folder** last used by *Import .zip*.
- **New icon, sharp at every size:** `img/icon.ico` (exe, shortcuts, installer) now holds 16/20/24/32/40/48/64/96 px instead of only 16 px, which Windows stretched.
- **Video tracker (extension v2.4): leaving or closing a tab clears its video immediately.** The background script now deletes a tab's areas itself on tab switch/close and tells the tab to stop, each tab also re-checks every 0.5 s whether it is still the visible tab, and the page's own leave handler sends its deletes before clearing its state (v2.1 cleared it first, so nothing was sent and Shimeji only noticed when the 4 s expiry ran out).
- **Fullscreen = any window covering the monitor** (taskbar ignored): browsers in F11 or video fullscreen now behave like any other fullscreen app, with no extension involved. The extension (v2.2) no longer reports fullscreen and gained a toolbar badge (ON / ... / ?) that shows whether a tab is being tracked.
- **Ambient Lighting brightness**: `AmbientLightingBrightness` in `settings.properties` (default 1.0, range 0 to 1.5) scales the sampled screen light; lower values give a darker tint.
- **Video tracker works on any site you list in `VideoAreaAllowedHosts`**, including players embedded in an iframe from another domain, and recovers by itself after Shimeji restarts or you switch between tabs of the same site (extension v2.1; reinstall `shimeji-video-tracker.xpi`). Areas the browser stops refreshing expire after 4 s.
- "Full screen this video" now makes the browser window fullscreen (F11 style) and switches YouTube/Twitch to theater mode, because browsers refuse scripted video fullscreen. Reinstall `shimeji-video-tracker.xpi` (v2.0).
- **Ambient Lighting** (tray -> Allowed Behaviours): every mascot is tinted toward the average colour of the screen it stands on, so dark scenes darken them and bright or coloured ones light them. Off by default; local screen sampling only (about 3x/s, idle when off). The global switch leaves mascots that have their own tint alone; switching it on from a mascot's right-click -> Universal Behaviours overrides that mascot set's tints.
- On a fullscreen monitor the video-tracker edges are ignored: the screen's own floor, ceiling and sides are the workspace.
- Mascots on a browser video's edges follow scrolling smoothly: the extension reports per frame and Shimeji eases the video rect. Reinstall `shimeji-video-tracker.xpi` (v1.8).
- Video controls: "pause/play this video" (media key) and "full screen this video" (browser extension; YouTube, Twitch, Netflix); volume up/down/to N% unchanged. Reinstall the updated `shimeji-video-tracker.xpi` and add `netflix.com` to `VideoAreaAllowedHosts`.
- **Window errands phase 2: snap / center.** "Snap this to the left" (also right, top, bottom, center) is now done with the mascot's body: it grabs the window's nearest bottom corner, walks it to the matching corner of the target area and throws it into place (quick ease-out tween). Maximized windows are windowed first; same Window Interaction permission and `AgentVisualMoves` switch as phase 1.
- **The project is now called koaibo** (was the working title ShimejiSRC): About tab, installer (`installer\koaibo.iss`, `koaibo-Setup-<ver>.exe`, default folder `koaibo`), portable build folder `dist\koaibo`, README/CREDITS, the Get Mascots user-agent and default catalog URL (`github.com/kobitz/koaibo`), calendar-export IDs. The installer AppId is unchanged, so an existing install upgrades in place. Credits (Shimeji-ee / Kilkakon and the rest) are unchanged.
- **Voice: time to finish the command.** Saying just the name ("hey Hornet") or trailing off ("Hornet, can you...") no longer gets an instant reply: the call is held for `VoiceNameGraceMs` (default 4000, 0 = off) and joined with the next thing you say; if nothing follows, the mascot answers the name alone. One-word commands ("Hornet sit") and sentences that end normally stay instant.
- **Renamed Mascot Shop to Get Mascots** (tray button + window title). Removed two stray zips from `img/`.
- **Physical window errands (phase 1):** asking a mascot to maximize / restore / minimize a window, or to send it to another screen, is now done with its body instead of instantly. It jumps at the title-bar button (the mascot's own `Jumping` action, so any set works) and the window changes when it arrives; for a move it walks to the window's nearest bottom corner (jumping to it if it is off the floor), holds it at its feet, walks it across, sets it down, and maximizes it afterwards if it was maximized. A maximized window is first windowed by jumping at the maximize/restore button, then grabbed. If the user drags, maximizes or minimizes the window mid-carry the mascot lets go ("taken"). Minimized windows are restored directly (no taskbar to jump at). The menu item "Throwing Windows" is now **Window Interaction** (same `Throwing*` keys): a set with it off falls back to the old instant behaviour. `AgentVisualMoves=false` also turns the visible version off. Pure planner `WindowErrandPlan` + director `WindowErrand` (fake-stage tests in `WindowErrandTest`); caption button positions are the stock Windows 10/11 metrics (`CaptionButtons`) and need on-hardware tuning.
- **Settings/debug polish:** Settings window default height trimmed to fit the General tab (Chat Bubbles already scrolls); About tab now reads ShimejiSRC 2.0, developed by kobitz, Claude and Codex, based on Shimeji-ee 1.0.23 by Kilkakon (GitHub + Shimeji-ee links replace Kilkakon's Discord/Patreon buttons); Reveal Statistics window puts the Behaviours/Variables tabs to the right of the readouts, and the Variables tab now also lists per-mascot `userData` (e.g. `dashStamp`) so it is no longer always empty.
- **Docs:** README/CLAUDE.md now state the design principle explicitly: once installed the app runs fully offline; weather, the Mascot Shop and the cloud AI provider are optional network extras.
- **Optional cloud / OpenAI-compatible AI provider** (contributed by 26th-Official) - Settings -> Chat Bubbles -> *AI Provider* lets the assistant use any OpenAI-compatible API (OpenAI, OpenRouter, Groq, Together) or a local OpenAI-style server (LM Studio, llama.cpp, vLLM) instead of Ollama. Local Ollama stays the default. The key lives in `conf/api.properties` (gitignored) or `SHIMEJI_AI_API_KEY`. Turning API mode on shows a one-time notice of what gets sent. Semantic drive search stays off in API mode unless `DriveSemanticRemote=true`, cached embeddings are tagged by model so switching providers rebuilds them, and `max_completion_tokens` is used for api.openai.com.

## v2.0 (Nov 2026)

The agent release: the mascot can act on your computer (opt-in), plus the Mascot Shop and a one-file installer.

- **Click away closes the right-click menu again** - the global mouse hook that does this was only registered when hotkey bindings existed, so a fresh install (no bindings) never dismissed the menu. The hook is now always registered.
- **Hide a mascot from the menus** - put an empty file named `hidden.txt` in a mascot's `conf` folder (`img\<Name>\conf\hidden.txt`) and it no longer appears in *Choose Shimeji* or gets picked by *Call Shimeji* / a tray click. It still loads and can be spawned by other mascots' behaviors, and a hidden set that is already running stays running when you change your selection. Meant for sidekick sets such as Hornet's Needle.
- **Cleaner installer bundle** - the installer is now built from the repo's own `conf\` and `img\` (default settings from `conf\settings.properties`), not from your personal install folder; stray files in `img\` are no longer swept up, and the setup wizard always shows the install-folder page.
- **Safe installer testing** - `installer\build-installer.bat 2.0 test` builds `dist\ShimejiSRC-Setup-2.0-TEST.exe`, a throwaway installer with its own app id, its own shortcuts and a default folder of `dist\test-install`, so trying it never touches (or replaces the uninstall entry of) your real or working install. A normal installer remembers where the same app was installed before and offers that folder again, which is how a test run can land on top of a working folder.
- **Smaller installer: Java is downloaded, not bundled** - `ShimejiSRC-Setup-<ver>.exe` no longer carries the ~150 MB `jre\` folder. At the end of the install it downloads a pinned Temurin 21 JRE (exact URL and SHA-256 are looked up from the Adoptium API when the installer is built, and Setup refuses a file that doesn't match), unpacks it to `<install>\jre` and shows progress in the wizard. Skipped if `jre\` already exists (upgrades). If the download fails (offline) Setup says so and carries on: the app then uses any Java 17+ on the machine. The uninstaller removes `jre\`. `installer\build-installer.ps1 -BundleJre` builds the old fully-offline installer. **Written without Windows/Inno Setup access: not compiled or run yet.**
- **Stacked chat bubbles: higher tails point steeper down** - the bubble nearest the mascot looks exactly as before; each bubble stacked above it leans its tail less (points more downward toward the mascot), easing from 1x to about 0.4x the further up it sits. The tip still lands on the mascot.
- **Voice: commands no longer cut off mid-sentence** - three causes fixed. (1) While anything was playing through the speakers the command window was capped at 3 s, which ends "hey holo, can you turn..." right there; it is now 7 s (12 s with quiet speakers, was 8). (2) A dip to 70% of the loudest syllable counted as silence, so a loud name followed by quieter words started the end-of-speech clock immediately; now it must drop below 40% of the peak AND sit near the noise floor. (3) The start of a phrase is no longer clipped: each recording now begins with the 0.6 s of audio from just before speech was detected. Default end-of-speech quiet raised from 1.2 s to 1.5 s (`VoiceSilenceHoldMs`, live). Trade-off: replies start about 0.3 s later.
- **Build.bat works on any machine** - new option [4] *Portable build*: runs Ant, finds Launch4j (your `LAUNCH4J`, `tools\launch4j`, or Program Files; offers to download it if missing), generates its config on the fly and produces `dist\ShimejiSRC\Shimeji.exe` with `conf\`, `img\` etc. beside it (bundled `jre\` if present, otherwise any installed Java 17+). Clear messages if Ant or the JDK is missing. Options [1]/[2] and `Build.local.bat` work exactly as before (and stay the default when `Build.local.bat` defines your Launch4j paths). **Untested on Windows at authoring time.** New `CREDITS.md`.
- **Agent: volume and media controls** - "turn down the volume" (a bit / a lot), "turn it up", "make it quieter", "set the volume to 30%", "mute", "pause the music", "skip this song", "go back a song". Sent as the same media keys a keyboard has, so they work with Spotify, browsers, anything. Setting an exact percent drops to zero first and steps up (the real level can't be read), mute is a toggle. Requests to shut down, restart, sleep, log off, close/kill, delete, install or uninstall are refused with "This action is not within my parameters." (the model is told to use the same line, and those verbs only count when aimed at a computer thing, so ordinary chat like "close enough" is untouched).
- **Agent: scheduling** - "play a sound in 20 minutes" / "remind me to stretch at 8:40pm" / "set a timer for 10 minutes" (shows the usual countdown bubble and plays a generated chime when it ends, `TimerSound=false` mutes it); "open youtube.com tomorrow at 9am" (web pages, files by name from your folders, programs by Start Menu name - never exes/scripts, re-checked when it fires); "add a meeting with Sam on Friday at 3pm to my calendar" (writes an `.ics` with a 10-minute alarm, opens it in your calendar app, and the mascot also reminds you); "what's scheduled" / "cancel that" / "cancel all my reminders". Schedules survive restarts (`agent-schedule.tsv`); anything more than 15 minutes late is reported as missed, never run. **Typing into another app later** ("ask claude to continue at 8:40pm") is a second opt-in, `AgentTypeEnabled=true`: at the time the mascot finds the window by title (an ambiguous or missing match does nothing), brings it to the front, checks it really has focus, and pastes the line + Enter. Only the active browser tab is findable (by its window title). Times are parsed from your own words only; the model cannot create schedule or typing actions.
- **Agent: file moves you can watch** — after you confirm, the mascot opens the source and destination folders as Explorer windows side by side (upper part of the screen, floor left clear), walks along the floor to the source, the file visibly flies out of that window onto the mascot (the file really leaves its folder: it is parked in a hidden `.shimeji-hold` folder beside it), carries it across, and drops it into the destination window. If the mascot can't make the trip it just does the move; a destination clash puts the file back; a crash mid-carry is repaired next start (`agent-holding.tsv`). `undo` still works. Set `AgentVisualMoves=false` for instant moves. Tidy-ups of many files stay instant.
- **Voice: longer pause allowed between words** — an utterance now ends after 1.2 s of quiet instead of 0.4 s, so short pauses no longer cut commands off. Tune with `VoiceSilenceHoldMs` (300-3000, live, no restart). Trade-off: replies start ~0.8 s later.
- **Agent: move windows between monitors, move files with a confirm bubble** — "move this to my other monitor" / "send Firefox to the second screen" / "move chrome to monitor 2" (other, next, left, right, primary, second, third) keeps the window's relative spot and size, shrinking only if it would not fit, and restores then re-maximizes a maximized window. "Move report.pdf to Documents" (or "...the budget file to the desktop") moves one loose file between Desktop/Documents/Downloads/Pictures/Videos/Music, your `AgentFolders`, or a folder directly inside them; ambiguity is asked about, nothing is overwritten, and `undo` puts it back. File moves and tidy-ups now ask through a small yes/no chat bubble above the mascot instead of a dialog: it fades out over its last 4 seconds and a bubble that fades away counts as "no" (hovering it pauses the countdown). Monitor rectangles come from Win32, the same coordinates as windows, so carrying/snapping stay correct on scaled displays.
- **One-file Windows installer** — `installer/build-installer.bat` assembles a scrubbed bundle from your install folder (allowlist + a scrub check that aborts if any `memory.json`/logs/chat/journal slipped in) and compiles `dist/ShimejiSRC-Setup-<version>.exe` with Inno Setup 6.3+ (`installer/ShimejiSRC.iss`): per-user install by default (the app writes next to itself), optional desktop/startup shortcuts, Start-menu entries incl. the Admin launcher and AI setup, optional AI setup after install, uninstaller that asks before deleting settings/memories. Which mascots ship is `installer/mascots.txt`; sounds are collected from their XML. Reinstalling never overwrites `settings.properties`.
- **Mascot Shop** — tray menu -> *Mascot Shop...*: browse a curated catalog (`conf/shop_catalog.json`, fetched from `ShopCatalogUrl`, default the repo copy, with the bundled file as offline fallback). Free redistributable mascots install in one click (https only, SHA-256 verified, safe unzip: no path escapes, no program files, size/entry caps, never overwrites an existing mascot). Creator-hosted mascots (Cachomon, DeviantArt, Patreon...) open the creator's page and are brought in with *Import .zip* - the shop never scrapes or re-hosts them. New classes in `shop/`; `ShopTest`.
- **Agent tools (opt-in)** — with `AgentEnabled=true` the mascot can act on request: focus/minimize/maximize/restore/snap another app's window by name, and tidy a folder (default `Downloads`, see `AgentFolders`) into Images/Documents/Archives/Audio/Video/Installers after you confirm a preview, with `undo`. Never deletes or overwrites; every move is journalled in `agent-journal.tsv`. Only your own messages can trigger actions (not on-screen text or overheard audio). Windows only for window control. Commands are read from your own words ("minimize my browser", "snap Notepad to the left", "clean up my Downloads", "undo"), so they work even if the model doesn't emit tags; with the agent off the mascot says how to turn it on and no longer claims abilities it lacks.
- **Fix: hard freeze (deadlock) in chat bubbles** — a bubble being shown from the tick thread could deadlock against the Swing thread repainting it (seen in the StallWatchdog log); the show now happens on the Swing thread. **Carry:** "carry my browser around for a minute" now parses the duration (a minute / a bit / a couple of minutes / N seconds-minutes); the mascot lets go if you drag, maximize or minimize the window yourself, and keeps holding it if you only resize it.
- **Hardening / hygiene (pre-2.1 audit)** — `nvidia-smi` is launched by absolute path (no cwd lookup under Admin.bat); the installer scrub now also removes `api.properties` and `agent-*.tsv`, and strips `AiApiKey` from the shipped default settings; the shipped default `settings.properties` no longer carries dev tuning (`OllamaResourceCap=0.125`, `OllamaKeepAliveSec=3`); agent state files are gitignored; stray `img/Hornet/conf/shimejiSRC fix path.md` removed.
- **Agent: "this window" works** — "minimize/maximize/restore this window" (also "it", "that window", "the current one") now acts on the window you were on; before, the phrase was dropped and the request fell through to the (possibly offline) chat model.
- **Agent commands no longer wait for the model** — "minimize my browser", "snap X left", "undo" etc. run immediately from your words (typed, voice or bubble reply), skip the chat reply, and work with Ollama off, like mascot actions.
- **Agent Tools and Weather toggles** - tray -> Allowed Behaviours now has **Agent Tools** (`AgentEnabled`) and **Weather (online)** (`WeatherEnabled`); both take effect immediately. **Weather is now off by default** (it was the one feature that contacted outside services, including a plain-HTTP IP lookup); tick the box to opt in.
- **Agent: window errands end when the goal is reached** - the errand finishes the moment the maximize/minimize/restore press lands (or the window arrives), instead of re-checking the window after the mascot falls and landing; if you restored or minimized the window in the meantime the mascot no longer jumps up and does it again.
- **Agent: other mascots ride a carried window** - a window being carried used to vanish from every mascot's surface scan, so mascots walking or climbing on it were left behind; now only the carrier ignores it, and the rest follow it as they would a window you drag.
- **Agent: held windows stay glued** — if you pick the mascot up (or it falls / is thrown) while it carries a window, the window rides along; the mascot waits for you to let go, lands, and resumes the walk instead of dropping the window.
- **mascot_patcher: Window Errand Readiness** — new patch that checks each mascot has the Walk / Jumping / Fall actions window errands use, adds the standard Fall when only that is missing, and warns about sets that cannot do errands.
- **Agent: monitor moves are thrown** — "send this to the other screen": the mascot grabs a corner of the window, lifts it and flings it in an arc onto the other monitor.
- **Agent: window help** — "This window" means the one in front when you clicked the mascot. "Move/snap this window left" works as a visible errand. (The instant "carry this window around"/"drop it" commands were removed in favour of physical errands.) "Clean up my drive/computer" now previews a Downloads tidy instead of the mascot suggesting files to delete.
- **Shop: full Cachomon list + thumbnails** — the status line shows "N of M mascots" when a filter is active; the catalog now lists every Safe-rated, downloadable Cachomon mascot (~320; link mode, Patreon exclusives flagged), each with a preview thumbnail loaded lazily (3 at a time), cached on disk in `cache/shop-previews`, disable with `ShopThumbnails=false`. New *More sources...* menu (DeviantArt, itch.io, BOOTH, Cachomon, Patreon), list scrolls to top on search, catalog cap raised to 2000, built-in copy split to stay under Java's 64 KB constant limit.
- **Behavior stats in assistant memory** — per image set, `memory.json` now keeps a `stats` object (lifetime totals plus per-day buckets, pruned to 8 days) for distance walked, time sat, jumps, times picked up and falls, counted automatically (hooks in `Move`, `Jump`/`ScanJump`/`ComplexJump`, `Fall`, `Dragged`, and any behavior whose name starts with a `Sit` word). New `Stat` action (`Counter="..."`, optional `Amount`) bumps a custom counter from XML, e.g. Hornet's "Mosscreeps hunted". Direct replies get one factual line ("Your own life (counted, not guessed) - today / this week / all-time"), non-zero items only. Counting only applies to sets that already have a `memory.json`; saves are throttled to every 30 s and flushed on exit. Needs `Counter`/`Amount` in the install `conf/schema.properties`.
- **Collision respects covering windows** — a mascot that isn't always-on-top (global and per-image-set) and is completely hidden behind another window stops acting as a surface until it is uncovered. Always-on-top mascots keep their collision.
- **Settings window taller** — the tray Settings dialog is 720 px tall (was 640, scaled by menu DPI, capped to the screen) so Done/Cancel are fully visible.
- **Freeze fix (likely)** — the first watchdog dump caught the Manager thread inside `Window.setBounds` (a synchronous native call that holds the AWT tree lock) while the Swing EDT was blocked waiting on that lock; with ~30 mascots a slow AWT toolkit thread turned into multi-second tick stalls. Steady-state frames no longer call `setBounds` (the layered-window update already moves/resizes the window); it is only used when a mascot is first shown.
- **Occlusion check no longer stalls the tick** — the covering-window check looked up each mascot's HWND via JAWT every frame, which needs the AWT lock the Swing EDT holds while repainting a translucent window (4.6 s stall caught by the watchdog). The HWND is now looked up once per window and cached. Watchdog GC figures corrected (they were cumulative).
- **Right-click menu diagnostics** — failures opening the menu are now logged (`[Menu] failed to open...`, with stack) instead of vanishing into the event thread's default handler, a slow event thread is logged (`[Menu] ... waited Nms`), and a stale "open" popup reference no longer blocks a new menu.
- **Deadlock fix (the 30-minute freeze)** — the watchdog dump showed a real ABBA deadlock: the tick thread held the mascot-list lock while entering `UserBehavior.next()`, while the Swing thread (a voice name-trigger running a behavior) held that `UserBehavior`'s monitor and asked for the mascot-list lock. Everything, including the right-click menu, died with the Swing thread. The per-mascot tick/apply loop now runs over a snapshot copy outside the list lock.
- **Second half of the deadlock** — `setBehaviorAll`, `setBehaviorAllSafe` (both) and `cancelHeldActions` (menu/hotkey paths) held the mascot-list lock while calling into behaviors, the reverse of what the tick thread does. They now work from a snapshot (`Manager.mascotsSnapshot()`), so no thread takes a behavior monitor while holding the list lock.
- **Cursor read off the tick** — the next watchdog dump caught the Manager thread in `MouseInfo.getPointerInfo()` (called once per mascot per tick; native AWT, waits on the AWT lock) while the Swing thread was inside a multi-second native `Window.setSize` resizing a chat bubble: a 5.5 s stall. The pointer position is now polled by a `CursorPoller` daemon thread (15 ms) and the tick just reads the cached value.
- **Watchdog samples earlier** — a 5.6 s tick stall was only noticed as it ended, so its dump showed an idle Manager. The watchdog now polls every 200 ms, dumps at 1.5 s (and again at 4 s if still stuck), and lists only the Manager/Swing threads plus running or blocked threads.
- **Work-area lookup off the tick** — the 1.5 s watchdog dump caught the Manager thread inside `SystemParametersInfoW` (called per mascot from `getWorkAreaRect`, along with `MonitorFromPoint`/`GetMonitorInfoW`) for 2.9 s while the Swing thread was inside `UpdateLayeredWindow` repainting a translucent window — the desktop was busy and every user32 call queued behind it. Monitor rects and work areas are now enumerated on the scanner thread once a second (`EnumDisplayMonitors`) and the tick does a pure-Java lookup; the old native path remains as a fallback until the table is first filled.
- **Script compile stalls** — two watchdog dumps (2.1 s and 2.7 s, Mario and Mosscreep) had the tick thread inside Nashorn: once compiling scripts while rebuilding a mascot's action tree (the `Script` constructor compiled each source to check syntax and threw the result away, so every behavior build recompiled everything), once in Nashorn's optimistic-type *recompilation* during `BehaviorBuilder.isEffective`. The constructor now stores the compiled script in the shared per-thread cache, and the engine runs with `--optimistic-types=false` so scripts are never recompiled mid-tick. Verified: arithmetic/overflow results, `load` removal, class filter and `java.awt.Point` allowance unchanged.
- **Freeze diagnostics** — new `StallWatchdog`: if a Manager tick runs, or the Swing event thread stops answering, for 4+ seconds it writes one `[StallWatchdog]` log record with every thread's stack, any deadlock, and GC time. `[TickWatch]` lines now include `gc=` (ms spent in GC during the tick).
- **Stale-schema safety** — the XML schema files are read from the install folder, so an install whose `conf/schema.properties` predates the jar made loading fail (`MissingResourceException ... SplashImages`) or broke `Jump`/`ScanInteract` actions (`Arc`/`Look`). `config/SchemaBundle` now supplies the new keys (`Look`, `Arc`, `SplashImages`) from the jar when the installed file lacks them; any other missing key still errors. Copying the new `conf/schema*.properties` into the install folder is still the right thing to do.
- **Kilkakon 1.0.23 parity** — ported the 1.0.23 features we were missing (we were on 1.0.22): new actions **`BringToFront`**, **`MinimizeIE`** (needs Throwing enabled), **`BreedFall`** and **`JumpWithIE`**; **`Arc`** attribute on `Jump`/`ScanJump`/`ComplexJump` (`false` = straight line); **`Look`** attribute on `ScanInteract` (`false` = don't turn toward the target); **multipage splash screens** (`<SplashImages><SplashImage>..` in info.xml, prev/next buttons in the Information window); **Reveal Statistics** now has *Behaviours* (history, newest first, capped at 200) and *Variables* tabs in place of the single Behaviour line; the out-of-memory dialog now resets `Scaling` to 1.0 and shows the heap available to Shimeji (both handlers merged into `Main.showMemoryError`); toggleable behaviours marked `Hidden` now appear in Personal Behaviours; selecting an image set whose child sets link back to it no longer loops forever. Already covered by existing features: per-Shimeji overrides of global toggles (our Universal Behaviours submenu + `*.mascotN` keys). **Not ported:** 1.0.23's under-the-hood image-storage rewrite (our image pipeline is heavily customised). Also `schema.properties` gains `Look`, `Arc`, `SplashImages`.
- **Animated thinking indicator** — the chat bubble's "Thinking..." text is replaced by dots that cycle `.` -> `..` -> `...` (400 ms per step), anchored so they don't jitter as the count changes.
- **Mascot Collision (universal behavior)** — new toggle: while on for a mascot's image set, other mascots treat it like a window (land/stand on it, climb it, etc.). The collision box is the smallest rectangle around the sprite's non-transparent pixels (alpha >= ~10%), so a 128x128 question block with a solid 64x64 middle collides as just that square. Right-click -> Universal Behaviours -> **Mascot Collision** (per image set, `Collision.imageset.<name>`) and tray -> Allowed Behaviours -> **Mascot Collision** (all; clears per-set overrides; `Collision`). Off by default. Windows only. Boxes are published each tick (`environment/CollisionRegistry`), so mascots standing on a moving one ride it.
- **Script sandbox: `java.awt.Point` allowed** — mascot scripts that build a `java.awt.Point` were being blocked by the tightened class filter; that inert value class is now allowed by default (everything else is still blocked unless listed in `ScriptAllowedClasses`).
- **Build cleanup** — removed the unused 25 MB `vosk` jar (it was being merged into the fat jar); `build.xml` now defaults to `jar`, drops the broken upstream `zip`/`zip_package` targets, declares UTF-8, and is versioned 1.9; `MANIFEST.MF` Class-Path case fixed (`jnativehook-2.2.2.jar`) and newline-terminated; `Build.bat` reads machine-specific paths from a gitignored `Build.local.bat`; `.gitattributes` keeps `*.bat` CRLF.
- **VideoAreaServer hardening** — web origins are now allowlisted (`VideoAreaAllowedHosts`, default `youtube.com,twitch.tv`; extension origins and Origin-less local requests still work) instead of `Access-Control-Allow-Origin: *`; request bodies capped at 2 KB; registered ids capped (64 entries / 64 chars). **If you extend the browser extension to more sites, add them to `VideoAreaAllowedHosts`.**
- **TempSensor.exe launched by absolute path** — `CpuTempMonitor` and `FanController` resolve it next to the jar/exe (new `InstallFiles`) instead of by bare name, closing an exe-planting path under the elevated `Admin.bat`.
- **Weather privacy** — new `WeatherEnabled` setting (default true; `false` = no outside lookups at all). README no longer claims "no cloud APIs": it now states that weather questions contact open-meteo (+ `ip-api.com`/`ipapi.co` for `WeatherLocation=auto`) and how to avoid it.
- **Mascot-script sandbox tightened** — mascot XML scripts can no longer name any Java class (`ScriptFilter` used to expose all of `com.group_finity.mascot.*`, which let a script from an untrusted mascot pack rewrite settings like `OllamaEndpoint` or reach `FanController`/`WhisperProcess`), and Nashorn's `load`/`loadWithNewGlobal`/`exit`/`quit` built-ins are removed (they could read files/URLs and kill the app). New `ScriptAllowedClasses` setting (exact class names) for a trusted script that really needs one; blocked attempts log a `[Script] … blocked` warning naming the class. **If a custom mascot stops behaving after updating, check ShimejieeLog for that warning.**

- **`Mascot.java` split, step 1** — 16 pure static text helpers (reply cleanup, timer/action-tag parsing, persona pronoun rewrite, query classifiers) moved to `assistant/ReplyText`; `Mascot.java` 5085 -> ~4700 lines. No behavior change (old vs new outputs byte-identical over ~30k test inputs).
- **`Mascot.java` split, step 2** — the ~700-line right-click menu (`showPopup`) and its two menu-item classes moved to `MascotPopupMenu`; `Mascot.java` ~4700 -> ~4000 lines. Pure move: the extracted method text is identical to the original apart from `Mascot.this`/field/method references now going through the mascot instance.
- **Fullscreen video: mascots no longer hop onto the taskbar** — the fullscreen-monitor set was published and then modified by the scanner thread (browser-reported fullscreen merged in afterwards), so the tick thread could briefly see the monitor as not fullscreen and the floor jumped to the taskbar. It is now built completely, published once as an immutable set, and held 1.5 s after the last sighting to absorb one-scan blips.
- **Chat bubble offset** — bubbles are now placed relative to the mascot's anchor (stable across frames) instead of the center of its current sprite rectangle, so they no longer shift when an action changes the sprite width. The bubble sits in front of the mascot by a configurable fraction of its height (new **Horizontal Offset** slider in Settings -> Chat Bubbles, `BubbleOffset`, default 50%); the tail points at the mascot's anchor. Screen-edge clamping and bubble-collision pushing are unchanged.
- **Sanitizer + Whisper launch hardening** — `ReplyText.sanitizeResponse` no longer passes a reply through raw when it *opens* with injected content (`##` / `u003c`): it now yields `(no response)` instead. `WhisperProcess` launches Python by absolute path from `PATH` (new `environment/ExecutableLocator`, skips the working directory and relative entries) instead of the bare name `python`, closing the planted-exe path under the elevated `Admin.bat`; new optional `WhisperPython` setting overrides the path. If Whisper stops starting after updating, check ShimejieeLog for `[Whisper] Python not found`.
- **ReplyText tests + data-file ignores** — `test/.../ReplyTextTest.java` (~100 checks over the pure text helpers); `.gitignore` now also covers `relationship_journal.txt`, `memory.json`, `driveindex.txt`, `driveembed.txt` (they stay plain, user-editable text by design; `chat.log` was already covered by `*.log`).
- **Assistant classes moved into `assistant/`** — `AssistantInput/Memory/Prompts/Reactions/Replies/Support` now live in the `assistant` package and depend on `AssistantHost` (grown to cover bubble/dialog/window-title/bubble-list/reply access) instead of `Mascot`; they call each other directly. Shared singletons (Ollama client, audio buffer + lock, last transcript, vision-model default, style rules) moved to `assistant/AssistantShared`. Same logic; `Mascot.java` ~2330 -> ~2325 lines (its remaining size is the mascot itself).
- **`AssistantHost` + first real decoupling** — new `assistant/AssistantHost` interface (what assistant classes may ask of a mascot); `Mascot` implements it. `AssistantActions` moved into the `assistant/` package and now depends only on that interface, with a fake-host test in `test/` (run instructions in CLAUDE.md -> Tests). `REMEMBER_TAG` moved to `ReplyText`. Behavior unchanged.
- **`Mascot.java` split, step 9** — screen capture, Ollama client factory and the fresh-bubble guard moved to `AssistantSupport`; `Mascot.java` ~2390 -> ~2330 lines. Identical method text; delegates left in `Mascot`.
- **`Mascot.java` split, step 8** — prompt construction (system/user prompt, personality, speech rule, weather/audio/situation context, persona rewrite; ~180 lines) moved to `AssistantPrompts`; `Mascot.java` ~2570 -> ~2390 lines. Identical method text; delegates left in `Mascot`.
- **`Mascot.java` split, step 7** — memory summarization (`AssistantMemory`) and action/timer tag handling (`AssistantActions`), ~330 lines; `Mascot.java` ~2900 -> ~2570 lines. Same pattern (identical method text, delegates left in `Mascot`).
- **`Mascot.java` split, step 6** — the typed-input dialog, text-input handler and bubble-reply handler (~270 lines) moved to `AssistantInput`; `Mascot.java` ~3200 -> ~2900 lines. Same pattern as steps 4-5 (identical method text, one-line delegates left in `Mascot`).
- **`Mascot.java` split, step 5** — voice name-trigger reply, peer reaction and screen query (~330 lines) moved to `AssistantReplies`; `Mascot.java` ~3500 -> ~3200 lines. Method text identical apart from `m.`/`Mascot.` member references; `Mascot` keeps one-line delegates.
- **Popup dismiss** — the 150 ms outside-click timer that force-closes the right-click menu now ignores the `IllegalComponentStateException` the NimROD look-and-feel throws when the menu was already closing (it printed a stack trace to the console; no functional effect).
- **`Mascot.java` split, step 4** — the four unprompted reactions (spontaneous comment, audio, vision glance, overheard user speech; ~500 lines) moved to `AssistantReactions`; `Mascot.java` ~4000 -> ~3500 lines. Method text identical apart from `m.`/`Mascot.` member references; `Mascot` keeps one-line delegates.
- **`Mascot.java` split, step 3** — the 4 global reaction-cooldown timers and their durations moved to `assistant/ReactionCooldowns` (static-imported, names and values unchanged). Prep for moving the `fire*Reaction` methods out next.
- **Script sandbox follow-up** — mascot scripts that fired behaviors on other mascots via `com.group_finity.mascot.Main` (Mario/Luigi stomp, block hit, mushroom) now use `mascot.manager.triggerBehavior(o, 'Name')`; see CLAUDE.md -> Scripting.

## v1.9 — June 26 2026

The deepest companion update since the AI layer, plus two architectural performance fixes.

- **Cross-signal fusion completed** — the shared `SituationModel` read is now injected into **every** unprompted reaction (peer, audio, vision, user-speech), not just direct replies + spontaneous. One shared `Mascot.situationBackground()` helper appends a labeled background-only clause so each reaction is informed by the whole picture of what the user is doing, not just its own trigger.
- **Relationship layer (first cut)** — (1) a shared, persisted **daily-activity journal** (`relationship_journal.txt`, 14 days) in `SituationModel`, with a recent-days digest injected into direct replies so the companion can reference the arc of the week ("you've been deep in that all week"); (2) per-mascot **relationship age** (`MascotMemory.firstSeenEpochDay`) — the memory block now carries a "you and this user go back N days (M exchanges)" line so depth accumulates. New setting `RelationshipJournalEnabled` (default true).
- **Performance — render dirty-check** — `Mascot.apply()` skips the layered-window composite when a mascot's frame + position are unchanged, so still mascots stop re-compositing 25×/sec. Removes the per-tick render pile-up that ballooned under GPU/CPU contention (e.g. an AI generation burst).
- **Performance — decoupled window scan** — the per-tick `EnumWindows` walk now runs on its own `WindowScanner` daemon (immutable snapshot via one `volatile`), so a slow scan under a CPU spike + window churn (loading a wall of browser tabs) can never stall the animation tick. Mascots read ≤~40ms-stale window geometry; the scan is off the critical path.
- **ConsoleReadout / ThirdPersonRewrite de-bespoked** — the 2B console readout is now an opt-in `<ConsoleReadout>` `<Information>` flag (2B carries it in its own XML; new `ConsoleReadout` schema key + whitelist entry); the Paimon third-person rewrite likewise reads its own `<ThirdPersonRewrite>` tag. No mascot name is hardcoded in Java for either.
- **Mario-family hotkeys** moved from the global `conf/hotkeys.properties` into per-mascot `img/<name>/conf/hotkeys.properties` (Mario, Luigi, Big Mario, Big Luigi).
- **Claude mascot** removed from the README cast (it was never in the shipped bundle); marked local-only.
- **Dev tooling:** `memory_auditor.pyw` (repo-only) — audits `chat.log` convergence + `memory.json` health, and can prune memory / repair persona `<SpeechRule>`s. Not shipped in the release bundle.

## v1.8 — June 25 2026

- **Configurable campfire transform temps** — `CampfireLitTemp` (75) / `CampfireBlueTemp` (80) in `settings.properties`, via a new generic `mascot.environment.setting('Key', default)` XML accessor any mascot can use.
- **2B `ConsoleReadout` click-through** (`WS_EX_TRANSPARENT`) — the readout window no longer catches the mouse.
- Peer-tone multi-line parse fix (one peer no longer absorbs a comma-joined `PEER_TONE` line).
- **Second release asset: `mascot_patcher.exe`** — standalone XML batch-editor, PyInstaller-built from `mascot_patcher.pyw`.
- First release since v1.3 with conf/img changes (swapped the 3 `img/Campfire*/conf/behaviors.xml` + added the two `settings.properties` keys). ~286 MB zipped.

## v1.7 — June 24 2026

- **Per-mascot hotkey files** — `img/<name>/conf/hotkeys.properties` (bare behavior names scoped to that image set, overriding the global `conf/hotkeys.properties` per combo).

## v1.6 — June 24 2026

- **CPU-load dispatch gate** — unprompted reactions + summarize/synth defer while `cpuLoad ≥ OllamaLoadGate` (60), dropped after 25s; keeps light-use temps under the campfire's 80 °C cooler-boost trigger (load leads temperature). Direct user replies never gated.
- **CoolerBoost 2 s turn-on debounce** — `FanController` requires blue fire to persist 2 s before the fans engage, so a self-resolving spike never triggers boost.

## v1.5 — June 20 2026

- **Dynamic-scale re-rasterize-from-source** — `ScalableNativeImage` draws from the full-res source PNG, not the global-baked bitmap, so global<1 + dynamic upscale rasterizes in one step instead of double-resampling (sharper resize).
- Right-click per-image-set SFX volume slider/label alignment cleanup.

## v1.4 — June 19 2026

- **Live global-Scaling fix** — changing the universal scale in Settings now invalidates the two static `Scaling` caches (`Mascot.cachedGlobalScaling`, `ActionBase.scalingConstant`), so anchors no longer keep the old scale (sprites had clipped through the floor / teleported on turn until restart).

## v1.3 — June 18 2026

- Behavior/action **transition (tween) system** + 2B sit-tween.
- Per-tick movement-delta fix (deltaX/Y now correct for fall/jump/throw).
- `ConsoleReadout` smoothDamp follow & WARNING/TickWatch/SEVERE token styling.

## v1.2 — June 16 2026

- Default model → `gemma4:e2b-it-qat`.
- 2B `ConsoleReadout` (bundles `conf/UbuntuMono-R.ttf`).
- peerTone validation + situational salience fix.

## v1.1 — June 14 2026

- Drive-context retrieval + gemma4 crawl mitigation.
- MIT `LICENSE` added.

## v1.0 — June 2026

- First public release.
