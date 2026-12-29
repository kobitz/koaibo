"""Koaibo's per-user Linux preview installer. Always run as the desktop user."""
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.request

ROOT = Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share") / "koaibo-preview"
PROFILE = ROOT / "profile"
CURRENT = ROOT / "current"
MODE = ROOT / "automatic"
TAG = re.compile(r"(\d+)\.(\d+)\.(\d+)-linux(?:-(preview|rc)\.(\d+))?")
API = "https://api.github.com/repos/kobitz/koaibo/releases?per_page=50"
BASE = "https://github.com/kobitz/koaibo/releases/download/"
LIMIT = 512 * 1024 * 1024
DATA = {"conf", "img", "sound"}
REQUIRED = {"koaibo", "koaibo.jar", "mascot-editor.jar", "manage.py", "preview-version",
            "conf/settings.properties", "img/koaibo/shime1.png"}


def number(version):
    match = TAG.fullmatch(version)
    if not match:
        raise ValueError("Invalid preview version")
    major, minor, patch, channel, serial = match.groups()
    return int(major), int(minor), int(patch), {"preview": 0, "rc": 1, None: 2}[channel], int(serial or 0)


def version(folder):
    marker = folder / "preview-version"
    return marker.read_text().strip() if marker.exists() else "0.0.0-linux-preview.0"


def digest(path):
    with path.open("rb") as data:
        return hashlib.file_digest(data, "sha256").hexdigest()


def candidate(releases, installed):
    best = None
    for release in releases:
        tag = release.get("tag_name", "")
        if release.get("draft") or not tag.startswith("v"):
            continue
        remote = tag[1:]
        if re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", remote):
            remote += "-linux"
        stable = remote.endswith("-linux")
        if release.get("prerelease") is not (not stable):
            continue
        if installed.endswith("-linux") and not stable:
            continue
        if not TAG.fullmatch(remote) or number(remote) <= number(installed):
            continue
        filename = "koaibo-" + remote + ".tar.gz"
        expected = BASE + tag + "/" + filename
        for asset in release.get("assets", []):
            checksum = asset.get("digest") or ""
            if (asset.get("name") == filename and asset.get("browser_download_url") == expected
                    and asset.get("state") == "uploaded" and 0 < asset.get("size", 0) <= LIMIT
                    and re.fullmatch("sha256:[0-9a-f]{64}", checksum)):
                best = remote, expected, checksum[7:], asset["size"]
                installed = remote
    return best


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Koaibo-Linux-Preview"})
    response = urllib.request.urlopen(req, timeout=25)
    if not response.url.startswith("https://"):
        response.close()
        raise ValueError("Expected HTTPS")
    return response


def stage(item, stream):
    remote, _, checksum, size = item
    with tempfile.TemporaryDirectory(dir=ROOT) as temp:
        file = Path(temp) / "archive"
        with file.open("wb") as out:
            while block := stream.read(1024 * 256):
                if out.tell() + len(block) > size:
                    raise ValueError("Unexpected download size")
                out.write(block)
        if file.stat().st_size != size or digest(file) != checksum:
            raise ValueError("Release checksum mismatch")
        file.replace(ROOT / (remote + "." + checksum + ".pending"))


def check(automatic):
    with (ROOT / "update.lock").open("a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            return "An update check is already running."
        stamp = ROOT / "last-check"
        if automatic and (not MODE.exists() or (stamp.exists() and time.time() - stamp.stat().st_mtime < 86400)):
            return
        stamp.touch()
        with fetch(API) as response:
            item = candidate(json.loads(response.read(4 * 1024 * 1024)), version(CURRENT))
        if not item:
            return "No newer Linux version was found."
        if not (ROOT / (item[0] + "." + item[2] + ".pending")).exists():
            with fetch(item[1]) as response:
                stage(item, response)
        return "Downloaded " + item[0] + ". Quit Koaibo and the editor, then reopen to update."


def unpack(archive, folder, expected):
    total = 0
    seen = set()
    with tarfile.open(archive, "r:gz") as tar:
        for entry in tar:
            parts = entry.name.split("/")
            total += entry.size
            if (not entry.isfile() or len(parts) < 2 or parts[0] != "koaibo"
                    or any(p in ("", ".", "..") for p in parts)
                    or total > LIMIT * 4 or len(seen) >= 50000):
                raise ValueError("Invalid preview archive entry")
            path = folder.joinpath(*parts[1:])
            path.parent.mkdir(parents=True, exist_ok=True)
            with tar.extractfile(entry) as src, path.open("xb") as out:
                shutil.copyfileobj(src, out)
            path.chmod(0o755 if entry.mode & 0o111 else 0o644)
            seen.add("/".join(parts[1:]))
    if not REQUIRED <= seen or version(folder) != expected or not os.access(folder / "koaibo", os.X_OK):
        raise ValueError("Incomplete or mismatched Linux preview")


def merge_defaults(source):
    # Never follow custom pack links or overwrite edited or intentionally deleted assets.
    for group in DATA:
        for item in (source / group).rglob("*"):
            if not item.is_file():
                continue
            relative = item.relative_to(source)
            dest = PROFILE / relative
            old = CURRENT / relative
            if any((PROFILE / parent).is_symlink() for parent in relative.parents) or dest.is_symlink():
                continue
            if dest.exists():
                if (str(relative) == "conf/settings.properties" or not dest.is_file()
                        or not old.is_file() or digest(dest) != digest(old) or digest(item) == digest(old)):
                    continue
            elif old.exists():
                continue
            dest.parent.mkdir(parents=True, exist_ok=True)
            with tempfile.NamedTemporaryFile(dir=dest.parent, delete=False) as out, item.open("rb") as src:
                shutil.copyfileobj(src, out)
            Path(out.name).replace(dest)


def inventory(folder):
    # Only prune complete, unchanged managed trees with an installation receipt.
    files = {}
    for item in folder.rglob("*"):
        if item.is_symlink() or not (item.is_dir() or item.is_file()):
            return None
        if item.is_file():
            files[str(item.relative_to(folder))] = digest(item)
    return files


def prune():
    active = version(CURRENT)
    previous = sorted((p for p in ROOT.iterdir() if TAG.fullmatch(p.name)
                       and number(p.name) < number(active) and not p.is_symlink() and p.is_dir()
                       and version(p) == p.name), key=lambda p: number(p.name), reverse=True)
    for folder in previous[1:]:
        receipt = ROOT / ("installed-" + folder.name + ".json")
        if not receipt.is_file() or receipt.is_symlink():
            continue
        try:
            expected = json.loads(receipt.read_text())
            if (not isinstance(expected, dict) or not REQUIRED <= expected.keys()
                    or folder.resolve().parent != ROOT.resolve() or folder.resolve() == CURRENT.resolve()
                    or folder.resolve() == PROFILE.resolve() or inventory(folder) != expected):
                continue
            shutil.rmtree(folder)
            receipt.unlink()
        except (OSError, ValueError) as error:
            print("Kept older runtime:", error, file=sys.stderr)


def install(archive, release, checksum):
    number(release)
    if digest(archive) != checksum:
        raise ValueError("Archive checksum mismatch")
    PROFILE.mkdir(exist_ok=True)
    target = ROOT / release
    if target.is_symlink():
        raise ValueError("Linked installation directory")
    if not target.exists():
        with tempfile.TemporaryDirectory(dir=ROOT) as temp:
            folder = Path(temp) / "payload"
            folder.mkdir()
            unpack(archive, folder, release)
            receipt = ROOT / ("installed-" + release + ".json")
            pending = Path(temp) / "receipt"
            pending.write_text(json.dumps(inventory(folder)))
            folder.rename(target)
            pending.replace(receipt)
    if version(target) != release:
        raise ValueError("Existing version directory is invalid")
    for item in sorted(target.iterdir()):
        if item.name in DATA:
            continue
        dest = PROFILE / item.name
        link = Path("../current") / item.name
        if dest.is_symlink() and dest.readlink() == link:
            continue
        if dest.exists() or dest.is_symlink():
            raise ValueError("File conflicts with managed component: " + item.name)
        dest.symlink_to(link)
    merge_defaults(target)
    with tempfile.TemporaryDirectory(dir=ROOT) as temp:
        pointer = Path(temp) / "pointer"
        pointer.symlink_to(release)
        pointer.replace(CURRENT)
    try:
        prune()
    except OSError as error:
        print("Skipped runtime cleanup:", error, file=sys.stderr)


def activate(bundle):
    installed = version(CURRENT)
    if bundle and number(version(bundle)) > number(installed):
        install(bundle / "payload.tar.gz", version(bundle), (bundle / "sha256").read_text().strip())
    for path in sorted(ROOT.glob("*.pending"), key=lambda p: number(p.name.rsplit(".", 2)[0]), reverse=True):
        release, checksum, _ = path.name.rsplit(".", 2)
        if (number(release) > number(version(CURRENT)) and
                (not version(CURRENT).endswith("-linux") or release.endswith("-linux"))):
            try:
                install(path, release, checksum)
            except (ValueError, tarfile.TarError):
                path.replace(path.with_suffix(".rejected"))
                raise
        path.unlink()


def notice(message, error=False):
    print(message, file=sys.stderr)
    if Path("/usr/bin/zenity").exists() and (os.getenv("DISPLAY") or os.getenv("WAYLAND_DISPLAY")):
        subprocess.run(["/usr/bin/zenity", "--error" if error else "--info", "--title=Koaibo", "--no-markup", "--text=" + message])


EXTENSION = "windows@koaibo.github.io"
NATIVE = ROOT / "native-wayland"


def desktop():
    names = os.getenv("XDG_CURRENT_DESKTOP", "").upper().split(":")
    return next((name for name in names if name in ("GNOME", "KDE")), "")


def extension_files():
    source = PROFILE / EXTENSION
    target = ROOT.parent / "gnome-shell/extensions" / EXTENSION
    if target.is_symlink():
        raise RuntimeError("Existing extension is linked. Update it manually.")
    target.mkdir(parents=True, exist_ok=True)
    marker = ROOT / "extension-files.json"
    previous = json.loads(marker.read_text()) if marker.exists() else {}
    expected = {name: digest(source / name) for name in ("extension.js", "metadata.json")}
    changed = []
    for name, checksum in expected.items():
        dest = target / name
        if dest.is_symlink() or (dest.exists() and digest(dest) not in (checksum, previous.get(name))):
            raise RuntimeError("Local GNOME extension edits detected. Review " + str(dest) + " before updating.")
        if not dest.exists() or digest(dest) != checksum:
            changed.append(name)
    for name in changed:
        with tempfile.NamedTemporaryFile(dir=target, delete=False) as tmp:
            tmp.write((source / name).read_bytes())
        Path(tmp.name).replace(target / name)
    marker.write_text(json.dumps(expected))
    return bool(changed)


def enable_extension():
    from gi.repository import Gio
    if not Gio.SettingsSchemaSource.get_default().lookup("org.gnome.shell", True):
        raise RuntimeError("GNOME Shell settings unavailable.")
    settings = Gio.Settings.new("org.gnome.shell")
    enabled = settings.get_strv("enabled-extensions")
    disabled = settings.get_strv("disabled-extensions")
    if EXTENSION in disabled and not settings.set_strv("disabled-extensions", [v for v in disabled if v != EXTENSION]):
        raise RuntimeError("Desktop policy blocked extension activation.")
    if EXTENSION not in enabled and not settings.set_strv("enabled-extensions", enabled + [EXTENSION]):
        raise RuntimeError("Could not enable Koaibo in GNOME Extensions.")
    Gio.Settings.sync()


def configure():
    if not Path("/usr/bin/zenity").exists():
        raise RuntimeError("Install zenity for desktop setup.")
    options = []
    name = "Extension" if desktop() == "GNOME" else "Wayland"
    if desktop() and os.getenv("WAYLAND_DISPLAY"):
        description = ("Let mascots climb windows and follow the mouse (GNOME extension)"
                       if desktop() == "GNOME" else "Use Plasma layer-shell and native mascot input")
        options = [str(NATIVE.exists()).upper(), name, description]
    result = subprocess.run(["/usr/bin/zenity", "--list", "--checklist", "--title=Koaibo Linux Preview",
        "--width=580", "--height=340", "--text=Welcome to Koaibo. Settings, mascots and saves stay in your personal profile.\\nAI, microphone and system audio are off on fresh installs.",
        "--column=On", "--column=Option", "--column=Description", "--print-column=2",
        str(MODE.exists()).upper(), "Updates", "Download verified Linux updates daily when launched",
        "FALSE", "Voice", "Install local Whisper and download its model now",
        *options, "--ok-label=Save", "--cancel-label=Skip"], text=True, stdout=subprocess.PIPE)
    if result.returncode == 0:
        choices = result.stdout.strip().split("|")
        if "Updates" in choices:
            MODE.touch()
        else:
            MODE.unlink(missing_ok=True)
        if options and name in choices:
            if desktop() == "GNOME":
                try:
                    extension_files()
                    enable_extension()
                    notice("Sign out and back in to load the extension. Check GNOME Extensions if disabled.")
                except Exception as error:
                    notice(str(error), True)
                    return
            NATIVE.touch()
        elif options:
            NATIVE.unlink(missing_ok=True)
        if "Voice" in choices:
            subprocess.Popen(["/usr/bin/python3", "-I", str(PROFILE / "manage.py"), "--voice"], start_new_session=True)
    elif result.returncode != 1:
        raise RuntimeError("Desktop setup could not open")
    (ROOT / "configured").touch()


def main():
    os.umask(0o077)
    if os.geteuid() == 0:
        raise RuntimeError("Launch Koaibo as your desktop user.")
    ROOT.mkdir(parents=True, exist_ok=True)
    args = sys.argv[1:]
    if args == ["--background"]:
        check(True)
        return
    if args == ["--check-updates"]:
        notice(check(False))
        return
    if args == ["--voice"]:
        with (ROOT / "voice.lock").open("a") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
            with (ROOT / "voice-setup.log").open("w") as log:
                ok = subprocess.run([PROFILE / "setup-voice.sh"], cwd=PROFILE, stdout=log, stderr=log).returncode == 0
            notice("Voice installed. Enable Whisper in Settings." if ok else "Voice setup failed. See " + str(ROOT / "voice-setup.log"), not ok)
        return
    folder = Path(__file__).resolve().parent
    if (folder / "dependencies").exists() and args != ["--version"]:
        packages = (folder / "dependencies").read_text().split()
        if desktop() == "KDE":
            packages = ["xdg-desktop-portal-kde" if p == "xdg-desktop-portal-gnome" else p for p in packages]
        result = subprocess.run(["/usr/bin/dpkg-query", "-W", "-f=" + chr(36) + "{Package} " + chr(36) + "{db:Status-Status}\\n",
                                 *packages], text=True, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        installed = {line.split()[0] for line in result.stdout.splitlines() if line.endswith(" installed")}
        missing = sorted(set(packages) - installed)
        if missing:
            raise RuntimeError("Install the missing Ubuntu packages, then reopen Koaibo.\n\nsudo apt install " + " ".join(missing))
    bundle = folder if (folder / "payload.tar.gz").is_file() else None
    lock = (ROOT / "session.lock").open("a")
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except BlockingIOError:
        fcntl.flock(lock, fcntl.LOCK_SH)
    else:
        try:
            activate(bundle)
        except Exception as error:
            if not CURRENT.exists():
                raise
            notice("Keeping the installed preview. " + str(error), True)
        fcntl.flock(lock, fcntl.LOCK_SH)
    if args == ["--version"]:
        print(version(CURRENT))
        return
    if args == ["--configure"] or not (ROOT / "configured").exists():
        configure()
        if args == ["--configure"]:
            return
    if MODE.exists() and not args:
        subprocess.Popen(["/usr/bin/python3", "-I", str(PROFILE / "manage.py"), "--background"],
                         stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    os.set_inheritable(lock.fileno(), True)
    if NATIVE.exists() and os.getenv("WAYLAND_DISPLAY") and desktop():
        if desktop() == "GNOME" and (ROOT / "extension-files.json").exists():
            try:
                if extension_files():
                    notice("Koaibo updated the GNOME extension. Sign out and back in to reload it.")
            except Exception as error:
                notice(str(error), True)
        # GNOME runs through XWayland: native mode loses button labels and mascot menus there.
        if desktop() != "GNOME":
            os.environ.setdefault("KOAIBO_WAYLAND", "1")
    os.environ["KOAIBO_MANAGED"] = "1"
    os.execv(PROFILE / "koaibo", [str(PROFILE / "koaibo"), *args])


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        if "--background" not in sys.argv:
            notice("Koaibo: " + str(error), True)
        sys.exit(1)
