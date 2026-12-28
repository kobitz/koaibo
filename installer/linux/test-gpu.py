from pathlib import Path
from tempfile import TemporaryDirectory
from gpu import adapter, sample, IntelCounters

with TemporaryDirectory() as folder:
    root = Path(folder)
    assert adapter(root) is None
    device = root / "card0/device"
    chip = device / "hwmon/hwmon2"
    chip.mkdir(parents=True)
    (device / "vendor").write_text("0x1002")
    (chip / "temp1_input").write_text("54600")
    (device / "gpu_busy_percent").write_text("78")
    (device / "mem_info_vram_total").write_text(str(8 << 30))
    (device / "mem_info_vram_used").write_text(str(3 << 30))
    assert sample(adapter(root) / "device") == (54.6, 78, 5120, 8192)
    (device / "vendor").write_text("0x8086")
    (device / "gpu_busy_percent").unlink()
    (device / "mem_info_vram_total").unlink()
    counters = IntelCounters()
    counters.read(['[\n', '{"engines": {\n', '"Render/3D":{"busy":32.5}, "Video":{"busy":8}}}\n'])
    assert sample(adapter(root) / "device", counters.latest[1]) == (54.6, 32.5, -1, -1)
    (chip / "temp1_input").write_text("N/A")
    assert sample(device) == (-1, -1, -1, -1)
print("PASS AMD and Intel GPU fixtures")

from gpu import adapters, nvidia_row, report

with TemporaryDirectory() as folder:
    root = Path(folder)
    for index, vendor in enumerate(["0x1002", "0x8086"]):
        card = root / f"card{index}/device"
        card.mkdir(parents=True)
        (card / "vendor").write_text(vendor)
        (card / "boot_vga").write_text(str(index))
        (card / "gpu_busy_percent").write_text(str(40 + index))
    key, values = nvidia_row("0,55,78,3000,8000,N/A,68.5")
    assert values == (55, 78, 3000, 8000, -1, 68.5)
    assert nvidia_row("No devices were found") is None
    assert nvidia_row("1,NaN,101,N/A,N/A,200,-1")[1] == (-1,) * 6
    nv = {key: (10, values)}
    rows = report(adapters(root), {}, nv, 11, "").split(";")
    assert rows[0].startswith("nvidia:0,55.0,78.0") and len(rows) == 3
    assert report(adapters(root), {}, nv, 11, "card0").startswith("card0 AMD,-1,40,")
    assert report(adapters(root), {}, nv, 14, "").startswith("card1 Intel,-1,41,")
    assert "nvidia" not in report(adapters(root), {}, nv, 14, "")
print("PASS mixed adapter selection and stale NVIDIA readings")

with TemporaryDirectory() as folder:
    root = Path(folder)
    sensor = root / "card2/device/hwmon/hwmon2"
    sensor.mkdir(parents=True)
    (root / "card2/device/vendor").write_text("0x10de")
    (sensor / "power1_input").write_text("25000000")
    assert "card2 NVIDIA" not in report(adapters(root), {}, nv, 11, "")
    assert "card2 NVIDIA,-1,-1,-1,-1,-1,25.0" in report(adapters(root), {}, nv, 14, "")
