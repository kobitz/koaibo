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
