package com.group_finity.mascot.effect;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import java.awt.Window;

/** Empty X Shape input region, including on XWayland. Only called on the EDT. */
public final class LinuxOverlay {
    private LinuxOverlay() {}

    public interface X11 extends Library {
        Pointer XOpenDisplay(String name);
        int XCloseDisplay(Pointer display);
        int XSync(Pointer display, int discard);
        int XFree(Pointer data);
        int XStoreName(Pointer display, NativeLong window, String name);
        NativeLong XInternAtom(Pointer display, String name, int existing);
        int XChangeProperty(Pointer display, NativeLong window, NativeLong property, NativeLong type,
                            int format, int mode, byte[] bytes, int length);
    }

    public interface Shape extends Library {
        int XShapeQueryVersion(Pointer display, IntByReference major, IntByReference minor);
        void XShapeCombineMask(Pointer display, NativeLong window, int kind, int x, int y,
                               NativeLong bitmap, int operation);
        void XShapeCombineRectangles(Pointer display, NativeLong window, int kind, int x, int y,
                                     Pointer rectangles, int count, int operation, int ordering);
        Pointer XShapeGetRectangles(Pointer display, NativeLong window, int kind,
                                    IntByReference count, IntByReference ordering);
    }

    private static final X11 X = Boolean.getBoolean("koaibo.wl") ? null : (X11) Native.loadLibrary("X11", X11.class);
    private static final Shape SHAPE = Boolean.getBoolean("koaibo.wl") ? null : (Shape) Native.loadLibrary("Xext", Shape.class);
    private static final int INPUT = 2;

    public static void nativePointer(Window window, boolean nativeInput) {
        Pointer display = X.XOpenDisplay(null);
        if (display == null) return;
        try {
            NativeLong xid = new NativeLong(Native.getWindowID(window));
            if (nativeInput) SHAPE.XShapeCombineRectangles(display, xid, INPUT, 0, 0, null, 0, 0, 0);
            else SHAPE.XShapeCombineMask(display, xid, INPUT, 0, 0, new NativeLong(0), 0);
            X.XSync(display, 0);
        } finally { X.XCloseDisplay(display); }
    }

    public static boolean clickThrough(Window window) {
        if (Boolean.getBoolean("koaibo.wl")) return WaylandOverlay.supports(window);
        window.getToolkit().sync();
        Pointer display = X.XOpenDisplay(null);
        if (display == null) return false;
        try {
            var major = new IntByReference();
            var minor = new IntByReference();
            if (SHAPE.XShapeQueryVersion(display, major, minor) == 0 ||
                    (major.getValue() == 1 && minor.getValue() < 1)) return false;
            NativeLong xid = new NativeLong(Native.getWindowID(window));
            String name = "Koaibo Overlay";
            byte[] bytes = name.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            X.XStoreName(display, xid, name);
            X.XChangeProperty(display, xid, X.XInternAtom(display, "_NET_WM_NAME", 0),
                    X.XInternAtom(display, "UTF8_STRING", 0), 8, 0, bytes, bytes.length);
            SHAPE.XShapeCombineRectangles(display, xid, INPUT, 0, 0, null, 0, 0, 0);
            var count = new IntByReference(-1);
            Pointer rectangles = SHAPE.XShapeGetRectangles(display, xid, INPUT, count, new IntByReference());
            if (rectangles != null) X.XFree(rectangles);
            return count.getValue() == 0;
        } finally {
            X.XCloseDisplay(display);
        }
    }
}
