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


def position(x, y, above=True):
    bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
    return bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                         "Surface" if above else "SurfaceBelow", GLib.Variant("(iii)", (os.getpid(), x, y)), None,
                         Gio.DBusCallFlags.NONE, 500, None).unpack()[0]


def plasma(window):
    gi.require_version("GtkLayerShell", "0.1")
    from gi.repository import GtkLayerShell as layer
    if not layer.is_supported():
        raise RuntimeError("Wayland layer-shell unavailable")
    layer.init_for_window(window)
    layer.set_namespace(window, "koaibo")
    layer.set_layer(window, layer.Layer.TOP)
    layer.set_exclusive_zone(window, -1)
    for edge in (layer.Edge.LEFT, layer.Edge.TOP):
        layer.set_anchor(window, edge, True)
    display = window.get_display()

    previous = None

    def place(x, y, above):
        nonlocal previous
        width, height = window.get_size()
        # Choose by the sprite centre. Negative margins are valid at monitor seams.
        monitor = display.get_monitor_at_point(x + width // 2, y + height // 2)
        if not monitor:
            return False
        rect = monitor.get_geometry()
        current = (monitor, monitor.get_scale_factor(), above)
        if current != previous:
            layer.set_layer(window, layer.Layer.TOP if above else layer.Layer.BOTTOM)
            layer.set_monitor(window, monitor)
            previous = current
        layer.set_margin(window, layer.Edge.LEFT, x - rect.x)
        layer.set_margin(window, layer.Edge.TOP, y - rect.y)
        return True
    return place


def run(place=position):
    window = Gtk.Window()
    if place is position and "KDE" in os.getenv("XDG_CURRENT_DESKTOP", "").upper():
        place = plasma(window)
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

    overlay = "--overlay" in sys.argv
    origin = [0, 0]
    window.connect("notify::scale-factor", lambda *_: window.queue_draw())
    window.add_events(Gdk.EventMask.BUTTON_PRESS_MASK | Gdk.EventMask.BUTTON_RELEASE_MASK |
                      Gdk.EventMask.POINTER_MOTION_MASK)

    def pointer(widget, event):
        if overlay:
            return False
        kind = {Gdk.EventType.BUTTON_PRESS: 501, Gdk.EventType.BUTTON_RELEASE: 502,
                Gdk.EventType.MOTION_NOTIFY: 503}.get(event.type)
        if kind is None:
            return False
        button = 0 if kind == 503 else event.button
        if button > 3:
            return False
        x, y = int(event.x), int(event.y)
        state = int(event.state)
        print("P", kind, button, state, x, y, x + origin[0], y + origin[1], flush=True)
        return True

    for signal in ("button-press-event", "button-release-event", "motion-notify-event"):
        window.connect(signal, pointer)

    def draw(widget, cr):
        cr.set_operator(cairo.OPERATOR_SOURCE)
        if pixels:
            cr.set_source_surface(pixels)
            cr.get_source().set_extend(cairo.EXTEND_PAD)
            cr.get_source().set_filter(cairo.FILTER_BILINEAR)
            cr.rectangle(0, 0, pixels.get_width(), pixels.get_height())
            cr.clip()
            cr.paint()
        return True

    window.connect("draw", draw)

    def present(x, y, width, height, data, above):
        nonlocal pixels
        if data:
            pixels = cairo.ImageSurface.create_for_data(data, cairo.FORMAT_ARGB32, width, height)
            window.resize(width, height)
            window.show()
            region = cairo.Region() if overlay else Gdk.cairo_region_create_from_surface(pixels)
            window.get_window().input_shape_combine_region(region, 0, 0)
            window.queue_draw()
        if not pixels:
            Gtk.main_quit()
            return False
        def settle():
            try:
                if place(x, y, above):
                    origin[:] = x, y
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
                header = sys.stdin.buffer.read(16)
                if len(header) != 16:
                    break
                x, y, w, h = struct.unpack(">iiii", header)
                above = w >= 0
                if not above:
                    w = -w - 1
                if not (0 <= w <= 8192 and 0 <= h <= 8192 and w*h <= 16777216):
                    break
                data = bytearray(sys.stdin.buffer.read(w*h*4))
                if len(data) != w*h*4:
                    break
                ready.clear()
                GLib.idle_add(present, x, y, w, h, data, above)
                if not ready.wait(2):
                    break
        finally:
            GLib.idle_add(Gtk.main_quit)

    threading.Thread(target=read, daemon=True).start()
    Gtk.main()


if __name__ == "__main__":
    run()
