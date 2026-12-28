<p align="center">
  <img src="docs/media/koaibo/hero.png" alt="koaibo — A little life on your desktop. Playful companions, local-first AI." width="100%">
</p>

[Ubuntu Linux RC3 installation and desktop checks](docs/LINUX.md)

<h1 align="center">koaibo</h1>
<p align="center"><strong>Environment-aware desktop mascots for Windows.</strong></p>
<p align="center">
  <a href="https://github.com/kobitz/koaibo/releases/latest"><img alt="Download latest release" src="https://img.shields.io/badge/Download-Latest_release-26a9c7?style=for-the-badge&amp;logo=github&amp;logoColor=white"></a>
  <a href="TECHNICAL.md"><img alt="Documentation" src="https://img.shields.io/badge/Read-Documentation-465b76?style=for-the-badge"></a>
</p>
<p align="center">
  <a href="#getting-started">Getting started</a> · <a href="#what-makes-koaibo-different">Features</a> · <a href="#make-it-yours">Customization</a> · <a href="#mascot-editor">Mascot Editor</a> · <a href="#privacy--local-ai">Privacy</a>
</p>

koaibo is a heavily modified fork of [Shimeji-ee](https://kilkakon.com/shimeji/) that brings the classic desktop mascot experience together with an optional, local-first AI assistant layer. Your companions can roam your desktop, interact with windows, develop their own personalities, and respond to what is happening around them.

## A personality in motion

<p align="center"><img src="docs/media/koaibo/personality.gif" alt="Actual koaibo sprites animated in four loops: excited, curious, sleepy, and playful." width="100%"></p>

Walk, bounce, climb, sleep, roll, drag, throw, and clone your mascots. Mix characters across multiple monitors, or keep a single little companion beside you while you work. No AI setup is required for the classic mascot experience.

## What makes koaibo different

<p align="center"><img src="docs/media/koaibo/awareness.png" alt="Optional assistant layer combines screen context, system audio, voice, system load, local files, and character memory. Local inference is the default; cloud and weather are optional." width="100%"></p>

| Feature | What your companion can do |
| --- | --- |
| **Environmental awareness** | React to screen content, system audio, spoken words, and changes in your activity. |
| **Character personalities** | Chat in character, remember past conversations, and react to other mascots. |
| **Dynamic expressions** | Supported mascot sets can change expressions and eye colors in response to system conditions. |
| **Desktop physics** | Walk, jump, climb, and interact with windows and browser video surfaces. |
| **Local file awareness** | Search indexed local files by name, topic, recency, or folder. |
| **Optional agent tools** | Manage windows, move files with confirmation, schedule reminders, and control media or volume. |

<p align="center"><img src="docs/media/koaibo/desktop-play.gif" alt="Illustration using real mascot sprites walking along a window top and hanging from another window's underside." width="100%"></p>
<p align="center"><sub>Illustrative desktop scene using the bundled mascot's actual animation frames.</sub></p>

## Getting started

1. Open the [latest release](https://github.com/kobitz/koaibo/releases/latest) and download `koaibo-Setup-<version>.exe`.
2. Run the installer. No administrator rights are required for the standard installation. Internet access is needed for the initial runtime download, if required.
3. For built-in local AI, select **Download the local AI model (4.34 GB)** in the installer. You can also download Gemma 4 E2B IT QAT later in **Settings → Chat & AI → Provider & Models**.
4. Launch **koaibo**. Right-click a mascot to change its behavior or enable Assistant Mode; use the system tray to open Settings or the Mascot Library.

**Requirements:** Windows 10/11. The installer provides a Java runtime when needed; source and portable builds require Java 17+. A 6 GB VRAM / 16 GB RAM laptop is the reference hardware for local AI, not a minimum requirement. See [full requirements](TECHNICAL.md#requirements) for voice, vision, optional GPU telemetry, and cloud providers.

## Make it yours

Choose installed characters or discover and import more through **Mascot Library**. Build your own mascot from PNG sprites and XML — define its animation frames, movements, conditional behaviors, hotkeys, expressions, and optional AI personality without recompiling the engine.

```text
img/YourMascot/
├── conf/
│   ├── actions.xml
│   ├── behaviors.xml
│   └── hotkeys.properties  (optional)
└── *.png
```

- [Creating your own mascot](TECHNICAL.md#making-your-own)
- [Adding a personality](TECHNICAL.md#adding-the-ai-layer)
- [Dynamic face and expression format](docs/FACE_CONTROL.md)
- [Global and per-mascot hotkeys](TECHNICAL.md#hotkeys)

### Mascot Editor

<p align="center"><img src="docs/media/koaibo/mascot-editor.gif" alt="Mascot Editor demo showing frame scrubbing, onion skinning, timing and anchor edits, and a loop across two animation tabs." width="100%"></p>

Create and edit Koaibo and Shimeji-ee mascot packs in a standalone Windows editor. Open **Mascot Editor** from Koaibo or the Start menu after installation. You can also download the separate editor EXE, which runs with 64-bit Java 17 or newer. [Download from the latest release](https://github.com/kobitz/koaibo/releases/latest)

1. Choose **Set img directory** and select the `img` folder that contains your mascot packs. In development builds, find this command under **File**.
2. Pick a pack, then select an action or behavior. Edit labeled fields or open **Edit XML** to work directly in the source. In development builds, **+** beside the filter adds an entry, and **⋯** opens **Edit XML** and **Delete selected**.
3. Drag frames to reorder them, set their timing in 40 ms ticks, or drag the anchor in the preview. Scrub or step through frames, play at half speed, and turn on **Onion skin** to compare neighboring poses against the anchor. In development builds, use **Fit** and the vertical zoom slider inside the preview.
4. In development builds, click **+** beside the animation tabs. Choose an action from the sidebar, then open the tab’s down arrow to select or create an animation. Play, paused frame stepping, and onion skinning follow the tab order.
5. Turn on **Onion skin** to adjust ghost and working-frame opacity. With **Color code** enabled, choose **Blue → Green**, **Red → Green**, or the colorblind **Orange → Blue** palette. The first color marks previous frames.
6. In development builds, use **Undo** or **Redo** in the toolbar, or press **Ctrl+Z** or **Ctrl+Y**. Minimize the action editor below the preview for more canvas space, then click **Action editor** to reopen it.

The editor remembers your workspace, layout, and theme between sessions. [Mascot Editor guide](TECHNICAL.md#mascot-editor)

## Privacy & local AI

**Your data stays local by default.** With local mode configured, LLM inference runs inside Koaibo through [llama.cpp](https://github.com/ggml-org/llama.cpp) and speech recognition through [faster-whisper](https://github.com/SYSTRAN/faster-whisper). No subscription, account, or telemetry is required by koaibo. Once installed and set up, the core features work offline.

Network features are explicit exceptions: weather is disabled by default and contacts weather/location services when enabled and requested; the Mascot Library contacts the network when you browse Discover; optional cloud AI sends relevant chat, screen, transcript, and context data to the provider you choose. Agent tools are disabled by default. File moves require preview and confirmation and are journalled for undo.

See [built-in model setup](docs/EMBEDDED_LLM.md) for model selection and performance settings.

Read the [technical reference](TECHNICAL.md) for network behavior, safety rules, data handling, and [cloud API configuration](TECHNICAL.md#using-a-cloud--openai-compatible-api).

## Documentation & development

The complete original README is retained as the [technical reference](TECHNICAL.md), including setup, controls, hotkeys, browser extension, all AI features, agent tools, configuration, and build instructions.

| Resource | Description |
| --- | --- |
| [Technical reference](TECHNICAL.md) | Full feature and configuration documentation |
| [Development workflow](TECHNICAL.md#building) | Build, automated tests, release staging and installer verification |
| [Changelog](CHANGELOG.md) | Project changes and release notes |
| [Feedback & Suggestions](https://github.com/kobitz/koaibo/discussions) | Share feedback, ideas, and comments |
| [Issues](https://github.com/kobitz/koaibo/issues) | Report bugs and track actionable problems |
| [Credits](CREDITS.md) | Original authors and third-party contributions |

## Hermes Agent and voice

Optional Hermes conversations, wake-word activation, cloud voices, and JSON Shimeji imports are described in the [Hermes guide](docs/HERMES.md). Check for Koaibo updates under **Settings → About**.

## Lineage & license

koaibo is a fork of [Shimeji-ee](https://kilkakon.com/shimeji/) (Group Finity / Shimeji-ee Group / kilkakon), which descends from Group Finity's original Shimeji. Full credit to the original authors and contributors. See [CREDITS.md](CREDITS.md), [licence.txt](licence.txt), [originallicence.txt](originallicence.txt), and the preserved [original manual](readme.txt).

<p align="center"><strong>A little more life on your desktop.</strong></p>
