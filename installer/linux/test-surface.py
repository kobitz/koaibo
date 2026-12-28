"""Use a real Wayland client and substitute only GNOME positioning on Weston."""
import struct
import subprocess
import sys
import os

script = "import surface; surface.run(lambda x,y: x == -10 and y == 20)"
if os.getenv("XDG_CURRENT_DESKTOP") == "KDE":
    script = "import surface; surface.run()"
with subprocess.Popen([sys.executable, "-c", script],
                      stdin=subprocess.PIPE, stdout=subprocess.PIPE) as child:
    for size in (64, 0, 96):
        child.stdin.write(struct.pack(">iiii", -10, 20, size, size) + b"\xff" * (size * size * 4))
        child.stdin.flush()
        line = child.stdout.readline()
        while line.startswith(b"P "):
            line = child.stdout.readline()
        assert line == b"1\n", line
    child.stdin.close()
    assert child.wait(timeout=4) == 0
