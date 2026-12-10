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
    private static Timer timer;
    private static boolean desktopWarned;
    private static final Map<String, Surface> surfaces = new HashMap<>();
    private static int tick;
    private static long failedUntil;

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
        if (max <= 0) return new Rectangle(screen.x, screen.y + screen.height - 6, screen.width, 6);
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
                    wanted.put("t" + i, taskbarStrip(screen, Toolkit.getDefaultToolkit().getScreenInsets(list.get(i))));
                    wantedField.put("t" + i, terrain.field());
                }
                if (weather != null)
                {
                    wanted.put("w" + i, screen);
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
            for (Surface s : surfaces.values())
            {
                if (!s.weather && tick % 15 == 0) s.window.toFront();
                s.window.getContentPane().repaint();
            }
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
        if (weather && !sendToDesktop(window, bounds))
        {
            window.dispose();
            failedUntil = System.nanoTime() + 10_000_000_000L;
            return null;
        }
        window.setVisible(true);
        if (weather) User32.INSTANCE.SetWindowPos(Native.getComponentPointer(window), new Pointer(1), 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0010 | 0x0040);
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

    /** The window that draws the wallpaper, found the way live-wallpaper tools do, or null. */
    static Pointer wallpaperLayer()
    {
        User32 user = User32.INSTANCE;
        Pointer progman = user.FindWindowW(new WString("Progman"), null);
        if (progman == null) return null;
        // Ask Explorer to create the wallpaper WorkerW behind the icons.
        user.SendMessageTimeoutW(progman, 0x052C, new Pointer(0xD), new Pointer(0x1), 0x0, 1000, null);
        Pointer[] found = new Pointer[1];
        user.EnumWindows((hwnd, arg) ->
        {
            if (hasChild(hwnd, "SHELLDLL_DefView"))
            {
                Pointer sibling = user.FindWindowExW(null, hwnd, new WString("WorkerW"), null);
                if (sibling != null) found[0] = sibling;
            }
            return found[0] == null;
        }, null);
        if (found[0] != null) return found[0];
        Pointer child = user.FindWindowExW(progman, null, new WString("WorkerW"), null);
        return child != null ? child : progman;
    }

    private static boolean sendToDesktop(JWindow window, Rectangle bounds)
    {
        Pointer layer = wallpaperLayer();
        if (layer == null)
        {
            if (!desktopWarned) { desktopWarned = true; LOG.warning("Weather needs the desktop layer, which was not found; weather is not shown."); }
            return false;
        }
        Pointer hwnd = Native.getComponentPointer(window);
        if (hwnd == null) return false;
        com.group_finity.mascot.win.jna.RECT parent = new com.group_finity.mascot.win.jna.RECT();
        User32.INSTANCE.GetWindowRect(layer, parent);
        // SetParent returns the OLD parent, which is null for a top-level window, so its result says nothing.
        User32.INSTANCE.SetParent(hwnd, layer);
        int style = User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_STYLE);
        User32.INSTANCE.SetWindowLongW(hwnd, User32.GWL_STYLE, (style & ~0x80000000) | 0x40000000 | 0x10000000);
        User32.INSTANCE.MoveWindow(hwnd, bounds.x - parent.left, bounds.y - parent.top, bounds.width, bounds.height, 1);
        LOG.info("Weather window attached to desktop layer " + className(layer) + " at " + (bounds.x - parent.left) + "," + (bounds.y - parent.top));
        // Stay below the desktop icons when they share the same parent.
        User32.INSTANCE.SetWindowPos(hwnd, new Pointer(1), 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0010);
        return true;
    }
}
