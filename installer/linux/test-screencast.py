"""Exercise real portal client signatures on a private session bus."""
import os
import subprocess
import sys
import time
from capture import API, BUS, PATH, Gio, GLib, authorize, choose, remote

bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
if len(sys.argv) == 2:
    try:
        session, streams = authorize(bus)
    except PermissionError:
        assert sys.argv[1] == "cancel"
    else:
        assert sys.argv[1] == "allow"
        assert choose(streams, (-800, 0, 800, 600), 2) == 8
        fd = remote(bus, session)
        assert os.read(fd, 4) == b"test"
        os.close(fd)
    sys.exit(0)

xml = f"""<node><interface name="{API}">
<method name="CreateSession"><arg type="a{{sv}}" direction="in"/><arg type="o" direction="out"/></method>
<method name="SelectSources"><arg type="o" direction="in"/><arg type="a{{sv}}" direction="in"/><arg type="o" direction="out"/></method>
<method name="Start"><arg type="o" direction="in"/><arg type="s" direction="in"/><arg type="a{{sv}}" direction="in"/><arg type="o" direction="out"/></method>
<method name="OpenPipeWireRemote"><arg type="o" direction="in"/><arg type="a{{sv}}" direction="in"/><arg type="h" direction="out"/></method>
</interface></node>"""


def request(connection, sender, path, interface, method, args, invocation):
    options = args.unpack()[-1]
    if method == "OpenPipeWireRemote":
        assert mode == "allow"
        rx, tx = os.pipe()
        os.write(tx, b"test")
        os.close(tx)
        fds = Gio.UnixFDList.new()
        handle = fds.append(rx)
        os.close(rx)
        invocation.return_value_with_unix_fd_list(GLib.Variant("(h)", (handle,)), fds)
        return
    owner = sender[1:].replace(".", "_")
    response = f"{PATH}/request/{owner}/{options['handle_token']}"
    result = {}
    code = 0
    if method == "CreateSession":
        result["session_handle"] = GLib.Variant("s", "/session/test")
    elif method == "SelectSources":
        assert options["types"] == 1 and options["multiple"]
    elif mode == "cancel":
        code = 1
    else:
        result["streams"] = GLib.Variant("a(ua{sv})", [(8, {
            "position": GLib.Variant("(ii)", (-800, 0)), "size": GLib.Variant("(ii)", (800, 600))})])
    invocation.return_value(GLib.Variant("(o)", (response,)))
    bus.emit_signal(sender, response, "org.freedesktop.portal.Request", "Response",
                    GLib.Variant("(ua{sv})", (code, result)))


info = Gio.DBusNodeInfo.new_for_xml(xml)
bus.register_object(PATH, info.interfaces[0], request, None, None)
answer = bus.call_sync("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus",
                       "RequestName", GLib.Variant("(su)", (BUS, 4)), None, 0, 3000, None)
assert answer.unpack()[0] == 1
for mode in ("cancel", "allow"):
    child = subprocess.Popen([sys.executable, __file__, mode])
    while child.poll() is None:
        if not GLib.MainContext.default().iteration(False):
            time.sleep(.005)
    assert child.returncode == 0
print("PASS ScreenCast cancellation, monitor selection and descriptor transfer")
