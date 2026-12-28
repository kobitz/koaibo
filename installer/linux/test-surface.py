"""Use a real Wayland client and substitute only GNOME positioning on Weston."""
import struct
import subprocess
import sys

with subprocess.Popen([sys.executable, "-c", "import surface; surface.run(lambda x,y: x == -10 and y == 20)"],
                      stdin=subprocess.PIPE, stdout=subprocess.PIPE) as child:
    for size in (64, 0, 96):
        child.stdin.write(struct.pack(">iiii", -10, 20, size, size) + b"\xff" * (size * size * 4))
        child.stdin.flush()
        assert child.stdout.readline() == b"1\n"
    child.stdin.close()
    assert child.wait(timeout=4) == 0
