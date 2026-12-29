"""Private synthetic screen only. No connection to the desktop portal."""
from capture import Gst, Stream, choose
import gi
gi.require_version("GdkPixbuf", "2.0")
from gi.repository import GdkPixbuf

streams = [(4, {"position": (-800, 0), "size": (800, 600)}),
           (5, {"position": (0, 0), "size": (1200, 900)})]
assert choose(streams, (-800, 0, 800, 600), 2) == 4
assert choose(streams, (0, 0, 1200, 900), 2) == 5
assert choose(streams[:1], (0, 0, 1200, 900), 2) is None
assert choose(streams, (-800, 0, 1600, 1200), 2) is None
assert choose([(9, {})], (0, 0, 800, 600), 2) is None
assert choose([(9, {})], (0, 0, 800, 600), 1) == 9
Gst.init(None)
assert Gst.ElementFactory.find("pipewiresrc")
stream = Stream("videotestsrc is-live=true pattern=green", 192, 120)
try:
    for _ in range(2):
        loader = GdkPixbuf.PixbufLoader.new_with_type("png")
        loader.write(stream.frame())
        loader.close()
        image = loader.get_pixbuf()
        assert (image.get_width(), image.get_height()) == (192, 120)
        r, g, b = image.get_pixels()[:3]
        assert (r, g, b) == (0, 255, 0), (r, g, b)
finally:
    stream.close()
print("PASS GStreamer frame delivery and shared monitor selection")
