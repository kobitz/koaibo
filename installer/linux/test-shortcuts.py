"""Exercise the portal handshake and fallback on a private D-Bus session."""
from pathlib import Path
import subprocess
import sys
import os
from gi.repository import Gio, GLib
from shortcuts import API, BUS, PATH, trigger

assert trigger("ctrl+shift+j") == "CTRL+SHIFT+j"
assert trigger("meta+enter") == "LOGO+Return"
assert trigger("mouse1") is None
assert trigger("alt+F12".lower()) == "ALT+F12"

xml = f"""<node><interface name="{API}">
<method name="CreateSession"><arg type="a{{sv}}" direction="in"/><arg type="o" direction="out"/></method>
<method name="ListShortcuts"><arg type="o" direction="in"/><arg type="a{{sv}}" direction="in"/><arg type="o" direction="out"/></method>
<method name="BindShortcuts"><arg type="o" direction="in"/><arg type="a(sa{{sv}})" direction="in"/>
<arg type="s" direction="in"/><arg type="a{{sv}}" direction="in"/><arg type="o" direction="out"/></method>
</interface></node>"""
session = "/org/freedesktop/portal/desktop/session/test/one"
bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
loop = GLib.MainLoop()
events = []


def request(connection, sender, path, interface, method, args, invocation):
    values = args.unpack()
    owner = sender[1:].replace(".", "_")
    response = f"{PATH}/request/{owner}/{values[-1]['handle_token']}"
    result = {}
    if method == "CreateSession":
        result["session_handle"] = GLib.Variant("s", session)
    if method == "ListShortcuts":
        result["shortcuts"] = GLib.Variant("a(sa{sv})", [])
    invocation.return_value(GLib.Variant("(o)", (response,)))
    bus.emit_signal(sender, response, "org.freedesktop.portal.Request", "Response",
                    GLib.Variant("(ua{sv})", (0, result)))
    if method == "BindShortcuts":
        identifier, props = values[1][0]
        assert props["preferred_trigger"] == "CTRL+F8"
        for signal in ("Activated", "Activated", "Deactivated"):
            bus.emit_signal(sender, PATH, API, signal,
                            GLib.Variant("(osta{sv})", (session, identifier, 1, {})))


def output(stream, condition):
    event = os.read(child.stdout.fileno(), 4096).decode().strip()
    if not event:
        loop.quit()
        return False
    events.extend(event.splitlines())
    if len(events) == 2:
        subprocess.Popen([sys.executable, str(script), "ctrl+f8"])
    if len(events) == 4:
        loop.quit()
    return True


script = Path(__file__).with_name("shortcuts.py")
info = Gio.DBusNodeInfo.new_for_xml(xml)
bus.register_object(PATH, info.interfaces[0], request, None, None)
bus.call_sync("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus",
              "RequestName", GLib.Variant("(su)", (BUS, 0)), None, Gio.DBusCallFlags.NONE, 3000, None)
with subprocess.Popen([sys.executable, str(script)], stdin=subprocess.PIPE,
                      stdout=subprocess.PIPE, text=True) as child:
    try:
        child.stdin.write("ctrl+f8\n")
        child.stdin.flush()
        GLib.io_add_watch(child.stdout, GLib.PRIORITY_DEFAULT, GLib.IO_IN | GLib.IO_HUP, output)
        GLib.timeout_add_seconds(8, loop.quit)
        loop.run()
        assert events == ["+ctrl+f8", "-ctrl+f8"] * 2, events
        print("PASS portal registration, repeat suppression, release and GNOME shortcut command")
    finally:
        child.terminate()
