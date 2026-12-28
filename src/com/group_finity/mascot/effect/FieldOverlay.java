package com.group_finity.mascot.effect;

import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import javax.swing.*;
import com.group_finity.mascot.BattleField;
import com.group_finity.mascot.FieldBook;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.group_finity.mascot.win.jna.User32;

/**
 * Shows the current terrain as a thin line along the taskbar (at the screen edge under a fullscreen application)
 * and the current weather as particles directly behind the highest normal window on each monitor.
 * Windows and Linux desktop effects. All windows are click-through and live on the EDT.
 */
public final class FieldOverlay
{
    private static final Logger LOG = Logger.getLogger(FieldOverlay.class.getName());
    private static final int NO_ACTIVATE = 0x08000000;
    private static final int MAX_SCREENS = 8;
    /** Thickness of the terrain line. */
    public static final int LINE = 2;
    private static Timer timer;
    private static final Map<String, Surface> surfaces = new HashMap<>();
    private static final Map<Integer, java.awt.geom.Point2D.Double> SMOOTH_CENTRES = new HashMap<>();
    private static long centresAt;
    private static int tick;
    private static boolean hadTerrain;

    private FieldOverlay() { }

    private static final class Surface
    {
        JDialog window;
        final LinuxEffectLayer layer = new LinuxEffectLayer();
        void dispose() {
            layer.release();
            window.dispose();
        }
        Rectangle bounds;
        FieldBook.Field field;
        boolean weather, fullscreen;
        /** When this surface is next redrawn (System.nanoTime), and whether its last frame was empty. */
        long nextPaint;
        volatile boolean blank;
        /** Terrain effect layer (grass, mist, sparks, glyphs): drawn like weather, behind the active window. */
        boolean effect;
        volatile List<Point> anchors = List.of();
    }

    /** Starts watching the shared field state. Safe to call from any thread, any number of times. */
    public static void ensureStarted()
    {
        if ((!com.sun.jna.Platform.isWindows() && !com.sun.jna.Platform.isLinux()) || GraphicsEnvironment.isHeadless()) return;
        EventQueue.invokeLater(() ->
        {
            if (timer != null) return;
            timer = new Timer(1000 / MAX_FPS, e -> update());
            timer.setCoalesce(true);
            timer.start();
        });
    }

    private static final int MAX_FPS = 30;

    /**
     * Frames per second for a surface: {@code fps} in field.txt for that field, else {@code WeatherFrameRate} (weather)
     * or {@code TerrainFrameRate} (terrain effects) in settings.properties, 1 to 30, default 20. The terrain line only
     * pulses slowly, so it never needs more than 10. Lower uses less GPU.
     */
    static int frameRate(FieldBook.Field field, boolean weather, boolean effect)
    {
        if (field.fps() > 0) return field.fps();
        int fallback = weather && !effect ? setting("WeatherFrameRate") : effect ? setting("TerrainFrameRate") : Math.min(10, setting("TerrainFrameRate"));
        return fallback;
    }

    private static int setting(String key)
    {
        try
        {
            return Math.max(1, Math.min(MAX_FPS, Integer.parseInt(com.group_finity.mascot.Main.getInstance()
                .getProperties().getProperty(key, "20").strip())));
        }
        catch (NumberFormatException | NullPointerException invalid) { return 20; }
    }

    /** A surface whose last frame was empty (no spark at the moment, say) is only looked at now and then. */
    private static final long BLANK_RECHECK_NANOS = 150_000_000L;

    /**
     * Where the terrain line goes: just outside the taskbar, on the working side of it, or along the bottom of the
     * screen when there is no visible taskbar (auto-hidden or under a fullscreen application).
     */
    public static Rectangle terrainLine(Rectangle screen, Insets insets)
    {
        int top = insets.top, left = insets.left, bottom = insets.bottom, right = insets.right;
        int max = Math.max(Math.max(top, bottom), Math.max(left, right));
        if (max <= 0 || max == bottom) return new Rectangle(screen.x, screen.y + screen.height - Math.max(0, bottom) - LINE, screen.width, LINE);
        if (max == top) return new Rectangle(screen.x, screen.y + top, screen.width, LINE);
        if (max == left) return new Rectangle(screen.x + left, screen.y, LINE, screen.height);
        return new Rectangle(screen.x + screen.width - right - LINE, screen.y, LINE, screen.height);
    }

    /** The part of the monitor above the taskbar, never the whole monitor (that would count as a fullscreen window). */
    private static Rectangle workArea(Rectangle screen, Insets insets)
    {
        Rectangle area = new Rectangle(screen.x + insets.left, screen.y + insets.top,
            screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom);
        if (area.width >= screen.width) area.width = screen.width - 1;
        if (area.height >= screen.height) area.height = screen.height - 1;
        return area;
    }

    /**
     * The window for a terrain effect. Floor effects only get the strip along the bottom they can reach and mascot effects
     * only the box around the mascots on this monitor: a smaller layered window costs the GPU far less to composite.
     */
    private static Rectangle effectBounds(Rectangle area, FieldBook.Effect fx, List<Point> centres)
    {
        if (!fx.anchor().equals("mascot"))
        {
            int h = FieldPainter.stripHeight(fx, area.height);
            return new Rectangle(area.x, area.y + area.height - h, area.width, h);
        }
        int reach = fx.maxRange() + fx.maxSize() * 2 + 12;
        Rectangle box = null;
        for (Point p : centres)
        {
            if (!area.contains(p)) continue;
            Rectangle r = new Rectangle(p.x - reach, p.y - reach, reach * 2, reach * 2).intersection(area);
            box = box == null ? r : box.union(r);
        }
        return box == null || box.isEmpty() ? new Rectangle(area.x, area.y, 2, 2) : box;
    }

    /** Mascot centres, in screen coordinates. */
    private static List<Point> mascotCentres(long now)
    {
        List<Point> out = new ArrayList<>();
        var present = new java.util.HashSet<Integer>();
        double blend = centresAt == 0 ? 1 : 1 - Math.exp(-(now - centresAt) / 140_000_000.0);
        centresAt = now;
        try
        {
            var main = com.group_finity.mascot.Main.getInstance();
            if (main == null) return out;
            for (var mascot : main.getManager().getMascotList())
            {
                if (mascot.isDisposed()) continue;
                Rectangle b = mascot.getBounds();
                double x = b.getCenterX(), y = b.getCenterY();
                int id = mascot.getId();
                present.add(id);
                var centre = SMOOTH_CENTRES.computeIfAbsent(id, key -> new java.awt.geom.Point2D.Double(x, y));
                centre.x += (x - centre.x) * blend;
                centre.y += (y - centre.y) * blend;
                out.add(new Point((int) Math.round(centre.x), (int) Math.round(centre.y)));
            }
        }
        catch (RuntimeException ignored) { }
        SMOOTH_CENTRES.keySet().retainAll(present);
        return out;
    }

    // Preserve fractional cadence across timer ticks, but drop missed frames after a stall.
    static long nextFrame(long previous, long now, long interval)
    {
        return previous == 0 || now - previous >= 2 * interval ? now + interval : previous + interval;
    }

    /** Whether a surface is due for a redraw, and if so when the next one is. */
    private static boolean due(Surface s, long now)
    {
        if (now < s.nextPaint) return false;
        long interval = 1_000_000_000L / frameRate(s.field, s.weather, s.effect);
        // The sun's glow barely moves, so it is redrawn a third as often.
        if (s.weather && !s.effect && s.field.visual().equals("sun")) interval *= 3;
        if (s.effect && s.blank) interval = Math.max(interval, BLANK_RECHECK_NANOS);
        // Scheduled from the previous due time, so the 33 ms timer tick does not round every rate down to a multiple of 30 fps.
        s.nextPaint = nextFrame(s.nextPaint, now, interval);
        return true;
    }

    private static void update()
    {
        try
        {
            long now = System.nanoTime();
            var weather = BattleField.SHARED.weather(now);
            var terrain = BattleField.SHARED.terrain(now);
            boolean gpu = weather != null && GpuWeather.available() && GpuWeather.update(weather.field(), now);
            if (!gpu) GpuWeather.clear();
            // Native weather owns its monitor layout. Retire any previous Swing/terrain
            // surfaces once, and stop polling when the last field expires. Both field
            // activation paths enqueue ensureStarted on the EDT after setting a field.
            if (terrain == null && (weather == null || gpu))
            {
                if (hadTerrain) GpuTerrain.clear();
                hadTerrain = false;
                SMOOTH_CENTRES.clear();
                if (!surfaces.isEmpty())
                {
                    for (Surface s : surfaces.values()) s.dispose();
                    surfaces.clear();
                }
                if (weather == null && timer != null)
                {
                    timer.stop();
                    timer = null;
                }
                return;
            }
            hadTerrain = terrain != null;
            List<GraphicsConfiguration> list = new ArrayList<>();
            for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
                if (list.size() < MAX_SCREENS) list.add(device.getDefaultConfiguration());
            var logical = com.group_finity.mascot.generic.LinuxWindows.layout().displays();
            // Mascot centres only matter to effects that gather around mascots.
            boolean tracksMascots = terrain != null && terrain.field().effect() != null
                && terrain.field().effect().anchor().equals("mascot");
            if (!tracksMascots) SMOOTH_CENTRES.clear();
            List<Point> centres = tracksMascots ? mascotCentres(now) : List.of();
            Map<String, Rectangle> wanted = new HashMap<>();
            Map<String, FieldBook.Field> wantedField = new HashMap<>();
            Map<String, Boolean> fullscreen = new HashMap<>();
            boolean gpuFx = logical.isEmpty() && terrain != null && terrain.field().effect() != null
                && com.group_finity.mascot.BattleData.icon(terrain.field().effect().sprite()) != null && GpuTerrain.available();
            List<Rectangle> fxAreas = new ArrayList<>();
            List<GraphicsConfiguration> fxScreens = new ArrayList<>();
            int count = logical.isEmpty() ? list.size() : Math.min(MAX_SCREENS, logical.size());
            for (int i = 0; i < count; i++)
            {
                Rectangle screen = logical.isEmpty() ? list.get(i).getBounds() : logical.get(i).screen();
                boolean full = com.sun.jna.Platform.isWindows() && com.group_finity.mascot.win.WindowsEnvironment.isFullscreen(screen);
                Insets insets = logical.isEmpty() ? Toolkit.getDefaultToolkit().getScreenInsets(list.get(i))
                        : logical.get(i).insets();
                if (terrain != null)
                {
                    wanted.put("t" + i, terrainLine(screen, full ? new Insets(0, 0, 0, 0) : insets));
                    wantedField.put("t" + i, terrain.field());
                    fullscreen.put("t" + i, full);
                    if (terrain.field().effect() != null && com.group_finity.mascot.BattleData.icon(terrain.field().effect().sprite()) != null)
                    {
                        Rectangle area = workArea(screen, insets);
                        if (gpuFx) { fxAreas.add(area); fxScreens.add(list.get(i)); }
                        else
                        {
                            wanted.put("e" + i, effectBounds(area, terrain.field().effect(), centres));
                            wantedField.put("e" + i, terrain.field());
                            fullscreen.put("e" + i, full);
                        }
                    }
                }
                if (weather != null && !gpu)
                {
                    // Weather never covers the whole monitor: a window the size of the monitor is treated like a fullscreen
                    // application, which disturbs the taskbar. It covers the area above the taskbar and stops a pixel short of the edge.
                    Rectangle area = workArea(screen, insets);
                    wanted.put("w" + i, area);
                    wantedField.put("w" + i, weather.field());
                    fullscreen.put("w" + i, full);
                }
            }
            if (gpuFx) gpuFx = GpuTerrain.update(terrain.field(), fxAreas, fxScreens, centres, now);
            else GpuTerrain.clear();
            if (!gpuFx && terrain != null && terrain.field().effect() != null && !fxAreas.isEmpty())
                for (int i = 0; i < list.size(); i++)
                {
                    Rectangle screen = list.get(i).getBounds();
                    boolean full = com.sun.jna.Platform.isWindows() && com.group_finity.mascot.win.WindowsEnvironment.isFullscreen(screen);
                    Rectangle area = workArea(screen, Toolkit.getDefaultToolkit().getScreenInsets(list.get(i)));
                    wanted.put("e" + i, effectBounds(area, terrain.field().effect(), centres));
                    wantedField.put("e" + i, terrain.field());
                    fullscreen.put("e" + i, full);
                }
            for (var it = surfaces.entrySet().iterator(); it.hasNext(); )
            {
                var entry = it.next();
                if (!wanted.containsKey(entry.getKey()) || wantedField.get(entry.getKey()) != entry.getValue().field)
                {
                    entry.getValue().dispose();
                    it.remove();
                }
            }
            for (var entry : wanted.entrySet())
            {
                Surface s = surfaces.get(entry.getKey());
                if (s == null)
                {
                    s = open(entry.getValue(), wantedField.get(entry.getKey()), !entry.getKey().startsWith("t"), entry.getKey().startsWith("e"));
                    if (s != null) surfaces.put(entry.getKey(), s);
                }
                else if (!entry.getValue().equals(s.bounds))
                {
                    // Move the line in place; recreating the window would blink.
                    s.window.setBounds(entry.getValue());
                    s.bounds = entry.getValue();
                }
            }
            tick++;
            var order = new ZOrder.OverlayStack();
            for (var entry : surfaces.entrySet())
            {
                Surface s = entry.getValue();
                boolean full = fullscreen.getOrDefault(entry.getKey(), false);
                Pointer hwnd = com.sun.jna.Platform.isWindows() ? Native.getComponentPointer(s.window) : null;
                if (s.effect && !centres.isEmpty())
                {
                    List<Point> mine = new ArrayList<>();
                    for (Point p : centres)
                        if (s.bounds.contains(p)) mine.add(new Point(p.x - s.bounds.x, p.y - s.bounds.y));
                    s.anchors = mine;
                } else s.anchors = List.of();
                if (s.weather)
                {
                    // Checked every frame: focus events can arrive before Windows finishes raising a window.
                    boolean covered = (com.sun.jna.Platform.isWindows() && order.keepBehindTop(hwnd)) || full;
                    // The sun's glow barely moves, so it is redrawn less often to spare the GPU.
                    if (!covered && due(s, now)) s.window.getContentPane().repaint();
                }
                else
                {
                    // Nothing else is stacked over the line normally; a fullscreen application can be.
                    if (full && (!s.fullscreen || tick % 20 == 0)) ZOrder.raiseTopmost(hwnd);
                    if (due(s, now)) s.window.getContentPane().repaint();
                }
                s.fullscreen = full;
            }
        }
        catch (RuntimeException | LinkageError e)
        {
            LOG.warning("Weather and terrain overlay stopped: " + e);
            if (timer != null) timer.stop();
            GpuWeather.clear();
            GpuTerrain.clear();
            for (Surface s : surfaces.values()) s.dispose();
            surfaces.clear();
        }
    }

    private static Surface open(Rectangle bounds, FieldBook.Field field, boolean weather, boolean effect)
    {
        if (bounds.width <= 0 || bounds.height <= 0) return null;
        // An unowned dialog: JWindows without an owner all share one hidden owner, so restacking one moved the others.
        JDialog window = WaylandOverlay.field();
        window.setUndecorated(true);
        if (com.sun.jna.Platform.isLinux()) window.setType(Window.Type.UTILITY);
        window.setFocusableWindowState(false);
        window.setAutoRequestFocus(false);
        window.setBackground(new Color(0, 0, 0, 0));
        window.setAlwaysOnTop(!weather);
        final Surface surface = new Surface();
        window.getRootPane().setOpaque(false);
        JComponent canvas = new JComponent()
        {
            @Override protected void paintComponent(Graphics graphics)
            {
                Graphics2D g = (Graphics2D) graphics.create();
                try
                {
                    long millis = System.nanoTime() / 1_000_000L;
                    if (com.sun.jna.Platform.isLinux() && weather) {
                        var settings = com.group_finity.mascot.Main.getInstance().getProperties();
                        boolean enabled = Boolean.parseBoolean(settings.getProperty(effect ? "GpuTerrain" : "GpuWeather", "true"));
                        if (!enabled) surface.layer.release();
                        else if (surface.layer.paint(g, getGraphicsConfiguration(), getWidth(), getHeight(),
                                target -> render(target, millis))) return;
                    }
                    render(g, millis);
                }
                finally { g.dispose(); }
            }

            private void render(Graphics2D g, long millis) {

                    if (effect) surface.blank = !FieldPainter.paintTerrainEffect(g, getWidth(), getHeight(), millis, field.effect(), com.group_finity.mascot.BattleData.icon(field.effect().sprite()), surface.anchors);
                    else if (weather)
                    {
                        FieldPainter.paintWeather(g, getWidth(), getHeight(), millis, field.color(), field.visual());
                        FieldPainter.paintWash(g, getWidth(), getHeight(), field.tint(), field.screen());
                    }
                    else FieldPainter.paintTerrain(g, getWidth(), getHeight(), millis, field.color());
            }
        };
        canvas.setOpaque(false);
        window.setContentPane(canvas);
        window.setBounds(bounds);
        window.addNotify();
        if (!clickThrough(window)) { window.dispose(); return null; }
        window.setVisible(true);
        if (!clickThrough(window)) { window.dispose(); return null; }
        if (com.sun.jna.Platform.isWindows()) excludeFromCapture(window);
        surface.window = window;
        surface.bounds = bounds;
        surface.field = field;
        surface.weather = weather;
        surface.effect = effect;
        return surface;
    }

    /** Keeps the overlay out of screen capture so ambient lighting does not re-read the whole screen at every animation frame. */
    private static void excludeFromCapture(Window w)
    {
        try
        {
            Pointer hwnd = Native.getComponentPointer(w);
            if (hwnd != null)
                com.sun.jna.Function.getFunction("user32", "SetWindowDisplayAffinity").invokeInt(new Object[] { hwnd, 0x11 });
        }
        catch (RuntimeException | LinkageError ignored) { }
    }

    private static boolean clickThrough(Window w)
    {
        if (com.sun.jna.Platform.isLinux()) return LinuxOverlay.clickThrough(w);
        Pointer hwnd = Native.getComponentPointer(w);
        if (hwnd == null) return false;
        int mask = User32.WS_EX_LAYERED | User32.WS_EX_TRANSPARENT | User32.WS_EX_TOOLWINDOW | NO_ACTIVATE;
        int style = User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE);
        User32.INSTANCE.SetWindowLongW(hwnd, User32.GWL_EXSTYLE, style | mask);
        return (User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE) & mask) == mask;
    }
}
