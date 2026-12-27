# Koaibo Linux preview

This x86-64 preview targets Ubuntu GNOME on Wayland through XWayland. Use the same package in an Xorg session. This preview requires a graphical X11 display exposed as DISPLAY and a Java 17 or newer desktop runtime.

## Install on Ubuntu

Save the preview archive in Downloads. Open Terminal and run these commands. If the archive has a different version in its filename, use that filename in the tar command.

    sudo apt install openjdk-17-jre xwayland libx11-dev libxext-dev libxrender-dev
    mkdir -p "$HOME/koaibo-linux-test"
    tar -xzf "$HOME/Downloads/koaibo-2.1.6-linux-preview.tar.gz" -C "$HOME/koaibo-linux-test"
    cd "$HOME/koaibo-linux-test/koaibo"
    ./koaibo

The preview bundles a native bridge that looks for the unversioned X11 libraries supplied by these Ubuntu development packages.

On GNOME Wayland, the control window provides Mascot Library, Settings, Mascot Editor, and Quit. Run ./koaibo --editor from the extracted folder to open the editor directly. On X11, Koaibo uses the system tray when the session provides one.

To confirm what you are testing, run echo "$XDG_SESSION_TYPE". GNOME Wayland should report wayland. To test X11 separately, select an Xorg session at login if one is available.

Use a separate writable folder for each test installation. Keep conf, img, and both JARs together. The app saves settings and mascot state in that folder.

## Preview scope

The preview uses Java desktop windows with the same mascot engine, XML packs, dice physics, and editor as Windows. Mascot-to-mascot collision uses Koaibo's own surfaces. Interaction with other apps' windows, global shortcuts across Wayland apps, Windows GPU effects and hardware controls, native overlay badges, and the Windows installer updater are outside this preview. Native Wayland rendering and window integration require a compositor-specific backend.

## Sensor support in development builds

After Preview 2, Koaibo can read Intel coretemp and AMD k10temp or zenpower temperatures, with CPU thermal zones as a fallback. Battery percentage averages the available system batteries and excludes devices such as wireless mice. Missing or unreadable sensors report -1. These readings use the standard Linux sysfs files and require no helper installation.

## Build from source

Build both JARs with ant jar using JDK 17 or newer. From the checkout, run python3 installer/build-linux.py. The tarball is written to dist/ and includes the redistributable pack allowlist shared with the Windows installer.

## Automated desktop checks

The Desktop checks workflow builds the archive on Ubuntu 24.04 and opens it under Xvfb. It checks for the app controls, a visible mascot, and the editor. The second launch exercises the GNOME Wayland session settings over X11. These checks complement testing in an actual GNOME Wayland session.

To run the Linux smoke test after building the archive, install xvfb, xauth, openbox, xcompmgr, xdotool, and x11-utils, then run:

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
