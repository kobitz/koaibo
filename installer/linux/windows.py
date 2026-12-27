"""Publish visible app frames front to back, without titles or window contents."""
import base64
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

    def frames(mode="ALL", allowed_titles=(), ignored_titles=()):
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
                if mode == "NONE":
                    continue
                if mode == "LISTED" or ignored_titles:
                    raw = values(window, "_NET_WM_NAME")
                    title = bytes(raw).decode("utf8", "replace") if len(raw) else window.get_wm_name() or ""
                    if any(fragment in title for fragment in ignored_titles):
                        continue
                    if mode == "LISTED" and not any(fragment in title for fragment in allowed_titles):
                        continue
                size = window.get_geometry()
                origin = root.translate_coords(window, 0, 0)
                left, right, top, bottom = values(window, "_NET_FRAME_EXTENTS", [0]*4)
                yield (xid, origin.x-left, origin.y-top, size.width+left+right, size.height+top+bottom)
            except (error.BadWindow, error.BadDrawable, ValueError):
                continue

    def move(xid, x, y):
        from Xlib.protocol import event
        window = connection.create_resource_object("window", xid)
        message = event.ClientMessage(window=window, client_type=atom("_NET_MOVERESIZE_WINDOW"),
                                      data=(32, [0x1301, x & 0xffffffff, y & 0xffffffff, 0, 0]))
        root.send_event(message, event_mask=X.SubstructureRedirectMask | X.SubstructureNotifyMask)
        connection.flush()

    def screen_size():
        geometry = root.get_geometry()
        return geometry.width, geometry.height

    return frames, move, screen_size


def gnome_reader():
    from gi.repository import Gio, GLib

    bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)

    def frames(mode="ALL", allowed_titles=(), ignored_titles=()):
        result = bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                               "Frames", GLib.Variant("(isasas)", (os.getppid(), mode, allowed_titles, ignored_titles)),
                               GLib.VariantType.new("(a(iiiii))"), Gio.DBusCallFlags.NONE, 500, None)
        return result.unpack()[0]

    def move(identifier, x, y):
        bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                      "Move", GLib.Variant("(iii)", (identifier, x, y)), None,
                      Gio.DBusCallFlags.NONE, 500, None)

    return frames, move


if __name__ == "__main__":
    # Exit when the JVM closes the snapshot pipe during shutdown.
    signal.signal(signal.SIGPIPE, signal.SIG_DFL)
    reader, xmove, connection_size = x11_reader()
    native = None
    retry = 0
    response = sys.stdin.readline()
    while response:
        config = response.partition("|")[0]
        mode, *encoded = config.split(":")
        filters = [mode, *[base64.b64decode(value).decode().split("/") if value else [] for value in encoded]]
        frames = None
        if sys.argv[1] == "wayland" and time.monotonic() >= retry:
            try:
                native = native or gnome_reader()
                # Separate GNOME identifiers from XIDs when the extension changes state.
                frames = [(-identifier, *rect) for identifier, *rect in native[0](*filters)]
            except Exception:
                retry = time.monotonic() + 5
        if frames is None:
            frames = list(reader(*filters))
        print(";".join(",".join(map(str, frame)) for frame in frames), flush=True)
        response = sys.stdin.readline()
        if not response:
            break
        visible = {frame[0] for frame in frames}
        commands = response.strip().partition("|")[2]
        for command in commands.split(";"):
            if not command:
                continue
            identifier, x, y = map(int, command.split(","))
            if identifier not in visible:
                continue
            if identifier < 0:
                try:
                    native[1](-identifier, x, y)
                except Exception:
                    retry = time.monotonic() + 5
            else:
                frame = next(f for f in frames if f[0] == identifier)
                screen = connection_size()
                xmove(identifier, max(48 - frame[3], min(screen[0] - 48, x)),
                      max(0, min(screen[1] - 32, y)))
        time.sleep(0.025 if commands else 0.05)
