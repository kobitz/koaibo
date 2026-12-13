package com.group_finity.mascot.effect;

import com.group_finity.mascot.win.jna.Dwmapi;
import com.group_finity.mascot.win.jna.RECT;
import com.group_finity.mascot.win.jna.User32;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.LongByReference;

/**
 * Stacking helper for windows that must sit in front of the desktop and inactive windows but behind the window the
 * user is working in. Windows only; callers check {@link com.sun.jna.Platform#isWindows()} first.
 */
public final class ZOrder
{
    private static final int SWP_NOSIZE = 0x0001, SWP_NOMOVE = 0x0002, SWP_NOACTIVATE = 0x0010, WS_EX_TOPMOST = 0x0008;
    /** Without this, restacking one Swing window can drag every other window sharing its owner along with it. */
    private static final int SWP_NOOWNERZORDER = 0x0200;
    private static final int WS_EX_NOACTIVATE = 0x08000000;
    /** A window must overlap a monitor by this much to count as being on it (maximized windows spill 8 px over). */
    private static final int ON_MONITOR = 50;
    private static Pointer lastActive;

    private ZOrder() { }

    private static String className(Pointer hwnd)
    {
        char[] buffer = new char[128];
        int n = User32.INSTANCE.GetClassNameW(hwnd, buffer, buffer.length);
        return new String(buffer, 0, Math.max(0, n));
    }

    private static boolean shell(Pointer hwnd)
    {
        String name = className(hwnd);
        return name.equals("Shell_TrayWnd") || name.equals("Shell_SecondaryTrayWnd") || name.equals("Progman") || name.equals("WorkerW")
            || name.equals("TopLevelWindowForOverflowXamlIsland") || name.equals("XamlExplorerHostIslandWindow");
    }

    private static boolean usable(Pointer hwnd)
    {
        return hwnd != null && User32.INSTANCE.IsWindowVisible(hwnd) != 0 && User32.INSTANCE.IsIconic(hwnd) == 0;
    }

    /**
     * The window the user is working in: the foreground window, or the last one before the taskbar or desktop took
     * the focus. Null when nothing usable is active (everything minimized).
     */
    public static synchronized Pointer activeWindow()
    {
        Pointer fg = User32.INSTANCE.GetForegroundWindow();
        if (fg != null && !shell(fg))
        {
            lastActive = fg;
            return usable(fg) ? fg : null;
        }
        return usable(lastActive) ? lastActive : null;
    }

    /** The top-level window that holds the desktop icons (Progman, or the WorkerW that hosts them), or null. */
    public static Pointer desktopHost()
    {
        User32 user = User32.INSTANCE;
        Pointer progman = user.FindWindowW(new WString("Progman"), null);
        Pointer[] found = new Pointer[1];
        user.EnumWindows((hwnd, arg) ->
        {
            if (user.FindWindowExW(hwnd, null, new WString("SHELLDLL_DefView"), null) != null) found[0] = hwnd;
            return found[0] == null;
        }, null);
        return found[0] != null ? found[0] : progman;
    }

    /**
     * Puts {@code hwnd} directly behind {@code active}, or directly behind the desktop icons when nothing is active.
     * Only the stacking order changes. A topmost active window already covers a normal window, so this window goes
     * to the top of the normal windows. Returns false when there was nothing to place it against.
     */
    public static boolean placeBehind(Pointer hwnd, Pointer active)
    {
        if (hwnd == null) return false;
        Pointer anchor = active;
        if (anchor != null && (User32.INSTANCE.GetWindowLongW(anchor, User32.GWL_EXSTYLE) & WS_EX_TOPMOST) != 0) anchor = Pointer.createConstant(0);
        if (anchor == null) anchor = desktopHost();
        if (anchor == null) return false;
        // Already directly behind the anchor: leave it alone. Re-stacking an unchanged window makes the compositor redraw it.
        if (active != null && anchor == active && hwnd.equals(User32.INSTANCE.GetWindow(anchor, User32.GW_HWNDNEXT))) return true;
        User32.INSTANCE.SetWindowPos(hwnd, anchor, 0, 0, 0, 0, SWP_NOSIZE | SWP_NOMOVE | SWP_NOACTIVATE | SWP_NOOWNERZORDER);
        return true;
    }

    /** Shared by the monitors in one update. Enumerate only if adjacency cannot prove placement. */
    static final class OverlayStack
    {
        private java.util.List<Pointer> windows;

        boolean keepBehindTop(Pointer weather)
        {
            return ZOrder.keepBehindTop(weather, this::windows);
        }

        private java.util.List<Pointer> windows()
        {
            if (windows == null) windows = stacking();
            return windows;
        }
    }

    /** Every top-level window, front to back. */
    public static java.util.List<Pointer> stacking()
    {
        java.util.List<Pointer> order = new java.util.ArrayList<>(256);
        User32.INSTANCE.EnumWindows((hwnd, arg) -> order.add(hwnd), null);
        return order;
    }

    /**
     * Keeps {@code weather} directly behind the highest normal window on its monitor, so the stacking is: always on
     * top windows (most mascots), that window, the weather, everything else. The window being worked in is preferred
     * when it is on this monitor, so an invisible helper window can never put the weather over it. With no normal
     * window on the monitor the weather sits above the desktop.
     *
     * @param order the current {@link #stacking()}
     * @return true when the window in front of the weather covers all of it, so there is no point redrawing it
     */
    public static boolean keepBehindTop(Pointer weather, java.util.List<Pointer> order)
    {
        return keepBehindTop(weather, () -> order);
    }

    private static boolean keepBehindTop(Pointer weather, java.util.function.Supplier<java.util.List<Pointer>> stackingOrder)
    {
        RECT area = new RECT();
        if (weather == null || User32.INSTANCE.GetWindowRect(weather, area) == 0) return false;
        int own = (int) ProcessHandle.current().pid();
        Pointer anchor = User32.INSTANCE.GetForegroundWindow();
        if (anchor == null || !normal(anchor, area) || shell(anchor)) anchor = null;
        if (anchor != null && weather.equals(User32.INSTANCE.GetWindow(anchor, User32.GW_HWNDNEXT)))
            return covers(anchor, area);
        var order = stackingOrder.get();
        if (anchor == null)
            for (Pointer hwnd : order)
                if (candidate(hwnd, area, own)) { anchor = hwnd; break; }
        int at = order.indexOf(weather);
        boolean placed;
        if (anchor != null)
        {
            int front = order.indexOf(anchor);
            placed = at > front && front >= 0;
            for (int i = front + 1; placed && i < at; i++) if (candidate(order.get(i), area, own)) placed = false;
        }
        else
        {
            placed = at >= 0;
            for (int i = 0; placed && i < at; i++)
            {
                String name = className(order.get(i));
                if ((name.equals("Progman") || name.equals("WorkerW")) && usable(order.get(i))) placed = false;
            }
        }
        // Only move when it is out of place: restacking makes the compositor redraw.
        if (!placed)
            User32.INSTANCE.SetWindowPos(weather, anchor != null ? anchor : Pointer.createConstant(0), 0, 0, 0, 0,
                SWP_NOSIZE | SWP_NOMOVE | SWP_NOACTIVATE | SWP_NOOWNERZORDER);
        return anchor != null && covers(anchor, area);
    }

    private static boolean covers(Pointer anchor, RECT area)
    {
        RECT r = new RECT();
        return User32.INSTANCE.GetWindowRect(anchor, r) != 0
            && r.left <= area.left + 2 && r.top <= area.top + 2 && r.right >= area.right - 2 && r.bottom >= area.bottom - 2;
    }

    /** Whether the window being worked in, topmost or not, covers all of {@code weather}: a fullscreen game, say. */
    public static boolean foregroundCovers(Pointer weather)
    {
        Pointer front = User32.INSTANCE.GetForegroundWindow();
        RECT area = new RECT(), r = new RECT();
        return front != null && !front.equals(weather) && !shell(front) && usable(front)
            && User32.INSTANCE.GetWindowRect(weather, area) != 0 && User32.INSTANCE.GetWindowRect(front, r) != 0
            && r.left <= area.left + 2 && r.top <= area.top + 2 && r.right >= area.right - 2 && r.bottom >= area.bottom - 2;
    }

    /** A visible, not always-on-top window that overlaps {@code area}. */
    private static boolean normal(Pointer hwnd, RECT area)
    {
        if (!usable(hwnd) || (User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE) & WS_EX_TOPMOST) != 0) return false;
        RECT r = new RECT();
        return User32.INSTANCE.GetWindowRect(hwnd, r) != 0
            && Math.min(r.right, area.right) - Math.max(r.left, area.left) >= ON_MONITOR
            && Math.min(r.bottom, area.bottom) - Math.max(r.top, area.top) >= ON_MONITOR;
    }

    /** A window that may be treated as the highest one: not ours, not the shell, not an overlay and not cloaked. */
    private static boolean candidate(Pointer hwnd, RECT area, int own)
    {
        if (!normal(hwnd, area) || shell(hwnd)) return false;
        int ex = User32.INSTANCE.GetWindowLongW(hwnd, User32.GWL_EXSTYLE);
        if ((ex & (User32.WS_EX_TRANSPARENT | User32.WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE)) != 0) return false;
        int[] pid = new int[1];
        User32.INSTANCE.GetWindowThreadProcessId(hwnd, pid);
        if (pid[0] == own) return false;
        LongByReference cloaked = new LongByReference();
        return Dwmapi.INSTANCE.DwmGetWindowAttribute(hwnd, Dwmapi.DWMWA_CLOAKED, cloaked, 8).longValue() != 0
            || cloaked.getValue() == 0;
    }

    /**
     * Puts {@code hwnd} at the top of the topmost windows without activating it, so the terrain line stays visible
     * over a fullscreen application.
     */
    public static void raiseTopmost(Pointer hwnd)
    {
        if (hwnd != null) User32.INSTANCE.SetWindowPos(hwnd, Pointer.createConstant(-1L), 0, 0, 0, 0, SWP_NOSIZE | SWP_NOMOVE | SWP_NOACTIVATE | SWP_NOOWNERZORDER);
    }

    /** {@link #placeBehind(Pointer, Pointer)} for a Swing window against the current active window. */
    public static void placeBehindActive(java.awt.Window window)
    {
        if (!com.sun.jna.Platform.isWindows() || java.awt.GraphicsEnvironment.isHeadless()) return;
        placeBehind(Native.getComponentPointer(window), activeWindow());
    }
}
