# Koaibo Linux preview

This x86-64 preview targets Ubuntu GNOME on Wayland through XWayland. Use the same package in an Xorg session. This preview requires a graphical X11 display exposed as DISPLAY and a Java 17 or newer desktop runtime.

## Install on Ubuntu

Save the preview archive in Downloads. Open Terminal and run these commands. If the archive has a different version in its filename, use that filename in the tar command.

    sudo apt install openjdk-17-jre xwayland
    mkdir -p "$HOME/koaibo-linux-test"
    tar -xzf "$HOME/Downloads/koaibo-2.1.6-linux-preview.tar.gz" -C "$HOME/koaibo-linux-test"
    cd "$HOME/koaibo-linux-test/koaibo"
    ./koaibo

On GNOME Wayland, the control window provides Mascot Library, Settings, Mascot Editor, and Quit. Run ./koaibo --editor from the extracted folder to open the editor directly. On X11, Koaibo uses the system tray when the session provides one.

To confirm what you are testing, run echo "$XDG_SESSION_TYPE". GNOME Wayland should report wayland. To test X11 separately, select an Xorg session at login if one is available.

Use a separate writable folder for each test installation. Keep conf, img, and both JARs together. The app saves settings and mascot state in that folder.

## Preview scope

The preview uses Java desktop windows with the same mascot engine, XML packs, dice physics, and editor as Windows. Mascot-to-mascot collision uses Koaibo's own surfaces. Interaction with other apps' windows, global shortcuts across Wayland apps, Windows GPU effects and hardware controls, native overlay badges, and the Windows installer updater are outside this preview. Native Wayland rendering and window integration require a compositor-specific backend.

## Build from source

Build both JARs with ant jar using JDK 17 or newer. From the checkout, run python3 installer/build-linux.py. The tarball is written to dist/ and includes the redistributable pack allowlist shared with the Windows installer.

## Ubuntu desktop verification

Test on a GNOME Wayland session with XWayland and again in an Xorg session. Check that the control window or tray opens, a mascot draws with transparent edges, right-click menus work, dragging and dice rolls work, mascot collision works, the editor launches and saves to a disposable pack, and settings and mascots restore after Quit. Also check a multi-monitor layout and confirm that Windows-only features are not offered as Linux update installers.
