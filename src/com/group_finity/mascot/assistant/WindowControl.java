package com.group_finity.mascot.assistant;

import java.awt.Rectangle;
import java.util.List;

/**
 * Native operations on other applications' windows. Closing sends the normal window close request. The Windows backend lives in src_win and is found
 * by name, so other platforms simply report "not available".
 */
public interface WindowControl
{
    /** A top-level window the user could reasonably mean. */
    final class Info
    {
        public final long handle;
        public final String title;
        public final Rectangle bounds;
        public final boolean minimized;
        public final boolean maximized;

        public Info( final long handle, final String title, final Rectangle bounds, final boolean minimized )
        {
            this( handle, title, bounds, minimized, false );
        }

        public Info( final long handle, final String title, final Rectangle bounds, final boolean minimized, final boolean maximized )
        {
            this.handle = handle;
            this.title = title;
            this.bounds = bounds;
            this.minimized = minimized;
            this.maximized = maximized;
        }
    }

    record Selection(Info window, long owner) { }

    enum Op { FOCUS, MINIMIZE, MAXIMIZE, RESTORE, LEFT, RIGHT, TOP, BOTTOM, CENTER }

    /** Visible, titled, user-facing windows (never this app's own windows, taskbar or desktop). */
    List<Info> list();

    /** Apply the operation; false if the system refused it. */
    boolean apply( Info window, Op op );

    /** Fresh state of one window, or null once it no longer exists. */
    Info current( long handle );

    /** Move the window's top-left corner to (x, y), keeping its size. False if it is gone. */
    boolean moveTo( Info window, int x, int y );

    /** Work areas of all monitors in Win32 coordinates (the same space as window bounds), left to right. */
    default List<Rectangle> monitors() { return List.of(); }

    /** Move and resize the window to {@code r}. False if it is gone. */
    default boolean place( final Info window, final Rectangle r ) { return moveTo( window, r.x, r.y ); }

    /** Bring the window to the front and give it keyboard focus. False if refused. */
    default boolean foreground( final Info window ) { return apply( window, Op.FOCUS ); }

    /** Title of the window that has keyboard focus now, or null. */
    default String foregroundTitle() { return null; }

    /** The currently focused external window, if it can be targeted. */
    default Info focusedWindow() { return null; }

    /** A snapshot that stays tied to the same native window across a focus change. */
    default Selection focusedSelection()
    {
        Info focused = focusedWindow();
        if (focused == null) return null;
        long owner = identity(focused.handle);
        return owner == 0 ? null : new Selection(focused, owner);
    }

    /** Stable owner identity used to reject a recycled handle. Zero means invalid. */
    default long identity(long handle) { return current(handle) == null ? 0 : handle; }

    /** Send a graceful close request. Only exposed by the explicit XML close operation. */
    default boolean close(Info window) { return false; }

    default boolean moveBetweenMonitors(Info window, Rectangle from, Rectangle to)
    {
        return place(window, AgentLayout.toMonitor(window.bounds, from, to));
    }

    /** The backend for this platform, or null when there is none. */
    static WindowControl get() { return com.group_finity.mascot.DesktopServices.CURRENT.windows(); }

    static WindowControl windowsBackend()
    {
        try
        {
            return (WindowControl) Class.forName( "com.group_finity.mascot.win.WindowsWindowControl" )
                .getDeclaredConstructor().newInstance();
        }
        catch( final Throwable t ) { return null; }
    }
}
