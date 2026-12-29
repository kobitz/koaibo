package com.group_finity.mascot.effect;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.group_finity.mascot.FieldBook;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

/**
 * Prototype: draws the weather with Direct2D (native/koaibo_gpu.cpp) instead of Java's translucent windows.
 * Turned on with {@code GpuWeather=true} in settings.properties; any failure leaves the Java renderer in charge.
 * Used only from the event dispatch thread.
 */
final class GpuWeather
{
    private static final Logger LOG = Logger.getLogger(GpuWeather.class.getName());
    private static final int MAX_SCREENS = 8;

    public interface Renderer extends Library
    {
        int kw_start();
        int kw_monitors(int[] rects, int max);
        Pointer kw_open(int x, int y, int width, int height);
        int kw_move(Pointer hwnd, int x, int y, int width, int height);
        int kw_draw(Pointer hwnd, int visual, int color, int tint, int wash, double seconds);
        void kw_close(Pointer hwnd);
        int kw_sprite(int id, int width, int height, int[] pixels);
        int kw_paint(Pointer hwnd, float[] ops, int count);
        void kw_dirty(int on);
        int kw_stop();
    }

    private static final class Monitor
    {
        Pointer hwnd;
        int[] area;
        FieldBook.Field painted;
        Pointer foreground, above;
        long checkedAt;
        boolean covered;

        // Focus and the window immediately above us can change on any timer tick.
        // With both stable, bound the cost of a full shell/secondary-monitor scan.
        boolean covered(ZOrder.OverlayStack order, long now, boolean moved)
        {
            var user = com.group_finity.mascot.win.jna.User32.INSTANCE;
            Pointer front = user.GetForegroundWindow();
            final int GW_HWNDPREV = 3;
            Pointer previous = user.GetWindow(hwnd, GW_HWNDPREV);
            if (moved || now - checkedAt >= 100_000_000L
                || !java.util.Objects.equals(front, foreground) || !java.util.Objects.equals(previous, above))
            {
                foreground = front;
                above = previous;
                checkedAt = now;
                covered = order.keepBehindTop(hwnd);
            }
            return covered || ZOrder.foregroundCovers(hwnd);
        }
    }

    private static final List<Monitor> monitors = new ArrayList<>();
    private static Renderer renderer;
    private static boolean broken;
    private static long nextPaint;
    private static final int[] rects = new int[4 * MAX_SCREENS];
    private static FieldBook.Field shown;

    private GpuWeather() { }

    private static final long MONITOR_CACHE_NANOS = 500_000_000L;
    private static final int[] knownRects = new int[4 * MAX_SCREENS];
    private static int knownCount;
    private static long knownAt;

    /**
     * Native monitor work areas, asked for at most twice a second. The call is a synchronous message to the render
     * thread, so asking every 33 ms tick made the event thread wait on the GPU thread for something that almost never changes.
     */
    static int monitorRects(int[] out)
    {
        long now = System.nanoTime();
        if (renderer != null && (knownAt == 0 || now - knownAt >= MONITOR_CACHE_NANOS))
        {
            knownCount = renderer.kw_monitors(knownRects, MAX_SCREENS);
            knownAt = now;
        }
        System.arraycopy(knownRects, 0, out, 0, Math.min(out.length, knownRects.length));
        return knownCount;
    }

    /** Whether the weather should be drawn natively; loads and starts the renderer the first time. */
    static boolean available() { return enabled("GpuWeather") && start(); }

    static boolean enabled(String key)
    {
        var main = com.group_finity.mascot.Main.getInstance();
        return com.sun.jna.Platform.isWindows() && !broken && main != null && Boolean.parseBoolean(main.getProperties().getProperty(key, "false").strip());
    }

    static Renderer renderer() { return renderer; }

    /** Loads and starts the native renderer if it is not running yet (shared by GpuWeather and GpuTerrain). */
    static boolean start()
    {
        if (broken) return false;
        if (renderer != null) return true;
        try
        {
            Renderer loaded = (Renderer) Native.loadLibrary(extract().toString(), Renderer.class);
            if (loaded.kw_start() == 0) throw new IllegalStateException("Direct3D or DirectComposition did not start");
            // GpuDirtyRects=false turns off partial updates if a stale streak ever shows up on screen.
            var main = com.group_finity.mascot.Main.getInstance();
            loaded.kw_dirty(main != null && "false".equalsIgnoreCase(main.getProperties().getProperty("GpuDirtyRects", "true").strip()) ? 0 : 1);
            Runtime.getRuntime().addShutdownHook(new Thread(loaded::kw_stop));
            renderer = loaded;
            LOG.info("GPU weather renderer started");
            return true;
        }
        catch (Exception | LinkageError e)
        {
            fail(e);
            return false;
        }
    }

    /** Copies the DLL out of the jar, named by its contents so a running copy is never overwritten. */
    private static Path extract() throws java.io.IOException
    {
        byte[] dll;
        try (InputStream in = GpuWeather.class.getResourceAsStream("/native/koaibo_gpu.dll"))
        {
            if (in == null) throw new java.io.FileNotFoundException("koaibo_gpu.dll is not in the jar");
            dll = in.readAllBytes();
        }
        Path file = Path.of(System.getProperty("java.io.tmpdir"), "koaibo_gpu-" + Integer.toHexString(Arrays.hashCode(dll)) + ".dll");
        if (!Files.exists(file) || Files.size(file) != dll.length) Files.write(file, dll);
        return file.toAbsolutePath();
    }

    /** Called every overlay tick while there is weather. Returns false when the Java renderer has to take over. */
    static boolean update(FieldBook.Field field, long now)
    {
        try
        {
            int count = monitorRects(rects);
            while (monitors.size() > count) close(monitors.remove(monitors.size() - 1));
            while (monitors.size() < count) monitors.add(new Monitor());
            boolean changed = field != shown;
            shown = field;
            long interval = 1_000_000_000L / FieldOverlay.frameRate(field, true, false);
            if (field.visual().equals("sun")) interval *= 3;
            boolean due = changed || now >= nextPaint;
            if (due) nextPaint = FieldOverlay.nextFrame(changed ? 0 : nextPaint, now, interval);
            var order = new ZOrder.OverlayStack();
            for (int i = 0; i < count; i++)
            {
                Monitor m = monitors.get(i);
                int offset = 4 * i;
                boolean moved = m.area == null || !Arrays.equals(m.area, 0, 4, rects, offset, offset + 4);
                int[] area = moved ? Arrays.copyOfRange(rects, offset, offset + 4) : m.area;
                boolean opened = false;
                if (m.hwnd == null)
                {
                    m.hwnd = renderer.kw_open(area[0], area[1], area[2], area[3]);
                    if (m.hwnd == null) throw new IllegalStateException("could not create an overlay window");
                    opened = true;
                }
                else if (moved
                    && renderer.kw_move(m.hwnd, area[0], area[1], area[2], area[3]) == 0)
                    throw new IllegalStateException("could not resize an overlay window");
                if (moved) m.painted = null;
                m.area = area;
                // A window is only shown by its first drawing, so draw before placing it in the stack.
                if (opened) draw(m, field, now);
                boolean covered = m.covered(order, now, moved);
                if (!opened && !covered && needsFrame(field, m.painted, due)) draw(m, field, now);
            }
            return true;
        }
        catch (RuntimeException | LinkageError e)
        {
            fail(e);
            return false;
        }
    }

    // A static wash only needs presenting on first visibility, resize or field change.
    static boolean needsFrame(FieldBook.Field field, FieldBook.Field painted, boolean due)
    {
        return painted != field || (due && !field.visual().equals("none"));
    }

    private static void draw(Monitor m, FieldBook.Field field, long now)
    {
        int visual = switch (field.visual())
        {
            case "rain" -> 1;
            case "snow" -> 2;
            case "sand" -> 3;
            case "sun" -> 4;
            default -> 0;
        };
        if (renderer.kw_draw(m.hwnd, visual, field.color(), field.tint(), field.screen(), now / 1e9) == 0)
            throw new IllegalStateException("drawing failed (graphics device lost?)");
        m.painted = field;
    }

    /** Removes the overlay windows when the weather ends. */
    static void clear()
    {
        if (renderer != null) monitors.forEach(GpuWeather::close);
        monitors.clear();
        shown = null;
    }

    private static void close(Monitor m)
    {
        if (m.hwnd != null) renderer.kw_close(m.hwnd);
        m.hwnd = null;
    }

    static void fail(Throwable e)
    {
        broken = true;
        LOG.log(Level.WARNING, "GPU weather renderer unavailable, using the Java one", e);
        try { if (renderer != null) renderer.kw_stop(); }
        catch (RuntimeException | LinkageError ignored) { }
        renderer = null;
        monitors.clear();
        shown = null;
        knownAt = 0;
        GpuTerrain.reset();
    }
}
