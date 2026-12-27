"""Request only configured shortcuts through the desktop portal."""
import hashlib
import re
import sys
import uuid
from gi.repository import Gio, GLib

BUS = "org.freedesktop.portal.Desktop"
PATH = "/org/freedesktop/portal/desktop"
API = "org.freedesktop.portal.GlobalShortcuts"
LOCAL = "io.github.kobitz.Koaibo.Shortcuts"
OBJECT = "/io/github/kobitz/Koaibo/Shortcuts"
MODS = {"ctrl": "CTRL", "shift": "SHIFT", "alt": "ALT", "meta": "LOGO"}
KEYS = {"enter": "Return", "escape": "Escape", "space": "space", "tab": "Tab",
        "backspace": "BackSpace", "pageup": "Page_Up", "pagedown": "Page_Down",
        "left": "Left", "right": "Right", "up": "Up", "down": "Down",
        "home": "Home", "end": "End", "delete": "Delete", "insert": "Insert"}


def trigger(combo):
    *mods, key = combo.split("+")
    if any(m not in MODS for m in mods):
        return None
    if re.fullmatch(r"f([1-9]|1[0-9]|2[0-4])", key):
        key = key.upper()
    elif not re.fullmatch("[a-z0-9]", key):
        key = KEYS.get(key)
    return "+".join([MODS[m] for m in mods] + [key]) if key else None


class Shortcuts:
    def __init__(self, bus, combos):
        self.bus = bus
        self.session = None
        self.keys = {"koaibo_" + hashlib.sha256(c.encode()).hexdigest()[:24]: c
                     for c in combos if trigger(c)}
        self.held = set()
        self.subscription = None

    def emit(self, combo, pressed):
        if pressed == (combo in self.held):
            return
        if pressed:
            self.held.add(combo)
        else:
            self.held.remove(combo)
        print(("+" if pressed else "-") + combo, flush=True)

    def shortcut(self, bus, sender, path, interface, signal, parameters):
        if signal not in ("Activated", "Deactivated"):
            return
        session, identifier, *_ = parameters.unpack()
        if session == self.session and identifier in self.keys:
            self.emit(self.keys[identifier], signal == "Activated")

    def reset(self, *_):
        self.session = None
        for combo in list(self.held):
            self.emit(combo, False)

    def request(self, method, signature, arguments, callback):
        token = "koaibo_" + uuid.uuid4().hex
        owner = self.bus.get_unique_name()[1:].replace(".", "_")
        path = f"{PATH}/request/{owner}/{token}"

        def response(bus, sender, obj, interface, signal, parameters):
            bus.signal_unsubscribe(subscription)
            code, results = parameters.unpack()
            if code == 0:
                callback(results)
            else:
                print("Koaibo shortcut request was declined or cancelled.", file=sys.stderr)

        subscription = self.bus.signal_subscribe(BUS, "org.freedesktop.portal.Request",
            "Response", path, None, Gio.DBusSignalFlags.NONE, response)
        options = {"handle_token": GLib.Variant("s", token)}
        if method == "CreateSession":
            options["session_handle_token"] = GLib.Variant("s", token)
        try:
            self.bus.call_sync(BUS, PATH, API, method, GLib.Variant(signature, (*arguments, options)),
                               None, Gio.DBusCallFlags.NONE, 5000, None)
        except GLib.Error as error:
            self.bus.signal_unsubscribe(subscription)
            print(f"Global shortcuts portal unavailable: {error.message}", file=sys.stderr)

    def created(self, result):
        self.session = result["session_handle"]
        self.bus.signal_subscribe(BUS, "org.freedesktop.portal.Session", "Closed",
                                  self.session, None, Gio.DBusSignalFlags.NONE, self.reset)
        self.request("ListShortcuts", "(oa{sv})", (self.session,), self.listed)

    def listed(self, result):
        existing = {key for key, props in result.get("shortcuts", [])}
        if existing == self.keys.keys():
            return
        bindings = [(key, {"description": GLib.Variant("s", "Koaibo " + combo),
                           "preferred_trigger": GLib.Variant("s", trigger(combo))})
                    for key, combo in self.keys.items()]
        self.request("BindShortcuts", "(oa(sa{sv})sa{sv})", (self.session, bindings, ""), lambda _: None)

    def start(self):
        if not self.keys:
            return
        self.subscription = self.bus.signal_subscribe(BUS, API, None, PATH, None,
                                                       Gio.DBusSignalFlags.NONE, self.shortcut)
        self.request("CreateSession", "(a{sv})", (), self.created)

    def tap(self, bus, sender, path, interface, method, params, invocation):
        combo = params.unpack()[0]
        if combo not in self.keys.values():
            invocation.return_dbus_error(LOCAL + ".Unknown", "No matching configured shortcut")
            return
        if combo not in self.held:
            self.emit(combo, True)
            GLib.timeout_add(150, lambda: self.emit(combo, False))
        invocation.return_value(None)


def gestures(bus, shortcuts, configured):
    # Only poll when a matching binding exists. Release held actions on extension loss.
    try:
        result = bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                               "Gestures", None, GLib.VariantType.new("(as)"),
                               Gio.DBusCallFlags.NONE, 250, None)
        active = set(result.unpack()[0])
        delay = 32
    except GLib.Error:
        active = set()
        delay = 3000
    for combo in configured:
        shortcuts.emit(combo, combo in active)
    GLib.timeout_add(delay, gestures, bus, shortcuts, configured)
    return False


def main():
    bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
    if len(sys.argv) == 2:
        bus.call_sync(LOCAL, OBJECT, LOCAL, "Tap", GLib.Variant("(s)", (sys.argv[1].lower(),)),
                      None, Gio.DBusCallFlags.NONE, 3000, None)
        return
    combos = sys.stdin.readline().strip().split(",")
    shortcuts = Shortcuts(bus, combos)
    extra = {combo for combo in combos if re.fullmatch(
        r"(?:(?:ctrl|alt|meta|shift)\+)*(?:mouse[123]|ctrl|shift|alt|meta)", combo)}
    if extra:
        gestures(bus, shortcuts, extra)
    if not shortcuts.keys and not extra:
        return
    xml = f'<node><interface name="{LOCAL}"><method name="Tap"><arg type="s" direction="in"/></method></interface></node>'
    info = Gio.DBusNodeInfo.new_for_xml(xml)
    bus.register_object(OBJECT, info.interfaces[0], shortcuts.tap, None, None)
    Gio.bus_own_name_on_connection(bus, LOCAL, Gio.BusNameOwnerFlags.NONE, None, None)
    loop = GLib.MainLoop()
    GLib.io_add_watch(sys.stdin, GLib.PRIORITY_DEFAULT, GLib.IO_HUP | GLib.IO_ERR, lambda *_: loop.quit())
    shortcuts.start()
    loop.run()


if __name__ == "__main__":
    main()
