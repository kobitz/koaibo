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


def create_surface(place, key, overlay):
    shared = key != 0
    def emit(*args):
        print(*((key,) if shared else ()), *args, flush=True)

    window = Gtk.Window()
    if place is position and "KDE" in os.getenv("XDG_CURRENT_DESKTOP", "").upper():
        place = plasma(window)
    elif shared and place is position:
        bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
        def place(x, y, above):
            return bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                                 "PlaceSurface", GLib.Variant("(iiiib)", (os.getpid(), key, x, y, above)),
                                 None, Gio.DBusCallFlags.NONE, 500, None).unpack()[0]
    title = "Koaibo Wayland Surface"
    window.set_title(f"{title} {key}" if shared else title)
    window.set_visual(window.get_screen().get_rgba_visual())
    window.set_app_paintable(True)
    window.set_accept_focus(False)
    window.set_focus_on_map(False)
    window.set_decorated(False)
    window.set_skip_taskbar_hint(True)
    window.set_skip_pager_hint(True)
    closed = False
    pixels = None
    origin = [0, 0]
    requested_size = None
    input_mask = None

    def destroy(*_):
        nonlocal closed, pixels, input_mask
        closed = True
        pixels = None
        input_mask = None
    window.connect("destroy", destroy)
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
        emit("P", kind, button, state, x, y, x + origin[0], y + origin[1])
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
        nonlocal pixels, requested_size, input_mask
        if data:
            pixels = cairo.ImageSurface.create_for_data(data, cairo.FORMAT_ARGB32, width, height)
            size = (width, height)
            if size != requested_size:
                window.resize(width, height)
                requested_size = size
            window.show()
            if overlay:
                if input_mask is not False:
                    window.get_window().input_shape_combine_region(cairo.Region(), 0, 0)
                    input_mask = False
            else:
                # Input shape depends on opaque pixels, not their color or alpha level.
                mask = (size, bytes(1 if alpha else 0 for alpha in memoryview(data)[3::4]))
                if mask != input_mask:
                    region = Gdk.cairo_region_create_from_surface(pixels)
                    window.get_window().input_shape_combine_region(region, 0, 0)
                    input_mask = mask
            window.queue_draw()
        attempts = 0
        def settle():
            nonlocal attempts
            if closed:
                return False
            attempts += 1
            try:
                if window.get_mapped() and place(x, y, above):
                    origin[:] = x, y
                    emit("1")
                    return False
            except GLib.Error:
                attempts = 80
            if attempts >= 80:
                emit("0")
                return False
            return True
        if settle():
            GLib.timeout_add(25, settle)
        return False

    return present, window.destroy


def supports_pool():
    if "KDE" in os.getenv("XDG_CURRENT_DESKTOP", "").upper():
        return True
    # An older GNOME extension can only distinguish surfaces by process ID.
    try:
        bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
        xml, = bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows",
                             "org.freedesktop.DBus.Introspectable", "Introspect",
                             None, None, Gio.DBusCallFlags.NONE, 1500, None).unpack()
        return "PlaceSurface" in xml
    except GLib.Error:
        return False


def run(place=position):
    pooled = os.getenv("KOAIBO_SURFACE_POOL") == "1"
    if pooled:
        if not supports_pool():
            print("legacy", flush=True)
            return
        print("shared", flush=True)
    surfaces = {}

    def dispatch(key, x, y, width, height, data, above):
        if height == -1:
            entry = surfaces.pop(key, None)
            if entry:
                entry[1]()
            return False
        if key not in surfaces:
            if not data:
                print(key, "0", flush=True)
                return False
            surfaces[key] = create_surface(place, key, key < 0 or "--overlay" in sys.argv)
        return surfaces[key][0](x, y, width, height, data, above)

    def read():
        header = struct.Struct(">iiiii" if pooled else ">iiii")
        try:
            while True:
                raw = sys.stdin.buffer.read(header.size)
                if len(raw) != header.size:
                    break
                *keys, x, y, w, h = header.unpack(raw)
                key = keys[0] if pooled else 0
                if pooled and h == -1:
                    GLib.idle_add(dispatch, key, x, y, 0, -1, None, True)
                    continue
                above = w >= 0
                if not above:
                    w = -w - 1
                if not (0 <= w <= 8192 and 0 <= h <= 8192 and w*h <= 16777216):
                    break
                data = bytearray(sys.stdin.buffer.read(w*h*4))
                if len(data) != w*h*4:
                    break
                GLib.idle_add(dispatch, key, x, y, w, h, data, above)
        finally:
            GLib.idle_add(Gtk.main_quit)

    threading.Thread(target=read, daemon=True).start()
    Gtk.main()


if __name__ == "__main__":
    run()
