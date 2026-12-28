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

    def workspace():
        return values(root, "_NET_CURRENT_DESKTOP", [0])[0]

    def frames(mode="ALL", allowed_titles=(), ignored_titles=()):
        desktop = workspace()
        active = values(root, "_NET_ACTIVE_WINDOW", [0])[0]
        for xid in reversed(values(root, "_NET_CLIENT_LIST_STACKING")):
            window = connection.create_resource_object("window", xid)
            try:
                states = values(window, "_NET_WM_STATE")
                minimized = hidden in states
                if not minimized and window.get_attributes().map_state != X.IsViewable:
                    continue
                pid = values(window, "_NET_WM_PID", [0])[0]
                if pid == os.getppid():
                    continue
                if values(window, "_NET_WM_DESKTOP", [desktop])[0] not in (desktop, 0xffffffff):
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
                maximized = atom("_NET_WM_STATE_MAXIMIZED_VERT") in states and atom("_NET_WM_STATE_MAXIMIZED_HORZ") in states
                flags = int(minimized) + 2 * maximized + 4 * (active == xid)
                if atom("_NET_WM_STATE_FULLSCREEN") in states:
                    flags |= 8
                app = (window.get_wm_class() or ("Window",))[-1] or "Window"
                yield (xid, origin.x-left, origin.y-top, size.width+left+right,
                       size.height+top+bottom, pid or xid, flags, app)
            except (error.BadWindow, error.BadDrawable, ValueError):
                continue

    def act(desktop, frame, op, x, y, width, height):
        from Xlib.protocol import event
        xid = frame[0]
        window = connection.create_resource_object("window", xid)
        def send(name, *args):
            message = event.ClientMessage(window=window, client_type=atom(name),
                                          data=(32, list(args) + [0]*(5-len(args))))
            root.send_event(message, event_mask=X.SubstructureRedirectMask | X.SubstructureNotifyMask)

        try:
            if desktop != workspace() or values(window, "_NET_WM_DESKTOP", [desktop])[0] not in (desktop, 0xffffffff):
                return False
            if (values(window, "_NET_WM_PID", [0])[0] or xid) != frame[5]:
                return False
            if op == "MINIMIZE":
                if frame[6] & 1:
                    return False
                send("WM_CHANGE_STATE", 3)
            elif op == "CLOSE":
                if atom("WM_DELETE_WINDOW") not in (window.get_wm_protocols() or []):
                    return False
                send("_NET_CLOSE_WINDOW", X.CurrentTime, 1)
            elif op == "FOCUS":
                send("_NET_ACTIVE_WINDOW", 2, X.CurrentTime, 0)
            elif op in ("RESTORE", "UNDO", "MAXIMIZE", "MOVE", "PLACE"):
                if op != "MOVE" and frame[6] & 1:
                    window.map()
                if op in ("MAXIMIZE", "RESTORE", "PLACE"):
                    send("_NET_WM_STATE", int(op == "MAXIMIZE"), atom("_NET_WM_STATE_MAXIMIZED_VERT"),
                         atom("_NET_WM_STATE_MAXIMIZED_HORZ"), 1)
                if op in ("MOVE", "PLACE"):
                    screen = root.get_geometry()
                    resize = op == "PLACE"
                    x = max(48 - (width if resize else frame[3]), min(screen.width - 48, x))
                    y = max(0, min(screen.height - 32, y))
                    if resize:
                        left, right, top, bottom = values(window, "_NET_FRAME_EXTENTS", [0]*4)
                        width, height = max(1, width-left-right), max(1, height-top-bottom)
                    send("_NET_MOVERESIZE_WINDOW", 0x1f01 if resize else 0x1301,
                         x & 0xffffffff, y & 0xffffffff, width, height)
            else:
                return False
            connection.flush()
            return True
        except (error.BadWindow, error.BadDrawable):
            return False

    return lambda *filters: (workspace(), list(frames(*filters))), act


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


def shell_desktop():
    from gi.repository import Gio, GLib
    bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)

    def call(method, signature, values):
        return bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                             method, GLib.Variant(signature, values), None,
                             Gio.DBusCallFlags.NONE, 500, None).unpack()

    def read(mode, allowed, ignored):
        desktop, rows = call("Desktop", "(isasas)", (os.getppid(), mode, allowed, ignored))
        try:
            read.layout = call("Layout", "()", ())[0]
        except GLib.Error:
            read.layout = []  # RC4 extension still loaded
        return desktop, [(-wid, *fields) for wid, *fields in rows]

    def act(desktop, frame, op, x, y, width, height):
        return call("Action", "(iiisiiii)", (desktop, -frame[0], frame[5], op, x, y, width, height))[0]

    return read, act


class Plasma:
    """Reply only to KWin on our private connection name. One outstanding request."""
    def __init__(self):
        import json
        import tempfile
        from pathlib import Path
        from gi.repository import Gio, GLib
        self.bus = bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
        self.name = "koaibo-" + str(os.getpid())
        self.pending = None
        self.serial = 0
        self.workspace = None
        self.actions = []
        self.filters = ["NONE", [], []]
        self.frames = []
        self.context = GLib.MainContext.default()
        self.json = json
        self.variant = GLib.Variant
        self.owner = bus.call_sync("org.freedesktop.DBus", "/org/freedesktop/DBus",
            "org.freedesktop.DBus", "GetNameOwner", GLib.Variant("(s)", ("org.kde.KWin",)),
            None, 0, 1500, None).unpack()[0]

        def exchange(connection, sender, path, interface, method, params, invocation):
            if sender != self.owner or self.pending:
                invocation.return_dbus_error("org.koaibo.Denied", "Not the active compositor")
                return
            self.pending = invocation, params.unpack()[0]

        xml = ('<node><interface name="org.koaibo.Plasma"><method name="Exchange">'
               '<arg type="s" direction="in"/><arg type="s" direction="out"/></method></interface></node>')
        info = Gio.DBusNodeInfo.new_for_xml(xml)
        self.registration = bus.register_object("/Koaibo", info.interfaces[0], exchange, None, None)
        try:
            source = Path(__file__).with_name("kwin.js").read_text()
            source = source.replace("__BUS__", bus.get_unique_name()).replace("__PID__", str(os.getppid()))
            with tempfile.NamedTemporaryFile(mode="w", suffix=".js") as script:
                script.write(source)
                script.flush()
                index = self.call("loadScript", "(ss)", (script.name, self.name))[0]
                if index < 0:
                    raise RuntimeError("KWin declined script")
                self.bus.call_sync(self.owner, "/Scripting/Script" + str(index), "org.kde.kwin.Script",
                                   "run", None, None, 0, 1500, None)
                self.wait()
        except Exception:
            self.close()
            raise

    def call(self, method, signature, args):
        return self.bus.call_sync(self.owner, "/Scripting", "org.kde.kwin.Scripting", method,
                                  self.variant(signature, args), None, 0, 1500, None).unpack()

    def wait(self):
        deadline = time.monotonic() + 1.5
        while not self.pending:
            if time.monotonic() >= deadline:
                raise TimeoutError("KWin script timed out")
            if not self.context.iteration(False):
                time.sleep(0.002)

    def read(self, *filters):
        invocation, _ = self.pending
        self.pending = None
        invocation.return_value(self.variant("(s)", (self.json.dumps([filters, self.actions]),)))
        self.actions = []
        self.wait()
        workspace, rows, self.layout = self.json.loads(self.pending[1])
        if workspace != self.workspace:
            self.serial += 1
            self.workspace = workspace
        self.frames = rows
        return self.serial, rows

    def act(self, desktop, frame, op, *coords):
        if desktop != self.serial or frame not in self.frames:
            return False
        self.actions.append([frame[0], frame[5], op, *coords])
        return True

    def close(self):
        self.bus.unregister_object(self.registration)
        try:
            self.call("unloadScript", "(s)", (self.name,))
        except Exception:
            pass


class Actions:
    def __init__(self):
        self.hidden = set()

    def dispatch(self, backend, desktop, frames, commands, act):
        workspace = backend + str(desktop)
        current = {row[0]: row for row in frames}
        self.hidden = {key for key in self.hidden if key[0] != workspace or
                       (key[1] in current and current[key[1]][5] == key[2] and current[key[1]][6] & 1)}
        for command in commands.split(";"):
            if not command:
                continue
            target, wid, owner, op, *coords = command.split(",")
            if target != workspace:
                continue
            if op == "UNDO":
                for key in list(self.hidden):
                    if key[0] == workspace and act(desktop, current[key[1]], op, 0, 0, 0, 0):
                        self.hidden.remove(key)
                continue
            frame = current.get(int(wid))
            if frame is None or frame[5] != int(owner):
                continue
            if act(desktop, frame, op, *map(int, coords)) and op == "MINIMIZE":
                self.hidden.add((workspace, frame[0], frame[5]))


if __name__ == "__main__":
    signal.signal(signal.SIGPIPE, signal.SIG_DFL)
    import atexit
    x11 = None
    plasma = None
    kde = "KDE" in os.getenv("XDG_CURRENT_DESKTOP", "").upper().split(":")
    def cleanup():
        if plasma:
            plasma.close()
    atexit.register(cleanup)
    signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))
    native = None
    retry = 0
    actions = Actions()
    for response in sys.stdin:
        config, _, commands = response.strip().partition("|")
        mode, *encoded = config.split(":")
        filters = [mode, *[base64.b64decode(value).decode().split("/") if value else [] for value in encoded]]
        layout = []
        backend = "x"
        if sys.argv[1] == "wayland" and time.monotonic() >= retry:
            try:
                if kde:
                    plasma = plasma or Plasma()
                    native = (plasma.read, plasma.act)
                else:
                    native = native or shell_desktop()
                desktop, frames = native[0](*filters)
                layout = plasma.layout if kde else native[0].layout
                backend = "k" if kde else "g"
            except Exception:
                if plasma:
                    plasma.close()
                    plasma = None
                native = None
                retry = time.monotonic() + 5
        if backend == "x":
            desktop, frames = 0, []
            if os.getenv("DISPLAY"):
                try:
                    x11 = x11 or x11_reader()
                    desktop, frames = x11[0](*filters)
                except Exception:
                    x11 = None
            if not x11:
                print("x0|", flush=True)
                time.sleep(0.15)
                continue
        try:
            actions.dispatch(backend, desktop, frames, commands, (native if backend != "x" else x11)[1])
        except Exception as error:
            print("Desktop action unavailable:", error, file=sys.stderr)
        rows = [",".join(map(str, row[:-1])) + "," + base64.b64encode(row[-1].encode()).decode()
                for row in frames]
        suffix = "@" + ";".join(",".join(map(str, row)) for row in layout) if layout else ""
        print(backend + str(desktop) + suffix + "|" + ";".join(rows), flush=True)
        time.sleep(0.025 if commands else 0.05)
