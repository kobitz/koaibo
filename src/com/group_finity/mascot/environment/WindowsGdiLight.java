package com.group_finity.mascot.environment;

import java.awt.Rectangle;

import com.group_finity.mascot.win.jna.BITMAPINFOHEADER;
import com.group_finity.mascot.win.jna.Gdi32;
import com.group_finity.mascot.win.jna.MONITORINFO;
import com.group_finity.mascot.win.jna.User32;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;

/** Samples the desktop into a small bitmap. GDI resources belong to the screen-light worker. */
final class WindowsGdiLight implements AutoCloseable
{
    private static final int HALFTONE = 4;
    private static final int SRCCOPY = 0x00CC0020;
    private static final Pointer INVALID_GDI_OBJECT = Pointer.createConstant(-1L);
    private static final Pointer PER_MONITOR_AWARE_V2 = Pointer.createConstant(-4L);

    private final int width, height;
    private final int[] samples;
    private Pointer desktop, memory, bitmap, previous, pixels;

    WindowsGdiLight(int width, int height)
    {
        this.width = width;
        this.height = height;
        samples = new int[width * height];
    }

    /** The AWT bounds may be scaled. Obtain the rectangle in physical desktop pixels. */
    static Rectangle physicalBounds(Rectangle logical, double scaleX, double scaleY)
    {
        Pointer dpi = enterPhysicalCoordinates();
        try
        {
            Rectangle[] match = { null };
            var info = new MONITORINFO();
            info.cbSize = new NativeLong(info.size());
            User32.INSTANCE.EnumDisplayMonitors(null, null, (handle, dc, rect, data) ->
            {
                if (!User32.INSTANCE.GetMonitorInfoW(handle, info)) return true;
                var r = info.rcMonitor;
                Rectangle physical = new Rectangle(r.left, r.top, r.right - r.left, r.bottom - r.top);
                if (!DesktopOutputMatch.matches(physical, logical, scaleX, scaleY)) return true;
                match[0] = physical;
                return false;
            }, null);
            if (match[0] == null) throw new IllegalStateException("No GDI output matching " + logical);
            return match[0];
        }
        finally { leavePhysicalCoordinates(dpi); }
    }

    int capture(Rectangle bounds)
    {
        Pointer dpi = enterPhysicalCoordinates();
        try
        {
            if (pixels == null) open();
            // Plain SRCCOPY omits the layered-window capture flag used for full screenshots.
            // Reduce the monitor to a color grid before reading pixels back into Java.
            if (Gdi32.INSTANCE.StretchBlt(memory, 0, 0, width, height, desktop,
                    bounds.x, bounds.y, bounds.width, bounds.height, SRCCOPY) == 0
                || Gdi32.INSTANCE.GdiFlush() == 0)
                throw new IllegalStateException("Could not sample desktop colors");
            pixels.read(0, samples, 0, samples.length);
            return averageRgb(samples);
        }
        finally { leavePhysicalCoordinates(dpi); }
    }

    private void open()
    {
        desktop = User32.INSTANCE.GetDC(null);
        if (desktop == null) throw new IllegalStateException("Could not open the desktop DC");
        memory = Gdi32.INSTANCE.CreateCompatibleDC(desktop);
        if (memory == null) throw new IllegalStateException("Could not create the sampling DC");
        var info = new BITMAPINFOHEADER();
        info.biSize = info.size();
        info.biWidth = width;
        info.biHeight = -height;
        info.biPlanes = 1;
        info.biBitCount = 32;
        var bits = new PointerByReference();
        bitmap = Gdi32.INSTANCE.CreateDIBSection(desktop, info, Gdi32.DIB_RGB_COLORS, bits.getPointer(), null, 0);
        if (bitmap == null || bits.getValue() == null) throw new IllegalStateException("Could not allocate the sampling bitmap");
        previous = Gdi32.INSTANCE.SelectObject(memory, bitmap);
        if (previous == null || INVALID_GDI_OBJECT.equals(previous)
            || Gdi32.INSTANCE.SetStretchBltMode(memory, HALFTONE) == 0
            || Gdi32.INSTANCE.SetBrushOrgEx(memory, 0, 0, null) == 0)
            throw new IllegalStateException("Could not configure desktop downsampling");
        pixels = bits.getValue();
    }

    static int averageRgb(int[] samples)
    {
        int red = 0, green = 0, blue = 0;
        for (int sample : samples)
        {
            red += (sample >> 16) & 255;
            green += (sample >> 8) & 255;
            blue += sample & 255;
        }
        return ((red / samples.length) << 16)
            | ((green / samples.length) << 8) | (blue / samples.length);
    }

    private static Pointer enterPhysicalCoordinates()
    {
        try { return User32.INSTANCE.SetThreadDpiAwarenessContext(PER_MONITOR_AWARE_V2); }
        catch (UnsatisfiedLinkError unavailable) { return null; }
    }

    private static void leavePhysicalCoordinates(Pointer original)
    {
        if (original != null) User32.INSTANCE.SetThreadDpiAwarenessContext(original);
    }

    @Override
    public void close()
    {
        if (previous != null && !INVALID_GDI_OBJECT.equals(previous)) Gdi32.INSTANCE.SelectObject(memory, previous);
        if (bitmap != null) Gdi32.INSTANCE.DeleteObject(bitmap);
        if (memory != null) Gdi32.INSTANCE.DeleteDC(memory);
        if (desktop != null) User32.INSTANCE.ReleaseDC(null, desktop);
        desktop = memory = bitmap = previous = pixels = null;
    }
}
