"""Publish visible app frames front to back, without titles or window contents."""
import os
import signal
import sys
import time


def x11_reader():
    from Xlib import X, display, error

    connection = display.Display()
    root = connection.screen().root
    atoms = {}

    def atom(name):
        if name not in atoms:
            atoms[name] = connection.intern_atom(name)
        return atoms[name]

    def values(window, name, default=()):
        prop = window.get_full_property(atom(name), X.AnyPropertyType)
        return prop.value if prop is not None and len(prop.value) else default

    allowed = {atom("_NET_WM_WINDOW_TYPE_NORMAL"), atom("_NET_WM_WINDOW_TYPE_DIALOG")}
    hidden = atom("_NET_WM_STATE_HIDDEN")

    def frames():
        desktop = values(root, "_NET_CURRENT_DESKTOP", [0])[0]
        for xid in reversed(values(root, "_NET_CLIENT_LIST_STACKING")):
            window = connection.create_resource_object("window", xid)
            try:
                if window.get_attributes().map_state != X.IsViewable:
                    continue
                if values(window, "_NET_WM_PID", [0])[0] == os.getppid():
                    continue
                if values(window, "_NET_WM_DESKTOP", [desktop])[0] not in (desktop, 0xffffffff):
                    continue
                if hidden in values(window, "_NET_WM_STATE"):
                    continue
                types = values(window, "_NET_WM_WINDOW_TYPE")
                if len(types) and types[0] not in allowed:
                    continue
                size = window.get_geometry()
                origin = root.translate_coords(window, 0, 0)
                left, right, top, bottom = values(window, "_NET_FRAME_EXTENTS", [0]*4)
                yield (xid, origin.x-left, origin.y-top, size.width+left+right, size.height+top+bottom)
            except (error.BadWindow, error.BadDrawable, ValueError):
                continue

    return frames


def gnome_reader():
    from gi.repository import Gio, GLib

    bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)

    def frames():
        result = bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                               "Frames", GLib.Variant("(i)", (os.getppid(),)),
                               GLib.VariantType.new("(a(iiiii))"), Gio.DBusCallFlags.NONE, 500, None)
        return result.unpack()[0]

    return frames


if __name__ == "__main__":
    # Exit when the JVM closes the snapshot pipe during shutdown.
    signal.signal(signal.SIGPIPE, signal.SIG_DFL)
    reader = x11_reader()
    native = None
    retry = 0
    while True:
        frames = None
        if sys.argv[1] == "wayland" and time.monotonic() >= retry:
            try:
                native = native or gnome_reader()
                frames = native()
            except Exception:
                retry = time.monotonic() + 5
        if frames is None:
            frames = reader()
        print(";".join(",".join(map(str, frame)) for frame in frames), flush=True)
        time.sleep(0.05)
