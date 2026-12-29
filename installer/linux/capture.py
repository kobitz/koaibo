"""Monitor-only ScreenCast portal. No restore token, disk frames or unattended fallback."""
import os
import struct
import sys
import uuid
import gi
gi.require_version("Gst", "1.0")
from gi.repository import Gio, GLib, Gst

BUS = "org.freedesktop.portal.Desktop"
PATH = "/org/freedesktop/portal/desktop"
API = "org.freedesktop.portal.ScreenCast"


def request(bus, method, signature, args, options):
    token = "koaibo_" + uuid.uuid4().hex
    owner = bus.get_unique_name()[1:].replace(".", "_")
    path = f"{PATH}/request/{owner}/{token}"
    options["handle_token"] = GLib.Variant("s", token)
    loop = GLib.MainLoop()
    result = []

    def response(connection, sender, obj, interface, signal, data):
        result.extend(data.unpack())
        loop.quit()

    sub = bus.signal_subscribe(BUS, "org.freedesktop.portal.Request", "Response", path,
                               None, Gio.DBusSignalFlags.NONE, response)
    try:
        bus.call_sync(BUS, PATH, API, method, GLib.Variant(signature, (*args, options)),
                      None, Gio.DBusCallFlags.NONE, 5000, None)
        loop.run()
    finally:
        bus.signal_unsubscribe(sub)
    if result[0] != 0:
        raise PermissionError("Screen sharing cancelled")
    return result[1]


def authorize(bus):
    session = request(bus, "CreateSession", "(a{sv})", (), {
        "session_handle_token": GLib.Variant("s", "koaibo_" + uuid.uuid4().hex)})["session_handle"]
    request(bus, "SelectSources", "(oa{sv})", (session,), {
        "types": GLib.Variant("u", 1), "multiple": GLib.Variant("b", True)})
    streams = request(bus, "Start", "(osa{sv})", (session, ""), {})["streams"]
    return session, streams


def choose(streams, bounds, count):
    # Portal positions and sizes are compositor logical coordinates, not pixel dimensions.
    matches = [node for node, info in streams if tuple(info.get("position", ())) == bounds[:2]
               and tuple(info.get("size", bounds[2:])) == bounds[2:]]
    if len(matches) == 1:
        return matches[0]
    if count == 1 and len(streams) == 1 and "position" not in streams[0][1]:
        return streams[0][0]
    return None


def remote(bus, session):
    result, fds = bus.call_with_unix_fd_list_sync(BUS, PATH, API, "OpenPipeWireRemote",
        GLib.Variant("(oa{sv})", (session, {})), GLib.VariantType.new("(h)"),
        Gio.DBusCallFlags.NONE, 5000, None, None)
    return fds.get(result.unpack()[0])


class Stream:
    def __init__(self, source, width, height):
        width = max(2, min(width, 768))
        height = max(2, min(height, 1536))
        self.pipe = Gst.parse_launch(
            f"{source} ! queue max-size-buffers=1 leaky=downstream ! videorate drop-only=true max-rate=12 "
            f"! videoconvert ! videoscale ! video/x-raw,format=RGB,width={width},height={height},pixel-aspect-ratio=1/1 "
            "! pngenc compression-level=1 ! appsink name=frames sync=false max-buffers=1 drop=true")
        self.sink = self.pipe.get_by_name("frames")
        self.pipe.set_state(Gst.State.PLAYING)
        self.started = False

    def frame(self):
        if self.pipe.get_bus().pop_filtered(Gst.MessageType.ERROR | Gst.MessageType.EOS):
            raise RuntimeError("Screen sharing stopped")
        sample = self.sink.emit("try-pull-sample", Gst.SECOND // 4 if self.started else 3 * Gst.SECOND)
        if sample is None:
            # An idle compositor may stop emitting video. Keep authorization but
            # never replay a stale screenshot or substitute a different monitor.
            return b""
        self.started = True
        buf = sample.get_buffer()
        return buf.extract_dup(0, buf.get_size())

    def close(self):
        self.pipe.set_state(Gst.State.NULL)


def serve(bus, session, streams):
    active = {}
    try:
        for line in sys.stdin:
            x, y, w, h, count = map(int, line.split())
            node = choose(streams, (x, y, w, h), count)
            data = b""
            if node is not None:
                if node not in active:
                    fd = remote(bus, session)
                    active[node] = Stream(f"pipewiresrc fd={fd} path={int(node)} do-timestamp=true",
                                          w, round(h * min(w, 768) / w))
                data = active[node].frame()
            sys.stdout.buffer.write(struct.pack(">I", len(data)) + data)
            sys.stdout.buffer.flush()
    finally:
        for stream in active.values():
            stream.close()


if __name__ == "__main__":
    Gst.init(None)
    bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
    serve(bus, *authorize(bus))
