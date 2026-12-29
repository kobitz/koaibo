"""Package the built JARs and redistributable assets as a Linux release tarball."""

import io
import re
import subprocess
import tarfile
from pathlib import Path
from tempfile import NamedTemporaryFile
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parent.parent
SHIPPED = (
    "installer/linux/windows.py",
    "installer/linux/kwin.js",
    "installer/linux/capture.py",
    "installer/linux/insert.py",
    "installer/linux/surface.py",
    "installer/linux/manage.py",
    "installer/linux/preview-version",
    "installer/linux/shortcuts.py",
    "installer/linux/gpu.py",
    "LICENSE",
    "docs/HERMES.md",
    "docs/LINUX.md",
    "docs/TWELVEMONKEYS.txt",
    "shimeji-video-tracker.xpi",
    "wakeword_server.py",
    "whisper_server.py",
)
PERSONAL_FILES = {
    "api.properties", "chat.log", "driveembed.txt", "driveindex.txt",
    "memory.json", "relationship_journal.txt",
}


def tracked_assets(*paths):
    raw = subprocess.check_output(["git", "ls-files", "--cached", "-z", "--", *paths], cwd=ROOT)
    files = (Path(name) for name in raw.decode("utf-8").split("\0") if name)
    return sorted({
        path.as_posix() for path in files
        if path.name.lower() not in PERSONAL_FILES
        and not re.search(r"\.(?:bak|log)(?:\.|$)|^agent-.*\.tsv$", path.name, re.IGNORECASE)
    })


def add_output(bundle, file, destination, executable=False):
    if not file.is_file() or file.is_symlink():
        raise ValueError(f"Missing or linked input: {file}")
    info = bundle.gettarinfo(str(file), f"koaibo/{destination}")
    info.uid = info.gid = 0
    info.uname = info.gname = ""
    info.mode = 0o755 if executable else 0o644
    with file.open("rb") as stream:
        bundle.addfile(info, stream)


def main():
    version = re.search(r'<property name="version" value="([\d.]+)"', (ROOT / "build.xml").read_text("utf-8"))[1]
    with ZipFile(ROOT / "target/koaibo.jar") as jar:
        manifest = jar.read("META-INF/MANIFEST.MF").decode("utf-8")
        if f"Implementation-Version: {version}" not in manifest.splitlines():
            raise ValueError("Build koaibo.jar from the current source with ant jar.")

    packs = [
        line.strip() for line in (ROOT / "installer/mascots.txt").read_text("utf-8").splitlines()
        if line.strip() and not line.lstrip().startswith("#")
    ]
    for pack in packs:
        if not re.fullmatch(r"[\w.-]+", pack) or pack in {".", ".."}:
            raise ValueError(f"Invalid redistributable pack name: {pack}")
        if not (ROOT / "img" / pack / "shime1.png").is_file():
            raise ValueError(f"Missing redistributable pack: {pack}")

    assets = tracked_assets("conf", "img", *(f"img/{name}" for name in packs))
    assets = [
        path for path in assets
        if path.startswith("conf/")
        or (path.count("/") == 1 and Path(path).suffix.lower() in {".png", ".ico"})
        or any(path.startswith(f"img/{name}/") for name in packs)
    ]
    assets.remove("conf/settings.properties")
    sounds = set()
    for name in assets:
        if name.startswith("img/") and name.endswith(".xml"):
            sounds.update(re.findall(r'/([^"/\\<>]+\.wav)', (ROOT / name).read_text("utf-8-sig"), re.IGNORECASE))

    # Use the committed fresh-install settings, even when a developer has changed local defaults.
    settings = subprocess.check_output(["git", "show", "HEAD:conf/settings.properties"], cwd=ROOT)
    settings = settings.replace(b"AiProvider=embedded", b"AiProvider=ollama")
    settings = settings.replace(b"# Default local inference runs inside Koaibo. Model files are downloaded separately.",
                                b"# Linux uses the local Ollama service when enabled.")
    settings = settings.replace(b"GpuWeather=false", b"GpuWeather=true").replace(b"GpuTerrain=false", b"GpuTerrain=true")
    settings += b"\nAiEnabled=false\nWhisperVoiceEnabled=false\nLinuxSystemAudio=false\n"
    dist = ROOT / "dist"
    dist.mkdir(exist_ok=True)
    linux_version = (ROOT / "installer/linux/preview-version").read_text("utf-8").strip()
    if not re.fullmatch(re.escape(version) + r"-linux(?:-(?:preview|rc)\.\d+)?", linux_version):
        raise ValueError(f"Linux package version {linux_version!r} does not match JAR version {version}.")
    destination = dist / f"koaibo-{linux_version}.tar.gz"
    with NamedTemporaryFile(prefix=".koaibo-linux-", dir=dist, delete=False) as temporary:
        temporary_path = Path(temporary.name)
    try:
        with tarfile.open(temporary_path, "w:gz", format=tarfile.PAX_FORMAT, dereference=True) as bundle:
            llm = ROOT / "target/llm"
            for name in ("libkoaibo_llm.so", "libggml-base.so.1", "libggml.so.1", "libllama.so.1",
                         "libmtmd.so.1", "libggml-vulkan.so", "LICENSE-llama.cpp.txt"):
                add_output(bundle, llm / name, "llm/" + name)
            cpus = sorted(llm.glob("libggml-cpu-*.so"))
            if not cpus:
                raise ValueError("Run bash native/build-llm-linux.sh before packaging")
            for cpu in cpus:
                add_output(bundle, cpu, "llm/" + cpu.name)
            runtime = ROOT / "target/jbr"
            if not (runtime / "bin/java").is_file():
                raise ValueError("Run bash installer/linux/runtime.sh first")
            for entry in sorted(runtime.rglob("*")):
                if not entry.is_file():
                    continue
                source = entry.resolve()
                if not source.is_relative_to(runtime.resolve()):
                    raise ValueError("Runtime link escapes bundle")
                add_output(bundle, source, "jbr/" + entry.relative_to(runtime).as_posix(),
                           executable=bool(source.stat().st_mode & 0o111))
            for name in ("koaibo.jar", "mascot-editor.jar"):
                add_output(bundle, ROOT / "target" / name, name)
            add_output(bundle, ROOT / "installer/koaibo-linux.sh", "koaibo", executable=True)
            add_output(bundle, ROOT / "installer/linux/setup-voice.sh", "setup-voice.sh", executable=True)
            for name in ("metadata.json", "extension.js"):
                add_output(bundle, ROOT / "installer/linux/gnome" / name, f"windows@koaibo.github.io/{name}")
            for name in SHIPPED:
                add_output(bundle, ROOT / name, Path(name).name)
            for name in assets:
                add_output(bundle, ROOT / name, name)
            for name in sorted(sounds):
                source = ROOT / "sound" / name
                if not source.is_file():
                    source = ROOT / "dist/release-support/sound" / name
                add_output(bundle, source, f"sound/{name}")
            info = tarfile.TarInfo("koaibo/conf/settings.properties")
            info.mode, info.size = 0o644, len(settings)
            bundle.addfile(info, io.BytesIO(settings))
        temporary_path.replace(destination)
    finally:
        temporary_path.unlink(missing_ok=True)
    print(destination)


if __name__ == "__main__":
    main()
