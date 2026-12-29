# Koaibo Linux Release Candidate 8

**Upgrading from RC7** Quit Koaibo and the editor. Install the RC8 Debian package or replace your AppImage. Both reuse the managed profile. Keep a backup of custom packs and settings before testing.

This x86-64 release candidate targets Ubuntu GNOME and KDE Plasma on Wayland. Use the same package in an Xorg session. Use a graphical Wayland or X11 session. Native Wayland uses the bundled JetBrains Runtime 21.0.13.1 b1163.136. X11 uses the system Java runtime.

## Install on Ubuntu 24.04 x86-64

Download **koaibo-2.1.6-linux-rc.8-amd64.deb** from the GitHub release into Downloads. Install it with Ubuntu’s package manager so it can resolve the dependencies.

    cd ~/Downloads
    sudo apt install ./koaibo-2.1.6-linux-rc.8-amd64.deb

Open **Koaibo Linux Preview** or **Koaibo Mascot Editor** from Applications. You can also run koaibo or koaibo --editor from a terminal. Launch as your normal desktop user.

### Testing RC8

On first launch or via `koaibo --configure`, choose the session that matches your desktop. On GNOME, sign out and back in after installing or updating the extension. Keep Always on Top enabled until the extension loads.

**New in RC8** Update the GNOME extension and sign out and back in to enable the shared Wayland renderer. With the older extension, RC8 falls back to separate renderers. Plasma uses the shared renderer directly. Check that each mascot responds to its own clicks and that props remain click-through. Check memory after spawning and removing clones. Saved routines are under Inventions → Saved Inventions, in groups of 20.

**Regression checks** Try the Inventions menu, keep a routine, restart and replay it. Check that a held prop follows the mascot when it turns, allows clicks through it and disappears when the routine ends. With a compatible pack, try carrying and throwing another mascot across a shared monitor edge. KB% should survive the crossing and clear on off-screen recovery. [Report an RC8 issue](https://github.com/kobitz/koaibo/issues/new?title=%5BLinux%20RC8%5D%20) with your session and steps to reproduce.

**Before a stable release** Please report the desktop name and version, session type, package format, display layout and scales. Try the following on GNOME and Plasma 6.

1. Set two monitors to different scales, such as 100% and 150%. Move a mascot, a die and a disposable window across the boundary. Check pointer alignment, dock clearance and the positions of roll results and effects.
2. Change scale while running. Disconnect and reconnect a monitor if convenient. Check that the app remains responsive and each mascot is reachable.
3. Toggle Always on Top. Cover a background mascot with a window and check collision behavior. Right-click a visible mascot. The native Wayland menu opens from the controls window.
4. Test the real screen picker with one and multiple displays, stop sharing, then retry in lighting settings. Confirm that an unshared display does not supply an image.
5. Quit, reopen and verify custom packs, settings and saved mascot positions. Exercise the editor and leave the app running for a normal desktop session.

- **GNOME Wayland** Setup installs and enables the per-user Koaibo extension. Sign out and back in, then check GNOME Extensions. Setup preserves gestures.txt and refuses to overwrite unrecognized extension edits. For a manually installed older copy, back up the existing extension directory and move it aside before retrying. Subsequent managed launches refresh unmodified files. To remove desktop integration, uncheck Wayland and disable Koaibo in GNOME Extensions.
- **KDE Plasma Wayland** Install xdg-desktop-portal-kde and gir1.2-gtklayershell-0.1. Plasma uses layer-shell for native mascot placement without the GNOME extension. On Plasma 6 the app loads a temporary KWin script while the scanner is running. It reports pointer coordinates, display work areas, geometry, application names and window state and accepts window actions on the current desktop. If scripting is unavailable these features degrade to X11 windows when DISPLAY is available. Test with a disposable window before enabling assistant actions. KDE X11 uses the standard X11 backend.
- **Native launch** When DISPLAY is absent the launcher selects the Wayland toolkit automatically. On a mixed desktop use the Wayland setup option or run KOAIBO_WAYLAND=1 koaibo. The same selection applies to koaibo --editor. GTK presents the mascot and accepts pointer events. GNOME needs the extension above for positioning. Plasma uses layer-shell. If native mode fails, KOAIBO_WAYLAND=0 koaibo uses the compatibility path where an X display exists.
- **Limitations** Global pointer tracking and work areas require the updated GNOME extension or the Plasma 6 bridge. Without them, native pointer updates are limited to mascot surfaces. Native overlay rendering uses CPU buffers and can be slower on large monitors. Test right-click menus and scaling before switching permanently. The bundled [JetBrains Runtime release](https://github.com/JetBrains/JetBrainsRuntime/releases/tag/jbr-release-21.0.13.1b1163.136) includes its legal notices under jbr/legal.
- **Hardware** Board power appears for GPUs exposing compatible hwmon sensors. NVIDIA DRM readings can substitute when nvidia-smi is unavailable. For systems that already grant access and advertise cool in /sys/firmware/acpi/platform_profile_choices, KOAIBO_FAN=platform koaibo requests that firmware profile during CoolerBoost. Firmware controls the actual speed and may reduce performance. The app attempts to restore the previous profile on normal exit or when the action ends. Check it manually after a crash. Avoid running competing profile managers or granting the app elevated privileges.

**Scheduled typing on either desktop** Enable Assistant Actions and set AgentTypeEnabled=true in conf/settings.properties while Koaibo is closed. Restart and schedule a short message into a disposable text editor. Use a unique application name. Leave the caret in an editable field with no selection. Koaibo requests focus and uses AT-SPI to insert text at the caret without pressing Enter. It cannot verify your intended conversation, so check the destination before scheduling. Password and terminal roles are excluded. A draft appears if insertion cannot be confirmed. Check for existing text before copying. Disable typing again when finished.

**Optional cooling on either desktop** Only supported ThinkPads with thinkpad_acpi fan control already configured and write access to /proc/acpi/ibm/fan can use KOAIBO_FAN=thinkpad koaibo. Do not run the app as root or alongside another fan controller. Leave this off on unmanaged hardware. A sustained CoolerBoost mascot action requests level 7 from auto mode after arming a 15-second driver watchdog. Koaibo requests auto when the action ends or on normal exit. The watchdog provides a safety setting after a crash and may leave the fan running. Check the level in /proc/acpi/ibm/fan before and after testing. See the [kernel driver guide](https://docs.kernel.org/admin-guide/laptops/thinkpad-acpi.html).

### First launch and updates

On first launch, choose whether to download Linux updates automatically and whether to set up local Whisper speech recognition. Both choices are optional. Skip keeps automatic updates off on a fresh installation. Voice setup downloads Python packages and a speech model in the background. It does not enable the microphone. AI, system audio and microphone access have separate settings.

Reopen these options from Settings → About → Linux setup or run koaibo --configure. Choose **Check and download update** there for a manual check. Automatic checks happen on app launch at most once a day. Downloads come from this repository’s published Linux releases. Koaibo checks the archive size and SHA-256 against GitHub’s asset metadata, then activates the download on a subsequent launch after Koaibo and the editor have quit. The Windows release channel is separate. A network failure leaves the current app usable.

Candidates can upgrade to a stable Linux version. Stable installations stay on the stable channel. The updater keeps the active runtime and one previous version. It only removes older managed copies with matching installation receipts and unchanged files. Pre-RC6 versions without receipts, edited directories and the personal profile are preserved.

The .deb and AppImage share the same per-user installation. Updates replace the active user runtime, without changing the installed system package or AppImage. Keep the launcher installed. Use apt for system dependency updates. Run koaibo --version to see the active version. To remove the Debian launcher run sudo apt remove koaibo-preview. Removing the launcher keeps your profile and downloaded runtimes.

The default profile is ~/.local/share/koaibo-preview/profile or $XDG_DATA_HOME/koaibo-preview/profile. Run the commands below from that folder when using a managed installation. Existing portable copies keep their own data. Quit both versions before copying personal packs or settings and keep a backup. New default files are added on upgrade and edited assets and settings are preserved.

### AppImage alternative

Download **koaibo-2.1.6-linux-rc.8-x86_64.AppImage** and run it from Downloads.

    cd ~/Downloads
    chmod +x koaibo-2.1.6-linux-rc.8-x86_64.AppImage
    ./koaibo-2.1.6-linux-rc.8-x86_64.AppImage

The AppImage uses Ubuntu system dependencies, including Python 3.11 or later, Java 21 and Zenity. If dependencies are missing, follow the printed apt command. If FUSE is unavailable add --appimage-extract-and-run to the command. For a desktop without Zenity use a terminal to see any missing dependencies.

### Standalone portable archive

The tar.gz version remains a separate manual installation with manual updates. Use this option to test in an isolated folder.

Save the portable archive in Downloads. Open Terminal and run these commands. If the archive has a different version in its filename, use that filename in the tar command.

    sudo apt install openjdk-21-jre libwayland-client0 libwayland-cursor0 libwayland-egl1 libxkbcommon0 xdg-desktop-portal-gnome pipewire gir1.2-gstreamer-1.0 gstreamer1.0-pipewire gstreamer1.0-plugins-base gstreamer1.0-plugins-good libxtst6 libxkbcommon-x11-0 libx11-xcb1 libxinerama1 python3-xlib python3-gi python3-gi-cairo gir1.2-gtklayershell-0.1 gir1.2-gtk-3.0 gir1.2-atspi-2.0 at-spi2-core libx11-dev libxext-dev libxrender-dev pulseaudio-utils playerctl libgl1 libgl1-mesa-dri libgomp1 libvulkan1 libsecret-tools gnome-keyring espeak-ng
    mkdir -p "$HOME/koaibo-linux-rc-6"
    tar -xzf "$HOME/Downloads/koaibo-2.1.6-linux-rc.8.tar.gz" -C "$HOME/koaibo-linux-rc-6"
    cd "$HOME/koaibo-linux-rc-6/koaibo"
    ./koaibo

Koaibo bundles a native bridge that looks for the unversioned X11 libraries supplied by these Ubuntu development packages.

On GNOME Wayland, the control window provides Mascot Library, Settings, Mascot Editor, Restore Windows, Companion controls and Quit. Closing the window minimizes it. Use Quit to exit. Run ./koaibo --editor from the extracted folder to open the editor directly. On X11, Koaibo uses the system tray when the session provides one.

To confirm what you are testing, run echo "$XDG_SESSION_TYPE". GNOME Wayland should report wayland. To test X11 separately, select an Xorg session at login if one is available.

For portable installations use a separate writable folder for each test installation. Keep conf, img, and both JARs together. The app saves settings and mascot state in that folder.

## Desktop support

Koaibo uses Java desktop windows with the same mascot engine, XML packs, dice physics, and editor as Windows. Mascot-to-mascot collision uses Koaibo's own surfaces. The Windows installer updater is separate.

## Keyboard shortcuts

Edit conf/hotkeys.properties in the extracted app folder, or img/<set>/conf/hotkeys.properties for one mascot pack. For example, add the following line and restart Koaibo with the koaibo mascot active.

    ctrl+shift+j=koaibo:ManualJump

On X11, focus another application and press Ctrl+Shift+J. On Wayland, approve the binding if your desktop offers the Global Shortcuts portal. The desktop can reassign conflicting shortcuts. Portal press and release events support held actions. X11 uses the native input hook for keyboard, mouse and modifier bindings.

For GNOME Wayland, install or update the bundled extension below. An optional file named gestures.txt in the installed extension folder enables explicitly listed mouse and modifier combinations. For example, add ctrl+mouse1=koaibo:ManualJump to conf/hotkeys.properties. Before signing out, run this command to allow that combination.

    echo 'ctrl+mouse1' >> "$HOME/.local/share/gnome-shell/extensions/windows@koaibo.github.io/gestures.txt"

Use one lowercase combination per line, with modifiers in ctrl, shift, alt, meta order. Mouse buttons 1–3 and modifier-only combos such as ctrl+shift are supported. These combinations also reach the foreground app. Very short presses may be missed. The extension shares the active allowlisted combinations with session bus clients while unlocked. Remove the file and sign out to disable them. Normal keyboard bindings continue to use the portal.

On GNOME versions without that portal, open Settings → Keyboard → View and Customize Shortcuts → Custom Shortcuts. Add Ctrl+Shift+J and paste the command printed by the following line from your extracted koaibo directory.

    printf '"%s/koaibo" --shortcut ctrl+shift+j\n' "$PWD"

This fallback sends a single tap to the running app. Use a matching configured keyboard combo. Remove the custom shortcut when you stop using the preview.

## Screen capture and ambient lighting

Enable Ambient Lighting and switch between brightly colored windows on the display with the mascot. On Wayland, select the monitor in the screen sharing dialog. Select all relevant monitors if you move mascots between them. Koaibo uses the desktop ScreenCast portal, PipeWire and GStreamer on GNOME and Plasma. The system picker controls access. Share only the monitors you want Koaibo to see. Lighting samples the mascot’s monitor and assistant vision requests the Java default display. Unshared or ambiguous displays are skipped. If the layout changes, use Retry screen sharing to reselect monitors. Koaibo closes the session after 15 seconds without a request. A new session can prompt again. No persistent authorization token is saved.

Ambient lighting samples colors locally. Existing assistant vision settings govern when the assistant can use a screenshot. If you decline the dialog, choose Retry screen sharing in the lighting settings to allow the next request. X11 uses direct desktop capture. Verify real GNOME screen selection, permission denial and mixed display scales during desktop testing.

## Voice commands, system audio and AI

On Ubuntu GNOME Wayland and X11, choose the input and output in Ubuntu Sound settings. Koaibo uses PulseAudio or PipeWire’s PulseAudio service. Run pactl info to check connectivity. The microphone checks for a changed default input every three seconds during capture. System audio follows the default output automatically. Allow a few seconds for reconnection.

For local speech recognition on Ubuntu 24.04, quit Koaibo and run these commands in the extracted koaibo folder.

    sudo apt install python3-venv
    ./setup-voice.sh
    ./koaibo

Setup downloads Python packages and the tiny Whisper model into a local environment and model cache. A configured absolute WhisperPython path overrides this environment.

- In Settings → Voice & Audio, enable Whisper voice recognition to use your default microphone. Turn on Assistant Mode for the mascot and try saying its name followed by a command. Local commands can work with AI off.
- Enable **Use system audio for Assistant Mode** separately to let active assistant mascots hear the default output. Leave this off if you only want microphone commands.
- In Settings → Chat & AI → Provider & Models, choose Built-in llama.cpp for in-process inference. Select a local GGUF or use the model download button. No model weights ship with the app. For screen analysis, select the matching vision projector. A separate pooled embedding model is optional. Start with GPU layers at 0 for CPU inference. Try -1 for automatic offload with a working Vulkan driver.
- For a local speaking voice, choose Local eSpeak NG under Hermes & Voice and click Preview. The voice runs offline. For optional wake detection on Ubuntu 24.04, run ./setup-voice.sh --wake and enable openWakeWord in Hermes & Voice. This downloads extra dependencies and the noncommercial Hey Jarvis wake model under CC BY-NC-SA 4.0. Leave it off for mascot-name activation.
- Alternatively, choose Local Ollama with a running Ollama service and an installed model, or configure an OpenAI-compatible endpoint. Enable AI and try a text chat first. Assistant Mode can include transcripts in requests to your selected provider. Use a local endpoint to keep requests on your computer.

Fresh installs start with AI, microphone and system audio off.

## Desktop keyring

New Linux saves of the API key, Hermes and cloud voice credentials and Twitch or YouTube refresh tokens use the desktop Secret Service through secret-tool. Unlock your login keyring before starting Koaibo. API keys are scoped to the installation path. Integration keys and chat logins are shared by the desktop user. Environment variable overrides still take priority. Earlier api.properties and integrations.properties files may still contain legacy keys. Back them up securely and remove obsolete copies after confirming keyring access. If the service is unavailable, Koaibo does not write new keys to plaintext as a fallback.

## Desktop windows and overlays

On X11 the packaged app automatically reads visible window frames through python3-xlib. On GNOME Wayland, native mode requires the extension for window discovery. To install or update the extension for native Wayland apps on GNOME Shell 46–50, run these commands from the newly extracted koaibo directory.

    mkdir -p "$HOME/.local/share/gnome-shell/extensions"
    cp -R windows@koaibo.github.io "$HOME/.local/share/gnome-shell/extensions/"

Sign out and back in, then run the following command.

    gnome-extensions enable windows@koaibo.github.io

The extension checks the session bus sender, helper executable, script and Java parent before accepting requests. Each helper has a separate role. The scanner reads pointer coordinates, monitor work areas, window geometry, focus and application names, and requests window actions. It does not send document or browser titles to Koaibo. These checks do not isolate programs running with full access to your user account. Disable it with gnome-extensions disable windows@koaibo.github.io. The app checks again every five seconds if the extension is missing.

Test with two overlapping app windows. Check exposed top and side edges, then drag, minimize and close the supporting window. Repeat on another workspace and at your usual display scale. Try a mascot with a window carrying action and throwing enabled. Use a disposable, unmaximized app window. The window manager may constrain placement. Try Restore Windows after a mascot minimizes a window. It only restores windows minimized by Koaibo on the current workspace during this helper session. Switch workspaces during a carry and check that the old window stays behind.

## Desktop actions

Enable Assistant Actions from the control window or the tray menu if you want to allow assistant tools, including file organization in approved folders. Then try focusing an app, maximizing it, restoring it, snapping it left or right, or moving it between displays. Use the application class name, not a document title. Duplicate instances may be ambiguous. Mascot actions depend on the pack’s configured behaviors and window interaction settings. The desktop can refuse focus or constrain geometry. Explicit close requests require confirmation and a cooperative application. Scheduled typing uses the focused editable field when available.

Volume and mute use pactl on the default output. Playback, next and previous use playerctl and require a compatible MPRIS media player. Test at low volume. On GNOME Wayland, native windows and global pointer tracking require the bundled extension. Sign out and back in after updating it.

Status badges, beams, weather and terrain use transparent X11 windows with empty input regions. On GNOME Wayland the extension uses non-interactive compositor actors for matching XWayland overlays. Native mode sends these canvases to separate GTK surfaces with empty input regions. Large field effects use a lower refresh rate. Check that clicks pass through and that overlays follow the mascot at your usual display scale. Real GNOME behavior needs verification.

## Rendering

Koaibo uses reusable translucent Java2D surfaces for weather and terrain on both desktops. New installs request acceleration by default. In Settings → Battle overlays you can turn off each effect’s acceleration independently. Koaibo uses direct painting when an accelerated surface is unavailable. Reveal Statistics → Hardware shows the last effect surface. A Java2D pipeline name does not guarantee physical GPU acceleration.

Run one of the following from the extracted folder to compare rendering. Quit before switching modes.

    ./koaibo
    KOAIBO_RENDERER=xrender ./koaibo
    KOAIBO_RENDERER=opengl ./koaibo
    KOAIBO_RENDERER=software ./koaibo

Check rain, sun, sand, snow, terrain particles, transparent edges and click-through. Drag moving mascots across monitors and check animated faces, scaling and tint. If you see flicker, try the software option and disable both acceleration switches.

## Sensor support

Koaibo can read Intel coretemp and AMD k10temp or zenpower temperatures, with CPU thermal zones as a fallback. Battery percentage averages the available system batteries and excludes devices such as wireless mice. Missing or unreadable sensors report -1. These readings use the standard Linux sysfs files and require no helper installation.

Open Reveal Statistics → Hardware for the per-adapter list, available temperature sensors, fan RPM and power. NVIDIA fan percent is distinct from RPM. These readings are read-only. No fan speed controls or elevated permissions are needed.

An asterisk marks the GPU used for mascot reactions and AI load thresholds. Koaibo uses the first reporting NVIDIA adapter from nvidia-smi, then the boot AMD or Intel DRM adapter, then the lowest card number. To select a different available adapter for one run, use KOAIBO_GPU=card1 ./koaibo or KOAIBO_GPU=nvidia:1 ./koaibo with the ID shown in Hardware. This selects monitoring only. It reads temperature, busy percentage and dedicated memory from the driver when available. For Intel utilization, install intel-gpu-tools with sudo apt install intel-gpu-tools. When permitted, the busiest engine supplies the reading if the driver lacks a busy percentage. Shared memory and missing sensors report unavailable. Run Koaibo as your normal desktop user.

## Build from source

Build both JARs with ant jar using JDK 17 or newer. Run bash native/build-llm-linux.sh on Ubuntu x86-64 with curl, tar and a C compiler. Run bash installer/linux/runtime.sh in a clean build tree to fetch and verify the pinned JetBrains Runtime. Then run python3 installer/build-linux.py. Run python3 installer/linux/package.py dist/koaibo-*-linux-preview.tar.gz with squashfs-tools, desktop-file-utils and dpkg-deb to create both installers. The tarball is written to dist/ and includes the redistributable pack allowlist shared with the Windows installer.

## Automated desktop checks

The Desktop checks workflow builds the archive on Ubuntu 24.04 and opens it under Xvfb. It checks for the app controls, a visible mascot, and the editor. The second launch exercises the GNOME Wayland session settings over X11. These checks complement testing in an actual GNOME Wayland session.

To run the Linux smoke test after building the archive, install pulseaudio, pulseaudio-utils, python3-venv, xvfb, xauth, openbox, xcompmgr, xdotool, x11-apps, and x11-utils, then run:

    xvfb-run -a -s '-screen 0 1280x800x24' bash installer/test-linux-launch.sh dist/koaibo-*-linux-preview.tar.gz

The Windows job runs the existing installer regression with a disposable copy of the helper binaries from the pinned Windows release.

## Cross-platform parity

Koaibo provides the shared companion menu to desktops without a tray, uses individual monitor work areas and fullscreen bounds, and shares foreground application context using application names. Check dock clearance and fullscreen transitions on each monitor. Native work areas come from the compositor when available. X11 uses Java screen insets. Direct fan speed control is limited to compatible ThinkPads.

The automated launch checks are the first gate. For stable support, verify the same workflows on Windows, GNOME Wayland, KDE Plasma 6 Wayland and X11:

- Mascots, dice, collisions, animations, the editor, saved instances, and upgrades.
- Desktop window placement and interactions, global input, and click-through status and effect overlays.
- Screen capture and ambient lighting, local AI, microphone and system audio, and available hardware telemetry.
- Native packaging and updates for the running platform.

GNOME Wayland and X11 need different desktop integrations. Keep shared behavior in the app, with capabilities and platform-specific implementations in their desktop backends. Where a feature depends on a compositor, driver, or device, test that combination and document the dependency.

## Ubuntu desktop verification

Test on GNOME Wayland, KDE Plasma 6 Wayland and Xorg. Include a session without DISPLAY. Move the pointer away from a mascot and onto each display. Check the mascot follows the pointer where its behavior allows. Carry a movable, unmaximized test window across a monitor boundary. Try a display left of the primary monitor, mixed scales, a dock and a workspace change. Confirm the title bar stays reachable and a blocked window stops following the mascot. Check that the control window or tray opens, a mascot draws with transparent edges, right-click menus work, dragging and dice rolls work, mascot collision works, the editor launches and saves to a disposable pack, and settings and mascots restore after Quit. Also check a multi-monitor layout and confirm that Windows-only features are not offered as Linux update installers.
