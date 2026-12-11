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
import com.sun.jna.WString;
import com.group_finity.mascot.win.jna.User32;

/**
 * Shows the current terrain as a tint over the taskbar and the current weather as particles on the desktop
 * layer, behind every app window and the desktop icons, so weather is only seen with everything minimized.
 * Windows only; elsewhere and when headless this does nothing. All windows are click-through and live on the EDT.
 */
public final class FieldOverlay
{
    private static final Logger LOG = Logger.getLogger(FieldOverlay.class.getName());
    private static final int NO_ACTIVATE = 0x08000000;
    private static final int MAX_SCREENS = 8;
    /** Thickness of the line shown instead of the tint when the taskbar is hidden or a fullscreen application is up. */
    public static final int LINE = 2;
    private static Timer timer;
    private static boolean desktopWarned;
    private static final Map<String, Surface> surfaces = new HashMap<>();
    private static int tick;
    private static volatile List<Pointer> raiseTargets = List.of();
    private static Thread raiser;

    /**
     * The taskbar puts itself back on top of other topmost windows whenever the stacking changes, which hid the tint for
     * a frame. A thread keeps the tint above it every few milliseconds, faster than a frame, so the gap is not seen.
     */
    private static void startRaiser()
    {
        if (raiser != null) return;
        raiser = new Thread(() ->
        {
            while (true)
            {
                List<Pointer> targets = raiseTargets;
                for (Pointer hwnd : targets) ZOrder.raiseTopmost(hwnd);
                try { Thread.sleep(targets.isEmpty() ? 100 : 6); } catch (InterruptedException stop) { return; }
            }
        }, "FieldOverlay-raise");
        raiser.setDaemon(true);
        raiser.start();
    }
    private static long failedUntil;
    private static Pointer lastActive;

    private FieldOverlay() { }

    private static final class Surface
    {
        JWindow window;
        Rectangle bounds;
        FieldBook.Field field;
        boolean weather;
    }

    /** Starts watching the shared field state. Safe to call from any thread, any number of times. */
    public static void ensureStarted()
    {
        if (!com.sun.jna.Platform.isWindows() || GraphicsEnvironment.isHeadless()) return;
        EventQueue.invokeLater(() ->
        {
            if (timer != null) return;
            startRaiser();
            timer = new Timer(50, e -> update());
            timer.setCoalesce(true);
            timer.start();
        });
    }

    /** The strip of a screen the taskbar occupies: its largest inset, or a thin bottom strip when auto-hidden. */
    public static Rectangle taskbarStrip(Rectangle screen, Insets insets)
    {
        int top = insets.top, left = insets.left, bottom = insets.bottom, right = insets.right;
        int max = Math.max(Math.max(top, bottom), Math.max(left, right));
        if (max <= 0) return new Rectangle(screen.x, screen.y + screen.height - LINE, screen.width, LINE);
        if (max == bottom) return new Rectangle(screen.x, screen.y + screen.height - bottom, screen.width, bottom);
        if (max == top) return new Rectangle(screen.x, screen.y, screen.width, top);
        if (max == left) return new Rectangle(screen.x, screen.y, left, screen.height);
        return new Rectangle(screen.x + screen.width - right, screen.y, right, screen.height);
    }

    private static void update()
    {
        try
        {
            long now = System.nanoTime();
            var weather = BattleField.SHARED.weather(now);
            var terrain = BattleField.SHARED.terrain(now);
            List<GraphicsConfiguration> list = new ArrayList<>();
            if (weather != null || terrain != null)
                for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
                    if (list.size() < MAX_SCREENS) list.add(device.getDefaultConfiguration());
            Map<String, Rectangle> wanted = new HashMap<>();
            Map<String, FieldBook.Field> wantedField = new HashMap<>();
            for (int i = 0; i < list.size(); i++)
            {
                Rectangle screen = list.get(i).getBounds();
                if (terrain != null)
                {
                    // A fullscreen application hides the taskbar, so the tint drops to the same thin line as an auto-hidden taskbar.
                    boolean fullscreen = com.group_finity.mascot.win.WindowsEnvironment.isFullscreen(screen);
                    wanted.put("t" + i, taskbarStrip(screen, fullscreen ? new Insets(0, 0, 0, 0) : Toolkit.getDefaultToolkit().getScreenInsets(list.get(i))));
                    wantedField.put("t" + i, terrain.field());
                }
                if (weather != null)
                {
                    // Weather never covers the whole monitor: a window the size of the monitor is treated like a fullscreen
                    // application, which disturbs the taskbar. It covers the area above the taskbar and stops a pixel short of the edge.
                    Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(list.get(i));
                    Rectangle area = new Rectangle(screen.x + insets.left, screen.y + insets.top,
                        screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom);
                    if (area.width >= screen.width) area.width = screen.width - 1;
                    if (area.height >= screen.height) area.height = screen.height - 1;
                    wanted.put("w" + i, area);
                    wantedField.put("w" + i, weather.field());
                }
            }
            for (var it = surfaces.entrySet().iterator(); it.hasNext(); )
            {
                var entry = it.next();
                Rectangle target = wanted.get(entry.getKey());
                if (target == null || !target.equals(entry.getValue().bounds) || wantedField.get(entry.getKey()) != entry.getValue().field)
                {
                    entry.getValue().window.dispose();
                    it.remove();
                }
            }
            for (var entry : wanted.entrySet())
                if (!surfaces.containsKey(entry.getKey()) && (!entry.getKey().startsWith("w") || now >= failedUntil))
                {
                    Surface s = open(entry.getValue(), wantedField.get(entry.getKey()), entry.getKey().startsWith("w"));
                    if (s != null) surfaces.put(entry.getKey(), s);
                }
            tick++;
            // Weather stays directly behind the active window: re-stack whenever focus moves, and now and then regardless.
            Pointer active = ZOrder.activeWindow();
            boolean moved = !java.util.Objects.equals(active, lastActive) || tick % 100 == 0;
            lastActive = active;
            if (moved) for (Surface s : surfaces.values()) if (s.weather) sendToDesktop(s.window, active);
            List<Pointer> tints = new ArrayList<>();
            for (Surface s : surfaces.values())
            {
                if (!s.weather) tints.add(Native.getComponentPointer(s.window));
                s.window.getContentPane().repaint();
            }
            raiseTargets = List.copyOf(tints);
        }
        catch (RuntimeException | LinkageError e)
        {
            LOG.warning("Weather and terrain overlay stopped: " + e);
            if (timer != null) timer.stop();
            for (Surface s : surfaces.values()) s.window.dispose();
            surfaces.clear();
        }
    }

    private static Surface open(Rectangle bounds, FieldBook.Field field, boolean weather)
    {
        if (bounds.width <= 0 || bounds.height <= 0) return null;
        JWindow window = new JWindow();
        window.setType(Window.Type.UTILITY);
        window.setFocusableWindowState(false);
        window.setAutoRequestFocus(false);
        window.setBackground(new Color(0, 0, 0, 0));
        window.setAlwaysOnTop(!weather);
        if (weather) window.setFocusableWindowState(false);
        JComponent canvas = new JComponent()
        {
            @Override protected void paintComponent(Graphics graphics)
            {
                Graphics2D g = (Graphics2D) graphics.create();
                try
                {
                    long millis = System.nanoTime() / 1_000_000L;
                    if (weather) FieldPainter.paintWeather(g, getWidth(), getHeight(), millis, field.color(), field.visual());
                    else FieldPainter.paintTerrain(g, getWidth(), getHeight(), millis, field.color());
                }
                finally { g.dispose(); }
            }
        };
        canvas.setOpaque(false);
        window.setContentPane(canvas);
        window.setBounds(bounds);
        window.addNotify();
        if (!clickThrough(window)) { window.dispose(); return null; }
        window.setVisible(true);
        if (weather && !sendToDesktop(window, ZOrder.activeWindow()))
        {
            window.dispose();
            failedUntil = System.nanoTime() + 10_000_000_000L;
            return null;
        }
        if (weather) LOG.info("Weather window placed above the desktop at " + bounds);
        clickThrough(window);
        Surface surface = new Surface();
        surface.window = window;
        surface.bounds = bounds;
        surface.field = field;
        surface.weather = weather;
        return surface;
    }

    private static boolean clickThrough(JWindow w)
    {
        Pointer hwnd = Native.getComponentPointer(w);
        if (hwnd == null) return false;
        int mask = User32.WS_EX_LAYERED | User32.WS_EX_TRANSPARENT | User32.WS_EX_TOOLWINDOW | NO_ACTIVATE;
        int style = User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE);
        User32.INSTANCE.SetWindowLongW(hwnd, User32.GWL_EXSTYLE, style | mask);
        return (User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE) & mask) == mask;
    }

    private static String className(Pointer hwnd)
    {
        char[] buffer = new char[128];
        int n = User32.INSTANCE.GetClassNameW(hwnd, buffer, buffer.length);
        return new String(buffer, 0, Math.max(0, n));
    }

    private static boolean hasChild(Pointer parent, String child)
    {
        return User32.INSTANCE.FindWindowExW(parent, null, new WString(child), null) != null;
    }

    /** Puts a weather window behind the window being worked in, or just above the desktop when none is active. */
    private static boolean sendToDesktop(JWindow window, Pointer active)
    {
        Pointer hwnd = Native.getComponentPointer(window);
        if (!ZOrder.placeBehind(hwnd, active))
        {
            if (!desktopWarned) { desktopWarned = true; LOG.warning("Weather needs the desktop window, which was not found; weather is not shown."); }
            return false;
        }
        return true;
    }
}
