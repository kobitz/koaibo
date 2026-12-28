"""Read available adapters without mixing readings across GPUs."""
import json
import sys
import math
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


VENDORS = {0x1002: "AMD", 0x8086: "Intel", 0x10de: "NVIDIA", 0x1a03: "ASPEED",
           0x1d17: "Zhaoxin", 0x1ed5: "Moore Threads"}


def board(device):
    for name in ("power1_average", "power1_input"):
        for path in sorted(device.glob("hwmon/hwmon*/" + name)):
            watts = number(path) / 1000000
            if 0 <= watts <= 5000:
                return watts
    return -1


def adapters(root):
    devices = []
    for card in root.glob("card[0-9]*"):
        if not card.name[4:].isdigit():
            continue
        device = card / "device"
        if number(device / "vendor") in VENDORS:
            devices.append(card)
    return sorted(devices, key=lambda c: (-number(c / "device/boot_vga"), int(c.name[4:])))


def adapter(root):
    return next(iter(adapters(root)), None)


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


def metric(value, maximum):
    try:
        value = float(value)
        return value if math.isfinite(value) and 0 <= value <= maximum else -1
    except ValueError:
        return -1


def nvidia_row(line):
    parts = line.strip().split(",")
    if len(parts) != 7 or not parts[0].strip().isdigit():
        return None
    key = "nvidia:" + parts[0].strip()
    values = tuple(metric(item, limit) for item, limit in
                   zip(parts[1:], (150, 100, 1 << 24, 1 << 24, 100, 5000)))
    return key, values


def read_nvidia(stream, readings):
    for line in stream:
        row = nvidia_row(line)
        if row:
            readings[row[0]] = time.monotonic(), row[1]


def report(cards, intel, nvidia, now, preferred):
    rows = [(key, *values) for key, (stamp, values) in sorted(nvidia.copy().items()) if now - stamp < 3]
    have_smi = bool(rows)
    for card in cards:
        device = card / "device"
        vendor = number(device / "vendor")
        if vendor not in VENDORS or (vendor == 0x10de and have_smi):
            continue
        timestamp, busy = intel[card].latest if card in intel else (0, -1)
        values = sample(device, busy if now - timestamp < 3 else -1)
        watts = board(device)
        if vendor not in (0x1002, 0x8086) and max(*values, watts) < 0:
            continue
        rows.append((card.name + " " + VENDORS[vendor], *values, -1, watts))
    if preferred:
        rows.sort(key=lambda row: row[0].split()[0] != preferred)
    return ";".join(",".join(map(str, row)) for row in rows)


def main():
    root = Path("/sys/class/drm")
    preferred = os.getenv("KOAIBO_GPU", "")
    intel, nvidia, children = {}, {}, {}
    tool = "/usr/bin/intel_gpu_top"
    smi = sys.argv[1] if len(sys.argv) == 2 else ""
    retry = {}
    try:
        while True:
            cards = adapters(root)
            for key, child in list(children.items()):
                if child.poll() is not None:
                    del children[key]
                    retry[key] = time.monotonic() + 60
                    if key in intel:
                        del intel[key]
            if smi and "nvidia" not in children and time.monotonic() >= retry.get("nvidia", 0):
                try:
                    child = subprocess.Popen([smi, "--query-gpu=index,temperature.gpu,utilization.gpu,memory.free,memory.total,fan.speed,power.draw",
                                              "--format=csv,noheader,nounits", "-l", "1"],
                                             stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
                    children["nvidia"] = child
                    threading.Thread(target=read_nvidia, args=(child.stdout, nvidia), daemon=True).start()
                except OSError:
                    retry["nvidia"] = time.monotonic() + 60
            for card in cards:
                if card in intel or time.monotonic() < retry.get(card, 0) or number(card / "device/vendor") != 0x8086 or not os.access(tool, os.X_OK):
                    continue
                counter = intel[card] = IntelCounters()
                try:
                    child = subprocess.Popen([tool, "-d", "drm:/dev/dri/" + card.name, "-J", "-s", "1000"],
                                             stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
                    children[card] = child
                    threading.Thread(target=counter.read, args=(child.stdout,), daemon=True).start()
                except OSError:
                    del intel[card]
                    retry[card] = time.monotonic() + 60
            print(report(cards, intel, nvidia, time.monotonic(), preferred), flush=True)
            time.sleep(1)
    finally:
        for child in children.values():
            child.terminate()
            child.wait()


if __name__ == "__main__":
    main()
