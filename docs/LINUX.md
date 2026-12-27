# Koaibo Linux preview

This x86-64 preview targets Ubuntu GNOME on Wayland through XWayland. Use the same package in an Xorg session. This preview requires a graphical X11 display exposed as DISPLAY and a Java 17 or newer desktop runtime.

## Install on Ubuntu

Save the preview archive in Downloads. Open Terminal and run these commands. If the archive has a different version in its filename, use that filename in the tar command.

    sudo apt install openjdk-17-jre xwayland python3-xlib python3-gi libx11-dev libxext-dev libxrender-dev
    mkdir -p "$HOME/koaibo-linux-test"
    tar -xzf "$HOME/Downloads/koaibo-2.1.6-linux-preview.tar.gz" -C "$HOME/koaibo-linux-test"
    cd "$HOME/koaibo-linux-test/koaibo"
    ./koaibo

The preview bundles a native bridge that looks for the unversioned X11 libraries supplied by these Ubuntu development packages.

On GNOME Wayland, the control window provides Mascot Library, Settings, Mascot Editor, and Quit. Run ./koaibo --editor from the extracted folder to open the editor directly. On X11, Koaibo uses the system tray when the session provides one.

To confirm what you are testing, run echo "$XDG_SESSION_TYPE". GNOME Wayland should report wayland. To test X11 separately, select an Xorg session at login if one is available.

Use a separate writable folder for each test installation. Keep conf, img, and both JARs together. The app saves settings and mascot state in that folder.

## Preview scope

The preview uses Java desktop windows with the same mascot engine, XML packs, dice physics, and editor as Windows. Mascot-to-mascot collision uses Koaibo's own surfaces. Global shortcuts across Wayland apps, Windows GPU effects and hardware controls, and the Windows installer updater are outside this preview. Native Wayland rendering and window integration require a compositor-specific backend.

## Desktop windows and overlays in Preview 3

On X11 the packaged app automatically reads visible window frames through python3-xlib. On GNOME Wayland the default view covers XWayland clients. To include native Wayland apps on GNOME Shell 46–50, run these commands from the newly extracted koaibo directory.

    mkdir -p "$HOME/.local/share/gnome-shell/extensions"
    cp -R windows@koaibo.github.io "$HOME/.local/share/gnome-shell/extensions/"

Sign out and back in, then run the following command.

    gnome-extensions enable windows@koaibo.github.io

The extension exposes app frame positions, sizes, stacking order and numeric identifiers to clients on your session bus. While enabled, session bus clients can also request moves of visible, movable normal windows on your active workspace. It omits titles and contents. Disable it with gnome-extensions disable windows@koaibo.github.io. The app checks again every five seconds if the extension is missing.

Test with two overlapping app windows. Check exposed top and side edges, then drag, minimize and close the supporting window. Repeat on another workspace and at your usual display scale. Try a mascot with a window carrying action and throwing enabled. Use a disposable, unmaximized app window. The window manager may constrain placement. Automatic minimizing is unsupported.

Status badges, beams, weather and terrain use transparent X11 windows with empty input regions. On GNOME Wayland the extension uses non-interactive compositor actors for matching XWayland overlays. The Java app still needs XWayland. Check that clicks pass through and that overlays follow the mascot at your usual display scale. Real GNOME behavior needs verification.

## Sensor support in Preview 3

Koaibo can read Intel coretemp and AMD k10temp or zenpower temperatures, with CPU thermal zones as a fallback. Battery percentage averages the available system batteries and excludes devices such as wireless mice. Missing or unreadable sensors report -1. These readings use the standard Linux sysfs files and require no helper installation.

GPU monitoring uses nvidia-smi when installed. Otherwise Koaibo selects the boot AMD or Intel DRM adapter, falling back to the lowest card number. It reads temperature, busy percentage and dedicated memory from the driver when available. For Intel utilization, install intel-gpu-tools with sudo apt install intel-gpu-tools. When permitted, the busiest engine supplies the reading if the driver lacks a busy percentage. Shared memory and missing sensors report unavailable. Run Koaibo as your normal desktop user.

## Build from source

Build both JARs with ant jar using JDK 17 or newer. From the checkout, run python3 installer/build-linux.py. The tarball is written to dist/ and includes the redistributable pack allowlist shared with the Windows installer.

## Automated desktop checks

The Desktop checks workflow builds the archive on Ubuntu 24.04 and opens it under Xvfb. It checks for the app controls, a visible mascot, and the editor. The second launch exercises the GNOME Wayland session settings over X11. These checks complement testing in an actual GNOME Wayland session.

To run the Linux smoke test after building the archive, install xvfb, xauth, openbox, xcompmgr, xdotool, x11-apps, and x11-utils, then run:

    xvfb-run -a -s '-screen 0 1280x800x24' bash installer/test-linux-launch.sh dist/koaibo-*-linux-preview.tar.gz

The Windows job runs the existing installer regression with a disposable copy of the helper binaries from the pinned Windows release.

## Cross-platform parity

The preview launch checks are the first gate. For stable support, verify the same workflows on Windows, Ubuntu GNOME Wayland, and X11:

- Mascots, dice, collisions, animations, the editor, saved instances, and upgrades.
- Desktop window placement and interactions, global input, and click-through status and effect overlays.
- Screen capture and ambient lighting, local AI, microphone and system audio, and available hardware telemetry.
- Native packaging and updates for the running platform.

GNOME Wayland and X11 need different desktop integrations. Keep shared behavior in the app, with capabilities and platform-specific implementations in their desktop backends. Where a feature depends on a compositor, driver, or device, test that combination and document the dependency.

## Ubuntu desktop verification

Test on a GNOME Wayland session with XWayland and again in an Xorg session. Check that the control window or tray opens, a mascot draws with transparent edges, right-click menus work, dragging and dice rolls work, mascot collision works, the editor launches and saves to a disposable pack, and settings and mascots restore after Quit. Also check a multi-monitor layout and confirm that Windows-only features are not offered as Linux update installers.
