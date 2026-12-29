"""Produce Ubuntu amd64 and Type 2 AppImage launchers from the tested portable archive."""
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
VERSION = (HERE / "preview-version").read_text().strip()
DEPS = """openjdk-21-jre libwayland-client0 libwayland-cursor0 libwayland-egl1 libxkbcommon0 xdg-desktop-portal-gnome pipewire gir1.2-gstreamer-1.0 gstreamer1.0-pipewire gstreamer1.0-plugins-base gstreamer1.0-plugins-good libxtst6 libxkbcommon-x11-0
libx11-xcb1 libxinerama1 python3-xlib python3-gi python3-gi-cairo gir1.2-gtklayershell-0.1 gir1.2-gtk-3.0 gir1.2-atspi-2.0 at-spi2-core libx11-dev libxext-dev libxrender-dev
pulseaudio-utils playerctl libgl1 libgl1-mesa-dri libgomp1 libvulkan1 libsecret-tools
gnome-keyring espeak-ng python3-venv zenity""".split()
RUNTIME = "2fca8b443c92510f1483a883f60061ad09b46b978b2631c807cd873a47ec260d"


def put(path, text, mode=0o644):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    path.chmod(mode)


def desktop(editor=False):
    name = "Koaibo Mascot Editor" if editor else "Koaibo Linux Preview"
    command = "koaibo --editor" if editor else "koaibo"
    return f"""[Desktop Entry]
Type=Application
Name={name}
Comment=Desktop mascot companion and editor
Exec={command}
Icon=koaibo
Terminal=false
Categories=Game;
"""


def payload(folder, archive):
    folder.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(archive, folder / "payload.tar.gz")
    shutil.copyfile(HERE / "manage.py", folder / "manage.py")
    put(folder / "preview-version", VERSION + "\n")
    put(folder / "sha256", hashlib.sha256(archive.read_bytes()).hexdigest() + "\n")


def build(archive):
    dist = archive.parent
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        deb = work / "deb"
        payload(deb / "usr/share/koaibo-preview", archive)
        put(deb / "usr/bin/koaibo", '#!/bin/sh\nexec /usr/bin/python3 -I /usr/share/koaibo-preview/manage.py "$@"\n', 0o755)
        put(deb / "DEBIAN/control", f"""Package: koaibo-preview
Version: {VERSION.replace('-linux-preview.', '~preview.').replace('-linux-rc.', '~rc.').removesuffix('-linux')}
Section: games
Priority: optional
Architecture: amd64
Maintainer: Koaibo Project <kobitz@users.noreply.github.com>
Homepage: https://github.com/kobitz/koaibo
Depends: python3 (>= 3.11), {', '.join(DEPS).replace('xdg-desktop-portal-gnome', 'xdg-desktop-portal-gnome | xdg-desktop-portal-kde')}
Description: Koaibo desktop mascots and editor for Ubuntu
 Native Wayland desktop mascots for GNOME and KDE Plasma, with X11 support.
""")
        apps = deb / "usr/share/applications"
        put(apps / "koaibo.desktop", desktop())
        put(apps / "koaibo-editor.desktop", desktop(True))
        icon = deb / "usr/share/pixmaps/koaibo.png"
        icon.parent.mkdir()
        shutil.copyfile(ROOT / "img/icon-large.png", icon)
        doc = deb / "usr/share/doc/koaibo-preview"
        doc.mkdir(parents=True)
        shutil.copyfile(ROOT / "LICENSE", doc / "copyright")
        subprocess.run(["desktop-file-validate", *apps.glob("*.desktop")], check=True)
        subprocess.run(["dpkg-deb", "--root-owner-group", "-Znone", "--build", deb,
                        dist / f"koaibo-{VERSION}-amd64.deb"], check=True)

        app = work / "AppDir"
        payload(app, archive)
        put(app / "dependencies", " ".join(DEPS))
        put(app / "AppRun", '#!/bin/sh\nexec /usr/bin/python3 -I "$(dirname "$0")/manage.py" "$@"\n', 0o755)
        put(app / "koaibo.desktop", desktop())
        shutil.copyfile(icon, app / "koaibo.png")
        (app / ".DirIcon").symlink_to("koaibo.png")
        runtime = work / "runtime"
        subprocess.run(["curl", "--retry", "3", "-fsSL",
                        "https://github.com/AppImage/type2-runtime/releases/download/20251108/runtime-x86_64",
                        "-o", runtime], check=True)
        if hashlib.sha256(runtime.read_bytes()).hexdigest() != RUNTIME:
            raise ValueError("AppImage runtime changed. Review the upstream binary before updating the pin.")
        image = dist / f"koaibo-{VERSION}-x86_64.AppImage"
        squash = work / "app.squashfs"
        subprocess.run(["mksquashfs", app, squash, "-noappend", "-all-root", "-no-progress", "-no-xattrs"], check=True)
        with image.open("wb") as out, squash.open("rb") as data:
            out.write(runtime.read_bytes())
            shutil.copyfileobj(data, out)
        image.chmod(0o755)


if __name__ == "__main__":
    build(Path(sys.argv[1]).resolve())
