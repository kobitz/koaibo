package com.group_finity.mascot.effect;

import com.group_finity.mascot.win.jna.User32;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;

/**
 * Stacking helper for windows that must sit in front of the desktop and inactive windows but behind the window the
 * user is working in. Windows only; callers check {@link com.sun.jna.Platform#isWindows()} first.
 */
public final class ZOrder
{
    private static final int SWP_NOSIZE = 0x0001, SWP_NOMOVE = 0x0002, SWP_NOACTIVATE = 0x0010, WS_EX_TOPMOST = 0x0008;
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
        User32.INSTANCE.SetWindowPos(hwnd, anchor, 0, 0, 0, 0, SWP_NOSIZE | SWP_NOMOVE | SWP_NOACTIVATE);
        return true;
    }

    /**
     * Puts {@code hwnd} at the top of the topmost windows, above the taskbar, without activating it. The taskbar
     * re-raises itself whenever another window is clicked, so a tint that must stay over it calls this every tick.
     */
    public static void raiseTopmost(Pointer hwnd)
    {
        if (hwnd != null) User32.INSTANCE.SetWindowPos(hwnd, Pointer.createConstant(-1L), 0, 0, 0, 0, SWP_NOSIZE | SWP_NOMOVE | SWP_NOACTIVATE);
    }

    /** {@link #placeBehind(Pointer, Pointer)} for a Swing window against the current active window. */
    public static void placeBehindActive(java.awt.Window window)
    {
        if (!com.sun.jna.Platform.isWindows() || java.awt.GraphicsEnvironment.isHeadless()) return;
        placeBehind(Native.getComponentPointer(window), activeWindow());
    }
}
