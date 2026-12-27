"""Read a single DRM adapter. Output the same units as Koaibo's NVIDIA reader."""
import json
import os
from pathlib import Path
import subprocess
import threading
import time


def number(path):
    try:
        return int(path.read_text().strip(), 0)
    except (OSError, ValueError):
        return -1


def adapter(root):
    devices = []
    for card in root.glob("card[0-9]*"):
        if not card.name[4:].isdigit():
            continue
        device = card / "device"
        if number(device / "vendor") in (0x1002, 0x8086):
            devices.append(card)
    return max(devices, key=lambda c: (number(c / "device/boot_vga"), -int(c.name[4:])), default=None)


def sample(device, intel_busy=-1):
    temperature = -1
    for sensor in sorted(device.glob("hwmon/hwmon*/temp*_input")):
        label = sensor.with_name(sensor.name.replace("_input", "_label"))
        try:
            if any(word in label.read_text().lower() for word in ("mem", "vram", "junction")):
                continue
        except OSError:
            pass
        value = number(sensor)
        if 0 < value <= 150000:
            temperature = value / 1000
            break
    busy = number(device / "gpu_busy_percent")
    if not 0 <= busy <= 100:
        busy = intel_busy
    total = number(device / "mem_info_vram_total")
    used = number(device / "mem_info_vram_used")
    free = (total - used) / 1048576 if total > 0 and 0 <= used <= total else -1
    return temperature, busy, free, total / 1048576 if total > 0 else -1


def engine_load(data):
    readings = [engine.get("busy") for engine in data.get("engines", {}).values()]
    return max((v for v in readings if isinstance(v, (int, float)) and 0 <= v <= 100), default=-1)


class IntelCounters:
    latest = (0, -1)

    def read(self, stream):
        # intel_gpu_top emits a JSON array of multiline samples.
        buffer = ""
        for line in stream:
            buffer += line
            buffer = buffer.lstrip(" \r\n\t[,")
            if not buffer:
                continue
            try:
                data, end = json.JSONDecoder().raw_decode(buffer)
            except ValueError:
                if len(buffer) > 1048576:
                    return
                continue
            self.latest = time.monotonic(), engine_load(data)
            buffer = buffer[end:]


def main():
    card = adapter(Path("/sys/class/drm"))
    if card is None:
        return
    device = card / "device"
    counter = IntelCounters()
    process = None
    tool = "/usr/bin/intel_gpu_top"
    if number(device / "vendor") == 0x8086 and os.access(tool, os.X_OK):
        try:
            process = subprocess.Popen([tool, "-d", "drm:/dev/dri/" + card.name, "-J", "-s", "1000"],
                                       stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
            threading.Thread(target=counter.read, args=(process.stdout,), daemon=True).start()
        except OSError:
            pass
    try:
        while True:
            timestamp, busy = counter.latest
            values = sample(device, busy if time.monotonic() - timestamp < 3 else -1)
            print(*values, sep=",", flush=True)
            time.sleep(1)
    finally:
        if process is not None:
            process.terminate()
            process.wait()


if __name__ == "__main__":
    main()
