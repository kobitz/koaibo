"""Local fixture only. No network and no real desktop profile."""
import hashlib
import io
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
from unittest.mock import patch
import manage as u

assert u.number("2.1.6-linux-preview.10") < u.number("2.1.6-linux-rc.1") < u.number("2.1.6-linux-rc.2")

with tempfile.TemporaryDirectory() as test:
    base = Path(test)
    source = base / "profile" / u.EXTENSION
    source.mkdir(parents=True)
    with patch.object(u, "ROOT", base / "profile"), patch.object(u, "PROFILE", source.parent):
        for name in ("metadata.json", "extension.js"):
            (source / name).write_text("one")
        assert u.extension_files() and not u.extension_files()
        dest = base / "gnome-shell/extensions" / u.EXTENSION
        (dest / "gestures.txt").write_text("ctrl")
        (source / "extension.js").write_text("two")
        assert u.extension_files() and (dest / "gestures.txt").read_text() == "ctrl"
        (dest / "extension.js").write_text("local")
        try:
            u.extension_files()
            raise AssertionError("overwrote custom extension")
        except RuntimeError:
            assert (dest / "extension.js").read_text() == "local"

manager = Path(sys.argv[1])
assert (u.ROOT / "configured").exists() and str(u.ROOT).startswith("/tmp/")
current = u.version(u.CURRENT)
major, minor, patch_number, _, _ = u.number(current)
next_version = f"{major}.{minor}.{patch_number + 1}-linux"
name = "koaibo-" + next_version + ".tar.gz"
url = u.BASE + f"v{major}.{minor}.{patch_number + 1}/" + name
settings = u.PROFILE / "conf/settings.properties"
original = settings.read_bytes()
custom = u.PROFILE / "img/koaibo/shime1.png"
custom.write_bytes(b"custom sprite")
memory = u.PROFILE / "memory.json"
memory.write_bytes(b"personal")
archive = io.BytesIO()
with tarfile.open(fileobj=archive, mode="w:gz") as tar:
    for path in sorted(u.REQUIRED | {"conf/addition.txt"}):
        data = next_version.encode() if path == "preview-version" else b"new"
        info = tarfile.TarInfo("koaibo/" + path)
        info.mode = 0o755
        info.size = len(data)
        tar.addfile(info, io.BytesIO(data))
body = archive.getvalue()
sha = hashlib.sha256(body).hexdigest()
asset = dict(name=name, browser_download_url=url, size=len(body), digest="sha256:" + sha, state="uploaded")
release = dict(tag_name=f"v{major}.{minor}.{patch_number + 1}", prerelease=False, draft=False, assets=[asset])
for skip in (dict(release, prerelease=True), dict(release, draft=True),
             dict(release, tag_name="v3.0.0"), dict(release, assets=[dict(asset, browser_download_url="https://example.org")])):
    assert u.candidate([skip], current) is None
release_220 = "2.2.0-linux"
release_220_name = "koaibo-" + release_220 + ".tar.gz"
stable_220 = dict(release, tag_name="v2.2.0", prerelease=False, assets=[dict(
    asset, name=release_220_name,
    browser_download_url=u.BASE + "v2.2.0/" + release_220_name)])
assert u.candidate([stable_220], "2.1.6-linux-rc.8")[0] == release_220
assert u.candidate([stable_220], release_220) is None
assert u.candidate([dict(stable_220, prerelease=True)], "2.1.6-linux-rc.8") is None
assert u.candidate([dict(stable_220, draft=True)], "2.1.6-linux-rc.8") is None
release_221 = "2.2.1-linux"
release_221_name = "koaibo-" + release_221 + ".tar.gz"
stable_221 = dict(release, tag_name="v2.2.1", prerelease=False, assets=[dict(
    asset, name=release_221_name,
    browser_download_url=u.BASE + "v2.2.1/" + release_221_name)])
assert u.candidate([stable_221], release_220)[0] == release_221
assert u.candidate([stable_221], release_221) is None
future = "2.3.0-linux-rc.1"
future_name = "koaibo-" + future + ".tar.gz"
beta = dict(release, tag_name="v" + future, prerelease=True, assets=[dict(asset, name=future_name,
            browser_download_url=u.BASE + "v" + future + "/" + future_name)])
assert u.candidate([beta], "2.2.0-linux-preview.1") and u.candidate([beta], current) is None
item = u.candidate([release], current)
assert item and not u.candidate([release], next_version)
try:
    u.stage(item, io.BytesIO(body[:-1] + b"X"))
    raise AssertionError("Accepted damaged file")
except ValueError:
    assert not list(u.ROOT.glob("*.pending"))
bad = io.BytesIO()
with tarfile.open(fileobj=bad, mode="w:gz") as tar:
    tar.addfile(tarfile.TarInfo("koaibo/../escape"))
with tempfile.TemporaryDirectory() as folder:
    file = Path(folder) / "bad.tar.gz"
    file.write_bytes(bad.getvalue())
    try:
        u.unpack(file, Path(folder) / "files", next_version)
        raise AssertionError("Unsafe archive")
    except ValueError:
        assert not (Path(folder) / "escape").exists()
with patch.object(u, "fetch", side_effect=lambda link: io.BytesIO(
        u.json.dumps([release]).encode() if link == u.API else body)) as fetch:
    u.check(True)
    assert fetch.call_count == 0
    u.MODE.touch()
    u.check(True)
    u.check(True)
    assert fetch.call_count == 2
assert u.version(u.CURRENT) == current
def launch():
    return subprocess.check_output([sys.executable, "-I", manager, "--version"], text=True).strip()
with (u.ROOT / "session.lock").open("a") as lock:
    u.fcntl.flock(lock, u.fcntl.LOCK_SH)
    assert launch() == current
assert launch() == next_version
assert launch() == next_version
assert settings.read_bytes() == original and custom.read_bytes() == b"custom sprite"
assert memory.read_bytes() == b"personal" and (u.PROFILE / "conf/addition.txt").read_bytes() == b"new"
print("PASS update filtering, checksum, safe extraction, daily opt-in, deferred activation and preserved data")

with tempfile.TemporaryDirectory() as sandbox:
    root = Path(sandbox)
    with patch.object(u, "ROOT", root), patch.object(u, "CURRENT", root / "current"), patch.object(u, "PROFILE", root / "profile"):
        for i in range(1, 6):
            folder = root / f"2.1.6-linux-rc.{i}"
            for name in u.REQUIRED:
                path = folder / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(folder.name)
            (root / ("installed-" + folder.name + ".json")).write_text(u.json.dumps(u.inventory(folder)))
        u.CURRENT.symlink_to(folder.name)
        (root / "2.1.6-linux-rc.1/img/koaibo/shime1.png").write_text("edited")
        (root / "2.1.6-linux-rc.2/link").symlink_to(folder)
        u.prune()
        assert u.CURRENT.exists() and (root / "2.1.6-linux-rc.4").exists()
        assert not (root / "2.1.6-linux-rc.3").exists()
        assert (root / "2.1.6-linux-rc.2/link").is_symlink()
        assert (root / "2.1.6-linux-rc.1/img/koaibo/shime1.png").read_text() == "edited"
print("PASS stable migration and retention of active, previous and customized installs")
