"""Use a real Wayland client and substitute only GNOME positioning on Weston."""
import struct
import subprocess
import sys
import os

script = "import surface; surface.run(lambda x,y,above: x == -10 and y == 20)"
if os.getenv("XDG_CURRENT_DESKTOP") == "KDE":
    script = "import surface; surface.run()"
with subprocess.Popen([sys.executable, "-c", script],
                      stdin=subprocess.PIPE, stdout=subprocess.PIPE) as child:
    across = os.getenv("KOAIBO_TEST_MIXED") == "1"
    for size, above, pos in ((64, True, -10), (0, False, 1270), (96, False, 1400), (48, True, 100)):
        child.stdin.write(struct.pack(">iiii", pos if across else -10, 20, size if above else -size-1, size) + b"\xff" * (size * size * 4))
        child.stdin.flush()
        line = child.stdout.readline()
        while line.startswith(b"P "):
            line = child.stdout.readline()
        assert line == b"1\n", line
    child.stdin.close()
    assert child.wait(timeout=4) == 0
