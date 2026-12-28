# koAIbo — Environment-Aware Desktop Mascots

A heavily modified fork of [Shimeji-ee](https://kilkakon.com/shimeji/) (an English edition of Group Finity's original Shimeji) — Java desktop mascots for Windows — with a local-first AI assistant layer added on top. You get the complete classic Shimeji experience *and* mascots that perceive your environment and react in character: what's on screen, what's playing through the speakers, what you say (to them or near them), system load, the weather, even the contents of local drives.

**Your data stays local by default, and once installed it runs fully offline.** No subscriptions, no accounts, no telemetry — LLM inference runs in-process through [llama.cpp](https://github.com/ggml-org/llama.cpp) and speech-to-text through [faster-whisper](https://github.com/SYSTRAN/faster-whisper) on CPU, and nothing about your screen, voice, files, or chats leaves the machine. The one exception is the weather lookup: when you ask a mascot about the weather, it contacts `api.open-meteo.com` — and with the default `WeatherLocation=auto`, also `ip-api.com` (falling back to `ipapi.co`), which sees your public IP to guess your city. Weather is **off by default**: turn on *Weather (online)* in the tray menu under Windows & Interactions (`WeatherEnabled=true`) to opt in, and set `WeatherLocation` to a city name to skip the IP lookup.

**Optional cloud mode.** You can instead point the assistant at an OpenAI-compatible API (see *Using a cloud / OpenAI-compatible API* below). In that mode your chats, screenshots, transcripts and window titles are sent to the provider you choose, so leave it off if that matters to you.

**▶ [Download from the releases page](https://github.com/kobitz/koaibo/releases)** — grab `koaibo-Setup-<version>.exe` and run it. No admin rights needed; the setup asks where to install (the default is per-user) and downloads a small Java runtime the first time, so it needs internet once. Select the optional **Download the local AI model (4.34 GB)** installer task, or get the verified files later in **Settings → Chat & AI → Provider & Models**. Then launch **koaibo** from the Start menu, or use the *Administrator - hardware sensors* shortcut for fan control and CPU-temperature features. Reinstalling, upgrading and uninstalling preserve your settings, memories and chat history.

## The basics

Mascots are animated sprites rendered as borderless, always-on-top windows, moved by a physics simulation — gravity, momentum, and edge collision. They walk, sit, climb, sleep, and fall. Run any number at once, mix image sets, and they span multiple monitors.

- **Drag & throw** — grab a mascot with the mouse; releasing imparts velocity, then gravity and collision take over and it bounces off the screen and window edges.
- **Window interaction** — mascots walk along the top edges of open windows, climb their sides, sit on them, and can grab a window to drag or throw it. Which apps are interactive is configurable.
- **Breeding** — a mascot clones itself onto the screen, so one character becomes many.

## Controlling them

**Right-click any mascot** for its menu:

- **Mascot name or portrait** — click the identity card at the top to call another of that character; the name highlights on hover. The context menu places its nearest pointed corner at your click, adjusting to the available space on the monitor.
- **Set Behaviour** — directly trigger any animation/behavior (sit, climb, jump, and so on).
- **Desktop & Tools** — restore windows, reveal statistics, and toggle Tooltip, Save Location, Manual Only, Assistant Mode, or Always On Top for this mascot.
- **Dismiss** — remove that one. Clicking anywhere else closes the menu.
- **More Dismiss Options** — remove others of the same set, everyone except this mascot, or all mascots.
- …plus a per-character sound-effects volume slider and personal-behaviour checkboxes; less-used toggles live under Desktop & Tools.

**The system-tray icon** manages all active mascots: add mascots, open the **Mascot Library** (choose installed mascots or discover/import new ones), *Keep Only One Mascot*, global switches grouped under *Appearance & Sound* and *Windows & Interactions*, open *Settings*, and quit (the classic "Bye bye"). Sets that carry a `hidden.txt` marker (see *Making your own*) don't appear in the library's Installed list or get picked by *Call Mascot*.

**Settings** cover global scale, always-on-top, multi-monitor mode, which apps' windows are interactive, and all of the assistant options below.
The **Mascots** section also shows your installed/active counts and links to the Mascot Library. Opening it from Settings asks before discarding unsaved edits. The **General** page contains Language; choose Done to apply a new language and reload the mascots. The tray still has a Language shortcut.
Under **Appearance → Color Themes**, choose Koaibo Dark, Midnight Violet, Arctic Blue, Light, or Custom. The theme previews immediately, but only Done saves it; Cancel restores the previous colors. Change any of the nine color roles to create a Custom theme. The same palette supplies the standard confirmation, file chooser and color picker dialogs, including their buttons, tabs, sliders, scrollbars, toggles and field borders; the old Theme Editor and NimROD dependency have been retired. On Windows 11, native title bars also follow the active palette, including those in the standalone editor.

## Hotkeys

Global keyboard and mouse shortcuts can trigger any behavior, configured in `conf/hotkeys.properties` (plus optional per-mascot files, below). Each line is `<combo>=<Behavior>`:

```
F1=Sit
ctrl+shift+J=Jump
RIGHT=Mario:MoveRight!hold
```

- **Combo** — modifiers (`ctrl`, `shift`, `alt`, `meta`) plus a key, joined with `+`. Keys use names like `F1`, `A`, `SPACE`, `ENTER`, `HOME`; mouse buttons are `MOUSE1`–`MOUSE5`. Case-insensitive.
- **Behavior** — any behavior name. By default it fires for *every* active mascot; prefix it with an image-set name (`Mario:MoveRight`) to target only that character.
- **`!hold`** — append it to loop the behavior for as long as the key is held (e.g. walk while held, stop on release) instead of firing once on press.

**Two files feed the same system.** The global `conf/hotkeys.properties` applies to every active mascot (or one, via the `ImageSet:Behavior` prefix). A per-mascot `img/<name>/conf/hotkeys.properties` is scoped to that character automatically — write **bare** behavior names, no prefix — and **overrides the global per key**: combos it defines win for that mascot, while combos it leaves out still inherit from the global file. Lines beginning with `#` are comments.

For example, `img/Frieren/conf/hotkeys.properties`:

```
F2=SitDown
```

makes only Frieren sit on `F2`, regardless of what the global file binds `F2` to — and Frieren still picks up every other global combo.

## Web video (browser extension)

A bundled Firefox extension (`shimeji-video-tracker.xpi`) lets mascots treat web videos as physical surfaces. The extension watches for video elements on a page (YouTube, Twitch, and the like) and reports each one's on-screen rectangle to a small HTTP server the app runs locally on `127.0.0.1:41221`. The engine treats those rectangles the same way it treats window edges — so a mascot can sit on, walk along, and climb the borders of a video playing in your browser, and it knows which site the video is on. The extension also reports when a tab enters or exits fullscreen, so mascots yield to fullscreen video.

On Windows, a video keeps four climbable strips, including the floor inside the player. Foreground windows hide only the parts of each strip they cover. The same rule applies to overlapping desktop windows, including exposed wall sections below a smaller foreground window.

Everything stays on localhost; no page data leaves the machine. Load `shimeji-video-tracker.xpi` in Firefox to enable it — without the extension there are simply no web-video surfaces, and nothing else changes.

## What the mascots can do (the AI layer)

- **Chat** — click-to-reply bubbles, typed input, persistent per-character memory (`memory.json`) with automatic summarization, keyword-gated permanent memories, and timers/reminders.
- **React to your screen** — periodic glances at the active window title and screen captures fed to a local vision model.
- **React to system audio** — a 15s WASAPI loopback buffer is transcribed (and auto-translated to English, e.g. for Japanese shows) so mascots can comment on videos, music, and calls.
- **React to your voice** — name triggers ("Koaibo, ...") answer directly; hotword→behavior dispatch fires animations instantly; overheard speech (talking on a call, reacting aloud) draws occasional in-character remarks, with transcript-level echo removal so speaker bleed isn't mistaken for the user.
- **Talk to each other** — peer reactions with per-character relationship tones, anti-style-contamination rules, and chain-depth caps.
- **Reflect the machine** — CPU/GPU/RAM/temperature exposed to behavior scripts: behaviors that react to CPU load, glitch animations under heavy load, sensor-driven tint overlays. On MSI laptops a mascot that broadcasts the `CoolerBoost` affordance drives the cooling, ramping both fans to max via Cooler Boost.
- **Know your files** — a local drive index answers file-aware questions through a query router: keyword (exact), semantic (vague topical recall via local `nomic-embed-text` embeddings), recency ("last thing I downloaded"), aggregate (counts/sizes/"what can I delete"), and folder listing. The index and embeddings never leave the machine.
- **Sense the situation** — a shared, continuously-sampled situational model fuses what you're doing (app sessions, activity tempo, audio, system load) into one read, so mascots react to your *state* — focused, multitasking, winding down — and speak when something actually changes, not on a blind timer. An optional small periodic LLM pass adds a one-line narrative + conservative mood.

## Agent tools (opt-in)

Off by default. Tick *Assistant Actions* in the tray menu under Windows & Interactions (or set `AgentEnabled=true` in `conf/settings.properties`), no restart needed, and a mascot can act on your computer when you ask it to in your own words (typed or spoken to it):

- **Windows** — Koaibo can minimize, maximize, restore a maximized window, close, snap, center, or move a window to another monitor. Each operation runs its own [mascot XML behavior](docs/WINDOW_ACTIONS.md). Try “minimize this window” or “move this window to my other screen.” Windows presents its usual save prompt when an app requires one.
- **Files** — tidy your Downloads folder by type, or move a named file to a folder, with a preview and a confirmation bubble first. Moves are journalled so you can say "undo", and nothing is ever deleted or overwritten. The mascot can walk a file between Explorer windows (`AgentVisualMoves=false` turns that off).
- **Scheduling** — "play a sound in 20 minutes", reminders with a countdown bubble, "open youtube.com tomorrow at 9am", calendar events (`.ics`), "what's scheduled", cancel. `AgentTypeEnabled=true` additionally allows "type this into the focused window at 8:40pm" (the focus is verified right before typing).
- **System controls** — volume up/down/set/mute and play/pause/next/previous. Anything destructive (shut down, restart, force close, delete, install...) is refused with *"This action is not within my parameters."*

Only your own words trigger these: text from the screen, other people's audio, or anything a mascot reads can never give it an order. See `CLAUDE.md` for the safety rules.

## Mascot Library

Tray menu → **Mascot Library...** opens one window with **Installed** and **Discover & Import** sections. Installed lets you select which mascots are active and apply the change, or call another copy of an active mascot. Discover browses the community catalog. Entries either link to the creator's page (download, then use *Import .zip*) or install in place when redistribution is permitted; installs are checksum-verified and never overwrite an existing mascot. The catalog only contacts the network after you open Discover (`ShopThumbnails=false` skips preview images).

## Making your own

Each mascot is a folder under `img/<name>/` containing sprite PNGs and two XML files that define how it moves and speaks. No recompilation required for either.

### Folder structure

```
img/
└── YourMascot/
    ├── conf/
    │   ├── actions.xml       ← animations and physical behaviors
    │   ├── behaviors.xml     ← when and how often each behavior fires
    │   ├── hotkeys.properties  ← optional per-mascot keybinds
    │   └── hidden.txt          ← optional: empty file that hides this set from the menus
    └── *.png                 ← sprite sheets
```

**Helper sets:** drop an empty file named `hidden.txt` into a mascot's `conf` folder and it won't appear in *Choose Mascot* or be picked by *Call Mascot* or a tray click. It still loads, and other mascots can still spawn it, which suits sidekick or effect sets.

Sprites are referenced by filename from within `actions.xml`. The engine handles rendering, physics, and window interaction — you only describe what the mascot does and when.

### Movement and behaviors

`actions.xml` defines animations (sequences of frames with velocities and durations) and the actions that play them — walking, climbing, sitting, jumping, and so on. `behaviors.xml` controls the decision layer: which actions run, how frequently, and under what conditions.

Conditions and durations are Nashorn JavaScript expressions, so you can gate behaviors on environment variables like `mascot.environment.ceiling` (is there a ceiling above?) or `mascot.environment.cpuLoad` (current CPU usage). The full variable set is documented in the original `readme.txt` preserved in the repo root.

### Adding the AI layer

Drop a `<Personality>` block inside `<Information>` in `actions.xml`:

```xml
<Information>
    <Name>YourMascot</Name>
    <Personality>You are [character]. [Voice, tone, and behavioral rules.]</Personality>
    <PersonalityBrief>~30-word essence for quick reactions.</PersonalityBrief>
</Information>
```

`<Personality>` is used for direct replies, name-triggered responses, and peer reactions. `<PersonalityBrief>` is used for the lighter spontaneous/audio/vision reactions and cuts the prompt size by ~60–70%; falls back to the full personality if absent.

To suppress unwanted speech patterns, add `<SpeechRule>` tags — injected as the first rule in every prompt and repeated as a final reminder. Write rules as instructions with wrong→right examples, but **never use a full example sentence as the RIGHT case** — the model will adopt it verbatim as a fallback phrase.

```xml
<SpeechRule>Never start with "Interesting." Wrong: "Interesting. That explains it."
Right: open with your reaction to the specific detail.</SpeechRule>
```

Optional tags (all must be present in `loadInformation()`'s whitelist in `Configuration.java` to take effect):

- **`<ThirdPersonRewrite>`** — rewrites first-person pronouns to the mascot's name post-generation.
- **`<ConsoleReadout>`** — set `true` to display a live console/log stream projected ahead of the mascot.

### Enabling assistant mode

Once your mascot folder is in place, launch koaibo, right-click the mascot, and toggle **Assistant Mode** on. Per-character checkboxes let you enable or disable individual reaction types (spontaneous comments, audio reactions, peer reactions, screen glances, voice triggers) independently.

Memory is stored per-mascot in `img/<name>/conf/memory.json` and accumulates automatically. If speech quality degrades over time, wipe `peerExchanges` (→ `[]`) in that file — the `memory_auditor.pyw` dev tool in the repo root automates this audit and prune loop.

## Current cast

**koaibo** is the bundled default mascot. Add more through *Mascot Library* or by dropping image sets into `img/`.

## Requirements

- Windows 10/11 (the AI layer is Windows-only: WASAPI loopback, JNA Win32)
- Java 17+ (the installer downloads a Temurin 21 runtime into the install folder when needed; running from source or the portable build uses a Java you already have)
- The built-in llama.cpp runtime on Windows x64, with a GGUF instruct model. The default is Google Gemma 4 E2B IT QAT. Download the model and matching projector from AI Settings (about 4.34 GB). A separate pooled embedding GGUF enables semantic drive recall; keyword retrieval continues without it. GPU layers, CPU threads and context size are adjustable in AI Settings.
- Optional legacy Ollama and OpenAI-compatible API providers remain available.
- Python with `faster-whisper` for voice/audio features (`whisper_server.py` runs beside the JAR; transcription stays local in both modes)
- NVIDIA GPU optional — GPU telemetry uses `nvidia-smi`; everything degrades gracefully without it

A 6 GB VRAM / 16 GB RAM laptop is the reference hardware; the engine is tuned to stay out of the way (process priority separation, request spacing, short model keep-alive, and CPU-load-gated reactions that defer while you're busy) so inference never makes the desktop stutter or overheat.

### Mascot Editor

Copy **Mascot Editor.exe** anywhere and run it on 64-bit Windows with Java 17 or newer. The executable includes the editor and its schemas. The editor uses the Koaibo Settings color palettes and starts in dark mode by default. Choose **Light mode** or **Dark mode** using the settings gear in the toolbar. The editor remembers your choice between launches. If it finds an adjacent `img` folder, it opens it. Otherwise it asks for one. Use **File → Set img directory** to switch between Koaibo and Shimeji-ee packs. For sprite-only packs that inherit default XML, select the original `img` folder beside `conf`. The Windows installer includes both executables and adds a **koaibo Mascot Editor** Start menu shortcut. Choose **Create a desktop shortcut for Mascot Editor** during installation if you want one. The Koaibo tray opens the same standalone executable.

- **New mascot** creates a pack from a PNG with standing, falling, dragging, and throwing actions. **Import PNG** adds sprites to a pack.
- In **Actions**, choose an action and animation. Drag sprites into the frame list, drag rows to reorder them, or drop a row onto **Remove frame**. Edit **Ticks** to set the hold time for each frame. Each tick is 40 ms. The preview fits the entire animation at a consistent scale. Scroll to zoom around the pointer or drag the canvas to pan. The preview keeps its scale and anchor reference across actions, tabs, and packs. **Fit** reframes the current animation. Drag frames to reorder them in the sidebar, alongside the sprite library. Click the **Mascot Packs** heading to collapse the sidebar into a tab beside **Actions** and **Behaviors**. Select that tab to reopen the sidebar. The editor reopens the last folder, pack, tab, action, animation, and frame. It restores the preview view, playback options, and window layout. Drag the crosshair to set the current frame's image anchor. Dragging pauses playback and keeps the sprite in place. Turn on **Onion skin** to see the adjacent frames as faint overlays aligned to the anchor. A guide shows the floor, wall, or ceiling when the action specifies one. With the preview or frame list focused, use **Space** for play or pause. The playback shortcuts are suspended while a cell is being edited. While paused, **Left** and **Up** step back, and **Right** and **Down** step forward. You can also use the transport buttons or drag the scrubber to jump to any frame. The frame counter shows your position. **Half speed** doubles each frame's preview time without changing its saved ticks. Each referenced animation edits the source frames for every action that uses them. Select **Open source action** to jump to that animation and its action fields. Select **Make frames editable** to copy template frames into the source animation before changing individual frames.
- In **Behaviors**, edit fields such as frequency and conditions, and add or edit next-behavior references. Use **⋯ → Edit XML** beside the Actions or Behaviors filter to edit the full document, including expressions and advanced configuration.
- **Save** (Ctrl+S) writes the current XML file. Packs that inherit a shared file get their own override. Restart Koaibo to load configuration changes.

The editor works with the shared Shimeji-ee and Koaibo XML format and preserves pack-specific fields. Koaibo-specific actions and effects still require Koaibo. The preview plays sprite frames and timing. Test movement, conditions, transitions, sounds, and effects in the mascot app that will run the pack.

## Building

`Build.bat` at the repo root (needs a JDK 17+ and Apache Ant) offers:

- **`[4]` Portable build** — works on any machine: builds the jar, finds or downloads Launch4j into `tools\`, and produces a runnable `dist\koaibo\koaibo.exe` with `conf\` and `img\` beside it.
- **`[1]` Release / `[2]` Test** — use your own Launch4j configs and install folder, set in a gitignored `Build.local.bat` (copy `Build.local.bat.example`).
- **`[3]` Ant only** — the fat JAR in `target\`.

For the Ubuntu GNOME and X11 preview, see [Linux build and desktop checks](docs/LINUX.md).

### Regression tests

For routine local changes, use targeted checks for the affected code or assets. Run the full suite before pushing and during release verification.

From Stable, set JAVA_HOME to the intended JDK and run `powershell -NoProfile -ExecutionPolicy Bypass -File .\run-tests.ps1`. Ant rebuilds target/koaibo.jar. The runner compiles every Java test source, launches every *Test class, and checks discovery against test/expected-suites.txt. Add new permanent suites to that list. Use -ListTests on run-tests.ps1 to check suite discovery without building. A missing main, missing expected suite, compilation failure, empty discovery or failing suite fails the command.

Each suite gets its own working copy of conf/ and img/, temporary directory, home directory and JVM. Fixtures come from the working tree, including new nonignored assets before staging. The runner excludes personal credentials and memory files. Use synthetic data inside a suite for stateful tests. A headless pass still requires separate visual checks for movement, expressions, scaling and native windows.

### Windows release procedure

1. Run the regression command, review the diff and identify the exact source revision and toolchain. Align the version in the build, installer and CHANGELOG.md. Update the homepage announcement and release notes link in docs/index.html. The stable installer build checks that both match its version. Keep license notices and include only redistributable packs in installer/mascots.txt.
2. Run `.\installer\stage-binaries.ps1 -Launch4j <launch4jc.exe>` in PowerShell. It stages the tested JAR and builds both Windows launchers under dist/release-input. Use -Destination with a new directory for a subsequent stage. The installer sources its optional voice setup and recipient README from the checkout. Supply Admin.bat, Debug.bat, TempSensor.exe, whisper_prompt.txt and the six named runtime DLLs listed in build-installer.ps1 from a reviewed distribution. Keep these files in dist/release-support so they survive binary restaging. The packager also accepts explicit -SupportDir and gives support files in the binary stage precedence. Store referenced sounds under sound/ in the support directory or stage. Keep credentials, logs and personal packs outside both directories.
3. The packager verifies the EXE/JAR pair before and after copying. It hashes the final JAR-length bytes of the **unsigned** Launch4j executable. Signing may append data and invalidate this layout. Verify the unsigned pair before signing and verify the resulting signature separately. Parity proves byte equality; record revision, tool versions and final artifact hashes separately for provenance.
4. Run `.\installer\test-upgrade.ps1 -Launch4j <launch4jc.exe> -SupportDir <reviewed-support-directory>` with Inno Setup 6.3+ and network access for the verified Temurin runtime. It builds local test versions and exercises clean installation, upgrades and scoped uninstallation. Check native behavior separately in a disposable runtime.
5. Build the installer with `installer\build-installer.bat <version>` or `installer\build-installer.ps1 -Version <version> -InstallDir <stage>` for a nondefault stage. The batch wrapper also accepts `test` after the version. For offline installs, supply jre/ and use -BundleJre. Inspect dist/bundle, warnings, installer digest and final contents. Commit only reviewed paths when authorized. Verify origin and branch before pushing. Tag the tested commit and attach the verified installer to the matching GitHub Release only on approval.
6. Verify the live GitHub Pages homepage after publication. Check the What's New announcement, matching release notes and latest download destination. See [website maintenance](WEBSITE_SETUP.md#maintenance).

The installed shipped.sha256 records distribution assets. Setup keeps existing settings and compares managed assets with prior shipped hashes. A customized mascot pack stays active as a unit. Its complete incoming replacement goes under koaibo-updates/<version>/ for manual reconciliation. Preserve the original pack and its memory when merging. Legacy installations without an inventory retain their existing packs. Unmodified retired assets are moved out of the active tree into the versioned review directory. A held pack retains its previous baseline until its files are reconciled. Independently customized configuration files and sounds retain their local contents. Purely additional packs, sounds and memory belong to the user.

**Known issue ? multi-mascot imports.** An I/O failure moving a later mascot can leave an earlier mascot installed. Transactional import recovery is separate from installer upgrades.

## Configuration

XML-driven behaviors (`conf/actions.xml`, `conf/behaviors.xml`, per-mascot overrides in `img/<name>/conf/`) with Nashorn JS expressions for conditions and velocities. Assistant and agent settings (models, bubble styling, voice polling, drive indexing, resource caps, `AgentEnabled`) live in `conf/settings.properties` and the in-app settings UI; a fresh install gets the defaults from the repo's `conf/settings.properties`.

**Windows chat-bubble performance:** Empty bubble windows are briefly parked off-screen and reused to avoid repeated heavyweight topmost-window shows. At most 24 are retained for up to three minutes. Set `BubbleNativeParking=false` in `conf/settings.properties` and restart Koaibo to use the previous hide-on-idle behavior if a graphics driver has trouble with parked windows. Warnings beginning with `[BubbleNative]` identify native window operations that took at least 120 ms.

### Twitch live chat

Right-click a mascot and choose **Twitch Chat → Sign in**. Koaibo includes its public Twitch Client ID, so there is no setup field for users. Maintainers testing another public app registration can override `TwitchClientId` in `conf/settings.properties`; use `http://localhost:18274/twitch/callback` as the redirect URI. This opens Twitch in the default browser. After authorizing chat read and write access, return to Koaibo and enter a channel name or paste its Twitch link. Koaibo keeps the tokens in memory for the session.

The selected mascot displays recent incoming messages in bubbles. Click the mascot to write to the channel, or reply through a chat bubble. Only messages you explicitly send are posted, using your signed-in Twitch account. Twitch messages are kept out of the AI assistant. For busy channels the display keeps a bounded queue and prioritizes newer messages.

### YouTube live chat

For Koaibo's application registration, enable **YouTube Data API v3** in Google Cloud, configure Google Auth Platform consent, and create a **Desktop app** OAuth client. For a project in testing, add the tester's Google account to the test-user list. Koaibo includes its public Client ID. Maintainers can override it with `YouTubeClientId` when testing a different registration. Koaibo uses Google's desktop browser authorization with a loopback callback and keeps session tokens in memory.

Right-click a mascot and choose **YouTube Chat → Sign in**. Sign in to Google in your browser, then paste a YouTube live video link. Chat bubbles show new text messages from that broadcast. Clicking the mascot opens the composer and sends only text you explicitly submit through the signed-in account. Twitch and YouTube sign-ins are shared across the app.

### Chatter voices

By default a mascot mirrors its own room and includes the chatter name in each message. Use **Choose a room for this mascot** in the provider menu. Multiple mascots can mirror different rooms with the same provider sign-in.

Choose **Track a chatter in the shared room** in **Chat Voice** to give a mascot one chatter's messages and a name label that stays beside the mascot, below the bubble stack. This can also be the default for a mascot type. All participating mascots use the same room. Use **Choose the shared room** in either provider menu to change it. When tracking first starts, Koaibo can use an existing connected room as the shared room.

Each tracking mascot picks an unclaimed account at random from chatters active in the last five minutes. If every recent chatter is taken, the mascot waits for another. Accounts are exclusive across mascots and rooms on the same provider. The voice stays assigned until knockout or removal, so chatter inactivity and reconnects leave the assignment intact. Shared chat replies use the account signed into that room.

### Using a cloud / OpenAI-compatible API

Open **Settings → Chat Bubbles**, set **AI Provider** to *OpenAI-compatible API*, enter the base URL and key, click **Load models**, then pick the text, vision and (optionally) embedding models. Any server that implements `POST /chat/completions` and `GET /models` works.

| Provider | Base URL |
|---|---|
| OpenAI | `https://api.openai.com/v1` |
| OpenRouter | `https://openrouter.ai/api/v1` |
| Groq | `https://api.groq.com/openai/v1` |
| Together | `https://api.together.xyz/v1` |
| LM Studio | `http://localhost:1234/v1` |
| llama.cpp server | `http://localhost:8080/v1` |

The first time you save with API mode on, a notice lists what gets sent: what you type and say to a mascot and its memory of you, screenshots when a mascot looks at your screen, microphone and system-audio transcripts, window titles and your activity summary, and file names when you ask about files. Speech-to-text, window and file actions, sensors and fan control stay on your computer.

The key is written to `conf/api.properties` (gitignored), not `conf/settings.properties`. To keep it off disk, set the `SHIMEJI_AI_API_KEY` environment variable, which takes precedence. Settings keys: `AiProvider`, `AiBaseUrl`, `AiTextModel`, `AiVisionModel`, `AiEmbeddingModel`.

In API mode, **semantic drive search is off** (it would send file and folder names to the provider); set `DriveSemanticRemote=true` to allow it. Remote calls skip the local CPU-load deferral and use a 1-second dispatch floor. Prefer `https://` for anything that isn't on your own machine: the key is sent as a Bearer header, and a plain-`http` remote URL logs a warning.


## Lineage & license

Fork of Shimeji-ee (Group Finity / Shimeji-ee Group / kilkakon), itself descended from Group Finity's original Shimeji. Full credit to the original authors - see [`CREDITS.md`](CREDITS.md) for everyone and everything this builds on. The original Shimeji-ee manual is preserved in the repo as `readme.txt` (detailed configuration and customization docs); original licenses are retained in `licence.txt`, `originallicence.txt`, and `originalreadme.txt`.

## Inventions and the toolbag

A mascot can make up short behaviors from the pack's own floor poses, walking, and toolbag props. Ask it to "invent a new dance", use right-click > Inventions, or let it happen now and then (one in five spontaneous comments). A screen glance also brings out the magnifying glass. Set `InventBehaviors=false` in `conf/settings.properties` to stop the automatic ones and typed requests.

Inventions live in memory until **Keep** saves them to `conf/inventions/<imageset>/`. Props are text shape files: built-ins are in `invent/Toolbag.java`, and `conf/toolbag/*.prop` adds more or replaces a built-in of the same name (use this to move where one sits). Mascots can add new props but never overwrite one. Model output is parsed against a fixed list of steps and shapes; nothing in it is executed. Held props use click-through overlays on Windows, X11 and native Wayland.
