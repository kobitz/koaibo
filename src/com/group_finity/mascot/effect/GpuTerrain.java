package com.group_finity.mascot.effect;

import java.awt.GraphicsConfiguration;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.group_finity.mascot.FieldBook;
import com.sun.jna.Pointer;

/**
 * Terrain effects (grass, mist, sparks, glyphs) drawn by the native Direct2D renderer: Java works out where each sprite
 * goes ({@link FieldPainter#layoutTerrainEffect}) and the GPU draws them into a swap chain that Windows composites, so no
 * picture is copied from the CPU each frame. Turned on with {@code GpuTerrain=true}; any failure hands back to the Java
 * renderer. One window per monitor covers the whole work area, which never needs resizing for moving mascots.
 * Used only from the event dispatch thread.
 */
final class GpuTerrain
{
    private static final Logger LOG = Logger.getLogger(GpuTerrain.class.getName());
    private static final long BLANK_RECHECK_NANOS = 150_000_000L;

    private static final class Monitor
    {
        Pointer hwnd;
        int[] rect;
        long nextPaint;
        boolean blank;
    }

    private static final Map<Integer, Monitor> monitors = new HashMap<>();
    private static final Map<String, Integer> sprites = new HashMap<>();
    private static float[] ops = new float[11 * 256];

    private GpuTerrain() { }

    static boolean available() { return GpuWeather.enabled("GpuTerrain") && GpuWeather.start(); }

    /**
     * Draws the effect on every monitor. {@code areas} are the Java work areas by monitor index. Returns false when the
     * Java renderer has to take over.
     */
    static boolean update(FieldBook.Field field, List<Rectangle> areas, List<GraphicsConfiguration> screens, List<Point> centres, long now)
    {
        var renderer = GpuWeather.renderer();
        try
        {
            BufferedImage image = com.group_finity.mascot.BattleData.icon(field.effect().sprite());
            if (image == null) return false;
            int id = upload(renderer, field.effect().sprite(), image);
            int[] native_ = new int[4 * 8];
            int count = renderer.kw_monitors(native_, 8);
            List<Pointer> order = null;
            for (int i = 0; i < areas.size(); i++)
            {
                Rectangle area = areas.get(i);
                var t = screens.get(i).getDefaultTransform();
                int[] rect = nearest(native_, count, area.x * t.getScaleX(), area.y * t.getScaleY());
                if (rect == null) continue;
                // Floor effects only reach a strip along the bottom, and DWM composites the whole window every frame, so
                // the window is just that strip. Effects around mascots need the whole area.
                int logicalHeight = area.height;
                if (!field.effect().anchor().equals("mascot"))
                {
                    logicalHeight = FieldPainter.stripHeight(field.effect(), area.height);
                    int strip = Math.max(1, (int) Math.round(logicalHeight * rect[3] / (double) area.height));
                    rect = new int[] { rect[0], rect[1] + rect[3] - strip, rect[2], strip };
                }
                Monitor m = monitors.computeIfAbsent(i, k -> new Monitor());
                boolean opened = false;
                if (m.hwnd == null)
                {
                    m.hwnd = renderer.kw_open(rect[0], rect[1], rect[2], rect[3]);
                    if (m.hwnd == null) throw new IllegalStateException("could not create an overlay window");
                    opened = true;
                }
                else if (!Arrays.equals(rect, m.rect))
                {
                    if (renderer.kw_move(m.hwnd, rect[0], rect[1], rect[2], rect[3]) == 0)
                        throw new IllegalStateException("could not resize an overlay window");
                    m.nextPaint = 0;
                }
                m.rect = rect;
                if (order == null) order = ZOrder.stacking();
                boolean covered = ZOrder.keepBehindTop(m.hwnd, order) || ZOrder.foregroundCovers(m.hwnd);
                long interval = 1_000_000_000L / FieldOverlay.frameRate(field, false, true);
                if (m.blank) interval = Math.max(interval, BLANK_RECHECK_NANOS);
                boolean due = opened || now >= m.nextPaint;
                if (!due || (covered && !opened)) continue;
                m.nextPaint = Math.max(m.nextPaint + interval, now - interval);
                draw(renderer, m, field, id, image, area, logicalHeight, centres, now);
            }
            for (var it = monitors.entrySet().iterator(); it.hasNext(); )
            {
                var entry = it.next();
                if (entry.getKey() >= areas.size()) { close(entry.getValue()); it.remove(); }
            }
            return true;
        }
        catch (RuntimeException | LinkageError e)
        {
            LOG.log(Level.WARNING, "GPU terrain effects unavailable, using the Java renderer", e);
            GpuWeather.fail(e);
            return false;
        }
    }

    private static void draw(GpuWeather.Renderer renderer, Monitor m, FieldBook.Field field, int id, BufferedImage image,
                             Rectangle area, int height, List<Point> centres, long now)
    {
        List<Point> mine = new ArrayList<>();
        for (Point p : centres)
            if (area.contains(p)) mine.add(new Point(p.x - area.x, p.y - area.y));
        int[] count = {0};
        long millis = now / 1_000_000L;
        boolean drew = FieldPainter.layoutTerrainEffect(area.width, height, millis, field.effect(), image.getWidth(),
            image.getHeight(), mine, (frame, x, y, scaleX, scaleY, shear, alpha, bottom) ->
            {
                if ((count[0] + 1) * 11 > ops.length) ops = Arrays.copyOf(ops, ops.length * 2);
                int o = count[0]++ * 11;
                ops[o] = 2; ops[o + 1] = id; ops[o + 2] = frame; ops[o + 3] = field.effect().frames();
                ops[o + 4] = (float) x; ops[o + 5] = (float) y; ops[o + 6] = (float) scaleX; ops[o + 7] = (float) scaleY;
                ops[o + 8] = (float) shear; ops[o + 9] = (float) alpha; ops[o + 10] = bottom ? 1 : 0;
            });
        boolean wasBlank = m.blank;
        m.blank = !drew;
        // Nothing to show twice in a row: the window is already clear.
        if (m.blank && wasBlank && m.hwnd != null && !firstFrame(m)) return;
        if (renderer.kw_paint(m.hwnd, ops, count[0]) == 0)
            throw new IllegalStateException("drawing failed (graphics device lost?)");
        shownOnce.add(m);
    }

    private static final java.util.Set<Monitor> shownOnce = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    private static boolean firstFrame(Monitor m) { return !shownOnce.contains(m); }

    /** Sends a sprite sheet to the GPU the first time it is needed (premultiplied BGRA). */
    private static int upload(GpuWeather.Renderer renderer, String name, BufferedImage image)
    {
        Integer known = sprites.get(name);
        if (known != null) return known;
        int w = image.getWidth(), h = image.getHeight();
        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        for (int i = 0; i < pixels.length; i++)
        {
            int p = pixels[i], a = p >>> 24;
            pixels[i] = a == 255 ? p : a == 0 ? 0 : (a << 24) | ((((p >> 16) & 255) * a / 255) << 16)
                | ((((p >> 8) & 255) * a / 255) << 8) | ((p & 255) * a / 255);
        }
        int id = sprites.size() + 1;
        if (renderer.kw_sprite(id, w, h, pixels) == 0) throw new IllegalStateException("could not upload " + name);
        sprites.put(name, id);
        return id;
    }

    /** The native monitor whose origin is closest to the expected physical position. */
    private static int[] nearest(int[] rects, int count, double x, double y)
    {
        int[] best = null;
        double distance = Double.MAX_VALUE;
        for (int i = 0; i < count; i++)
        {
            double d = Math.hypot(rects[4 * i] - x, rects[4 * i + 1] - y);
            if (d < distance) { distance = d; best = Arrays.copyOfRange(rects, 4 * i, 4 * i + 4); }
        }
        return best;
    }

    /** Removes the overlay windows when the terrain effect ends. */
    static void clear()
    {
        var renderer = GpuWeather.renderer();
        if (renderer != null) monitors.values().forEach(GpuTerrain::close);
        monitors.clear();
        shownOnce.clear();
    }

    private static void close(Monitor m)
    {
        var renderer = GpuWeather.renderer();
        if (m.hwnd != null && renderer != null) renderer.kw_close(m.hwnd);
        m.hwnd = null;
    }

    /** The renderer was stopped: forget windows and uploaded sprites. */
    static void reset()
    {
        monitors.clear();
        shownOnce.clear();
        sprites.clear();
    }
}
