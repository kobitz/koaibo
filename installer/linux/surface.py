"""Wayland-only GTK surface. One bounded frame in flight per mascot."""
import os
import struct
import sys
import threading
os.environ["GDK_BACKEND"] = "wayland"
import cairo
import gi
gi.require_version("Gtk", "3.0")
from gi.repository import Gtk, GLib, Gio, Gdk


def position(x, y):
    bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
    return bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                         "Surface", GLib.Variant("(iii)", (os.getpid(), x, y)), None,
                         Gio.DBusCallFlags.NONE, 500, None).unpack()[0]


def run(place=position):
    window = Gtk.Window()
    window.set_title("Koaibo Wayland Surface")
    window.set_visual(window.get_screen().get_rgba_visual())
    window.set_app_paintable(True)
    window.set_accept_focus(False)
    window.set_focus_on_map(False)
    window.set_decorated(False)
    window.set_skip_taskbar_hint(True)
    window.set_skip_pager_hint(True)
    window.connect("destroy", lambda *_: Gtk.main_quit())
    pixels = None
    ready = threading.Event()

    def draw(widget, cr):
        cr.set_operator(cairo.OPERATOR_SOURCE)
        if pixels:
            cr.set_source_surface(pixels)
            cr.paint()
        return True

    window.connect("draw", draw)

    def present(x, y, width, height, data):
        nonlocal pixels
        if data:
            pixels = cairo.ImageSurface.create_for_data(data, cairo.FORMAT_ARGB32, width, height)
            window.resize(width, height)
            window.show()
            window.get_window().set_pass_through(True)
            window.queue_draw()
        if not pixels:
            Gtk.main_quit()
            return False
        def settle():
            try:
                if place(x, y):
                    print("1", flush=True)
                    ready.set()
                    return False
            except Exception:
                Gtk.main_quit()
                return False
            return True
        if not window.get_mapped() or settle():
            GLib.timeout_add(25, settle)
        return False

    def read():
        try:
            while True:
                x, y, w, h = struct.unpack(">iiii", sys.stdin.buffer.read(16))
                if not (0 <= w <= 4096 and 0 <= h <= 4096):
                    break
                data = bytearray(sys.stdin.buffer.read(w*h*4))
                if len(data) != w*h*4:
                    break
                ready.clear()
                GLib.idle_add(present, x, y, w, h, data)
                if not ready.wait(2):
                    break
        finally:
            GLib.idle_add(Gtk.main_quit)

    threading.Thread(target=read, daemon=True).start()
    Gtk.main()


if __name__ == "__main__":
    run()
