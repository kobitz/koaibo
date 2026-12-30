package com.group_finity.mascot.generic;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;

/**
 * Lets clicks through the transparent parts of an X11 window without changing what it shows.
 * Cutting the window's visible shape throws pixels away, so every frame change blinks. A
 * compositor already draws per-pixel transparency, leaving only the pointer region to set.
 */
final class LinuxInputShape {
    public interface Xlib extends Library {
        Pointer XOpenDisplay(String name);
        int XDefaultScreen(Pointer display);
        NativeLong XInternAtom(Pointer display, String name, boolean onlyIfExists);
        NativeLong XGetSelectionOwner(Pointer display, NativeLong selection);
        int XSetWindowBackground(Pointer display, NativeLong window, NativeLong pixel);
        int XFlush(Pointer display);
    }

    public interface Xext extends Library {
        void XShapeCombineRectangles(Pointer display, NativeLong window, int kind, int x, int y,
                XRectangle rectangles, int count, int operation, int ordering);
    }

    public static class XRectangle extends Structure {
        public short x, y, width, height;
    }

    private static final int SHAPE_INPUT = 2, SHAPE_SET = 0, UNSORTED = 0;
    private static Xlib x11;
    private static Xext xext;
    private static Pointer display;
    private static boolean unavailable;

    private LinuxInputShape() {}

    /** False without X11 or a compositor, where the caller has to cut the visible shape instead. */
    private static synchronized boolean open() {
        if (unavailable) return false;
        if (display != null) return true;
        try {
            x11 = (Xlib) Native.loadLibrary("X11", Xlib.class);
            xext = (Xext) Native.loadLibrary("Xext", Xext.class);
            Pointer opened = x11.XOpenDisplay(null);
            if (opened != null) {
                NativeLong manager = x11.XInternAtom(opened, "_NET_WM_CM_S" + x11.XDefaultScreen(opened), false);
                if (x11.XGetSelectionOwner(opened, manager).longValue() != 0) {
                    display = opened;
                    return true;
                }
            }
        } catch (LinkageError missing) {
            // Fall back to the visible shape.
        }
        unavailable = true;
        return false;
    }

    /** Horizontal runs of clickable pixels, with identical neighbouring rows merged. */
    static List<int[]> rectangles(BufferedImage frame) {
        List<int[]> result = new ArrayList<>(), open = new ArrayList<>();
        int width = frame.getWidth(), height = frame.getHeight();
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            frame.getRGB(0, y, width, 1, row, 0, width);
            List<int[]> current = new ArrayList<>();
            for (int x = 0; x < width; x++) {
                if (row[x] >>> 24 == 0) continue;
                int start = x;
                while (x < width && row[x] >>> 24 != 0) x++;
                int[] run = null;
                for (int[] above : open)
                    if (above[0] == start && above[2] == x - start) { run = above; break; }
                if (run == null) {
                    run = new int[] { start, y, x - start, 0 };
                    result.add(run);
                }
                run[3]++;
                current.add(run);
            }
            open = current;
        }
        return result;
    }

    /**
     * Fill newly allocated window area with transparency. Java leaves it undefined, so a window
     * that grows with a larger frame shows leftover memory until the frame is drawn.
     */
    static synchronized void clearNewArea(java.awt.Window window) {
        if (!window.isDisplayable() || !open()) return;
        try {
            x11.XSetWindowBackground(display, new NativeLong(Native.getWindowID(window)), new NativeLong(0));
            x11.XFlush(display);
        } catch (RuntimeException | LinkageError failure) {
            unavailable = true;
        }
    }

    static synchronized boolean apply(java.awt.Window window, BufferedImage frame) {
        if (!window.isDisplayable() || !open()) return false;
        try {
            List<int[]> runs = rectangles(frame);
            XRectangle first = new XRectangle();
            XRectangle[] native_ = (XRectangle[]) first.toArray(Math.max(1, runs.size()));
            for (int i = 0; i < runs.size(); i++) {
                int[] run = runs.get(i);
                native_[i].x = (short) run[0];
                native_[i].y = (short) run[1];
                native_[i].width = (short) run[2];
                native_[i].height = (short) run[3];
                native_[i].write();
            }
            xext.XShapeCombineRectangles(display, new NativeLong(Native.getWindowID(window)), SHAPE_INPUT,
                    0, 0, first, runs.size(), SHAPE_SET, UNSORTED);
            x11.XFlush(display);
            return true;
        } catch (RuntimeException | LinkageError failure) {
            unavailable = true;
            return false;
        }
    }
}
