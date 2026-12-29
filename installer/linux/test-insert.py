import gi
import os
import subprocess
import sys
gi.require_version("Gtk", "3.0")
from gi.repository import Gtk, GLib

window = Gtk.Window()
entry = Gtk.Entry()
window.add(entry)
window.show_all()
window.present()
entry.grab_focus()


def check():
    if result.poll() is None:
        return True
    if entry.get_visibility():
        assert result.returncode == 0 and entry.get_text() == "hello π", (result.returncode, entry.get_text())
        entry.set_text("")
        entry.set_visibility(False)
        GLib.timeout_add(600, attempt)
    else:
        assert result.returncode == 1 and entry.get_text() == ""
        Gtk.main_quit()
    return False


def attempt():
    global result
    result = subprocess.Popen([sys.executable, "-I", "insert.py", str(os.getpid())], stdin=subprocess.PIPE)
    result.stdin.write("hello π".encode())
    result.stdin.close()
    GLib.timeout_add(100, check)
    return False


GLib.timeout_add(1200, attempt)
Gtk.main()
