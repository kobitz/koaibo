package com.group_finity.mascot.win;

import com.group_finity.mascot.Main;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.WindowSurface;
import com.group_finity.mascot.environment.Environment;
import com.group_finity.mascot.win.jna.Dwmapi;
import com.group_finity.mascot.win.jna.Gdi32;
import com.group_finity.mascot.win.jna.MONITORINFO;
import com.group_finity.mascot.win.jna.RECT;
import com.group_finity.mascot.win.jna.User32;
import com.sun.jna.ptr.ByteByReference;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.LongByReference;

import java.util.logging.*;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 *
 * PERFORMANCE OPTIMIZATIONS:
 *
 *  1. Shared EnumWindows scan on a background WindowScanner daemon (decoupled from the
 *     tick, June 2026): one scan publishes an immutable snapshot all mascots read, instead
 *     of each running their own scan (12 mascots → 1 EnumWindows). Off-tick, so a slow scan
 *     under load (CPU spike + window churn) can't stall rendering — mascots read ≤~40ms-stale.
 *
 *  2. Per-window work (DwmGetWindowAttribute, IsZoomed, IsIconic, GetWindowTextW,
 *     GetWindowLongW) done once per window per tick in the shared scan, not per mascot.
 *
 *  3. Thread-confined reusable RECT/LongByReference for the scan loop — no per-window
 *     allocation of native structs.
 *
 *  4. Area object pool in allIEAreas: existing Area instances recycled across ticks.
 *
 *  5. ieCache bounded LRU (max 256) prevents unbounded growth over long sessions.
 *
 *  6. IE_SCAN_INTERVAL = 1 is affordable now that cost is O(windows), not
 *     O(windows × mascots).
 */
public class WindowsEnvironment extends Environment
{
    // ── Shared (static) state ────────────────────────────────────────────────

    // LRU-bounded isIE() result cache (TRUE entries only).
    // FALSE results are never cached so newly-created windows get a fresh check each tick.
    private static final int IE_CACHE_MAX = 256;
    private static final LinkedHashMap<Pointer, Boolean> ieCache =
        new LinkedHashMap<Pointer, Boolean>( IE_CACHE_MAX, 0.75f, true )
        {
            @Override
            protected boolean removeEldestEntry( java.util.Map.Entry<Pointer, Boolean> eldest )
            {
                return size( ) > IE_CACHE_MAX;
            }
        };

    private static volatile com.group_finity.mascot.config.WindowInteractionRules interactionRules;

    private static final Logger log = Logger.getLogger( Environment.class.getName( ) );

    private enum IEResult { INVALID, NOT_IE, IE_OUT_OF_BOUNDS, IE }

    // ── Shared scan snapshot ──────────────────────────────────────────────────
    // Decoupled from the tick (June 2026): a background WindowScanner daemon runs the
    // EnumWindows walk on its own cadence and publishes an IMMUTABLE Snapshot via the
    // single volatile below, so a slow scan (CPU spike + window churn) can never delay
    // the animation tick. Mascots read snapshot once into a local on the manager thread —
    // four parallel lists captured atomically, so a mid-tick republish can't tear them.
    private static final class Snapshot
    {
        final List<Pointer>   handles;
        final List<Rectangle> rects;
        final List<IEResult>  viability;
        final List<Integer>   exStyles;
        final List<Rectangle> occluders;
        final Map<Rectangle, String> videoIds;
        Snapshot(List<Pointer> h, List<Rectangle> r, List<IEResult> v, List<Integer> e,
                 List<Rectangle> occluders, Map<Rectangle, String> videoIds)
        {
            handles = h; rects = r; viability = v; exStyles = e;
            this.occluders = occluders;
            this.videoIds = videoIds;
        }
        static final Snapshot EMPTY = new Snapshot(List.of(), List.of(), List.of(), List.of(), List.of(), Map.of());
    }
    private static volatile Snapshot snapshot = Snapshot.EMPTY;

    // Background scanner. Started idempotently from Manager.tick via ensureScanner().
    private static volatile boolean scannerStarted = false;
    private static final long SCAN_INTERVAL_MS = 40;   // ~25Hz; self-paces slower when a scan is slow

    /**
     * Set of monitor rectangles (rcMonitor bounds) that have a fullscreen
     * application covering them this tick. Populated in beginTick().
     * Used by getWorkAreaRect() to return full-screen bounds instead of
     * the work area (which excludes the taskbar) when a fullscreen app is present.
     */
    private static volatile Set<Rectangle> fullscreenMonitors = Set.of( );

    /** True while a fullscreen application covers the monitor with these bounds (the same test that lowers the floor). */
    public static boolean isFullscreen( final Rectangle monitorBounds )
    {
        return fullscreenMonitors.contains( monitorBounds );
    }

    /** How long a monitor stays "fullscreen" after the scan last saw a fullscreen window on it. */
    private static final long FULLSCREEN_HOLD_MS = 1500;
    /** monitor rect -> last time a fullscreen window was seen on it. Scanner thread only. */
    private static final java.util.Map<Rectangle, Long> fsLastSeenMs = new java.util.HashMap<>( );

    // Reusable native structs — manager thread only (single-threaded tick loop).
    private static final RECT            reuseOut   = new RECT( );
    private static final RECT            reuseIn    = new RECT( );
    private static final LongByReference reuseFlags = new LongByReference( );

    /** Nanoseconds spent in the raw EnumWindows native walk on the last scan.
     *  Read by Manager's tick watchdog (informational now that the scan is off-tick).
     *  Single writer (the scanner thread), benign read elsewhere. */
    public static volatile long lastEnumWindowsNs = 0L;

    /**
     * Idempotent: start the background window-scanner daemon. Called every tick from
     * Manager (cheap volatile check after the first). The first call runs one scan
     * synchronously so the very first tick already has a populated snapshot, then hands
     * off to the daemon. Decouples the EnumWindows walk from the animation tick — a slow
     * scan under load no longer stalls rendering; mascots just read a ≤~40ms-stale snapshot.
     */
    public static void ensureScanner( )
    {
        if( scannerStarted ) return;
        startScanner( );
    }

    private static synchronized void startScanner( )
    {
        if( scannerStarted ) return;
        try { runScan( ); } catch( Throwable t ) { /* best-effort first populate */ }
        final Thread t = new Thread( WindowsEnvironment::scanLoop, "WindowScanner" );
        t.setDaemon( true );
        t.start( );
        scannerStarted = true;
    }

    /** Monitor table maintained on the scanner thread so the tick thread never has to call
     *  MonitorFromPoint/GetMonitorInfo/SystemParametersInfo itself: those user32 calls blocked
     *  the tick for ~3 s while the Swing thread held the desktop inside UpdateLayeredWindow
     *  (watchdog dump, Nov 2026). Empty until the first refresh -> callers fall back to native. */
    private static volatile com.group_finity.mascot.environment.MonitorWorkAreaSelection.Monitor[] monitorTable =
        new com.group_finity.mascot.environment.MonitorWorkAreaSelection.Monitor[ 0 ];
    private static long lastMonitorRefreshMs = 0;
    private static final long MONITOR_REFRESH_MS = 1000;

    private static void refreshMonitorTable( )
    {
        final long now = System.currentTimeMillis( );
        if( now - lastMonitorRefreshMs < MONITOR_REFRESH_MS ) return;
        lastMonitorRefreshMs = now;
        final List<com.group_finity.mascot.environment.MonitorWorkAreaSelection.Monitor> out = new ArrayList<>( 4 );
        final User32.MONITORENUMPROC cb = ( hMon, hdc, rc, data ) ->
        {
            final com.group_finity.mascot.win.jna.MONITORINFO mi = new com.group_finity.mascot.win.jna.MONITORINFO( );
            mi.cbSize = new NativeLong( mi.size( ) );
            mi.write( );
            if( User32.INSTANCE.GetMonitorInfoW( hMon, mi ) )
            {
                mi.read( );
                out.add( new com.group_finity.mascot.environment.MonitorWorkAreaSelection.Monitor(
                    new Rectangle( mi.rcMonitor.left, mi.rcMonitor.top,
                        mi.rcMonitor.right - mi.rcMonitor.left, mi.rcMonitor.bottom - mi.rcMonitor.top ),
                    new Rectangle( mi.rcWork.left, mi.rcWork.top,
                        mi.rcWork.right - mi.rcWork.left, mi.rcWork.bottom - mi.rcWork.top ) ) );
            }
            return true;
        };
        if( User32.INSTANCE.EnumDisplayMonitors( null, null, cb, null ) && !out.isEmpty( ) )
            monitorTable = out.toArray( new com.group_finity.mascot.environment.MonitorWorkAreaSelection.Monitor[ 0 ] );
    }

    /** Pure-Java work-area lookup from the cached table; null if the table isn't populated. */
    private static Rectangle cachedWorkArea( final Point p )
    {
        return com.group_finity.mascot.environment.MonitorWorkAreaSelection.select(
            monitorTable, fullscreenMonitors, p );
    }

    private static void scanLoop( )
    {
        while( true )
        {
            try { refreshMonitorTable( ); }
            catch( Throwable th ) { log.log( Level.FINE, "monitor refresh error", th ); }
            try { runScan( ); }
            catch( Throwable th ) { log.log( Level.FINE, "window scan error", th ); }
            // Fixed pause between scans → self-pacing: a 200ms scan under load simply
            // yields a lower scan rate that tick, never a stalled tick.
            try { Thread.sleep( SCAN_INTERVAL_MS ); }
            catch( InterruptedException e ) { Thread.currentThread( ).interrupt( ); return; }
        }
    }

    /** Cheap Java-side prefilter for fullscreen detection. Most visible windows
     *  cannot possibly cover a monitor, so avoid calling GetClassNameW, DWM,
     *  MonitorFromPoint and GetMonitorInfoW for those windows at 25 scans/sec.
     *  With no monitor table yet, conservatively run the original checks. */
    private static boolean couldCoverMonitor( final Rectangle r )
    {
        final com.group_finity.mascot.environment.MonitorWorkAreaSelection.Monitor[] monitors = monitorTable;
        if( monitors.length == 0 ) return true;
        for( final com.group_finity.mascot.environment.MonitorWorkAreaSelection.Monitor info : monitors )
        {
            final Rectangle m = info.full();
            if( r.x <= m.x + 1 && r.y <= m.y + 1
                    && (long) r.x + r.width >= (long) m.x + m.width - 1
                    && (long) r.y + r.height >= (long) m.y + m.height - 1 )
                return true;
        }
        return false;
    }

    /** True when nothing behind this window shows through it. Some apps (Claude's desktop app among
     *  them) set WS_EX_LAYERED on a solid window, so that style alone does not mean see-through. */
    private static boolean coversBehind( final Pointer window, final int exStyle )
    {
        if( ( exStyle & User32.WS_EX_TRANSPARENT ) != 0 ) return false;
        if( ( exStyle & User32.WS_EX_LAYERED ) == 0 ) return true;
        final IntByReference key = new IntByReference( ), flags = new IntByReference( );
        final ByteByReference alpha = new ByteByReference( );
        return User32.INSTANCE.GetLayeredWindowAttributes( window, key, alpha, flags ) != 0
            && isSolidLayer( flags.getValue( ), alpha.getValue( ) );
    }

    /** Uniform full opacity and no colour key, which would punch holes in the window. */
    static boolean isSolidLayer( final int flags, final byte alpha )
    {
        return ( flags & User32.LWA_COLORKEY ) == 0 && ( flags & User32.LWA_ALPHA ) != 0 && ( alpha & 0xFF ) == 255;
    }

    /** The shared EnumWindows scan. Runs only on the scanner thread (and once, synchronously,
     *  on first ensureScanner()), so its reusable native structs stay single-threaded. */
    private static void runScan( )
    {
        final List<Pointer>   handles   = new ArrayList<>( 64 );
        final List<Rectangle> rects     = new ArrayList<>( 64 );
        final List<IEResult>  viability = new ArrayList<>( 64 );
        final List<Integer>   exStyles  = new ArrayList<>( 64 );

        final List<Rectangle> occluders = new ArrayList<>(64);
        final long enumStartNs = System.nanoTime();
        final Pointer region = Gdi32.INSTANCE.CreateRectRgn( 0, 0, 0, 0 );
        try
        {
            User32.INSTANCE.EnumWindows( ( ie, data ) ->
            {
                if( User32.INSTANCE.IsWindowVisible( ie ) == 0 )
                    return true;

                // Only the scanner uses the reusable RECTs and region during enumeration.
                Rectangle r = getIERectReuse( ie, region );
                handles.add( ie );
                rects.add( r );
                int ex = User32.INSTANCE.GetWindowLongW(ie, User32.GWL_EXSTYLE);
                boolean minimized = User32.INSTANCE.IsIconic(ie) != 0;
                reuseFlags.setValue(0);
                long result = Dwmapi.INSTANCE.DwmGetWindowAttribute(ie, Dwmapi.DWMWA_CLOAKED, reuseFlags, 8).longValue();
                boolean cloaked = result == 0 && reuseFlags.getValue() != 0;
                boolean unavailable = result != 0x80070057 && (result != 0 || cloaked);
                viability.add(computeViabilityReuse(ie, r, minimized, unavailable));
                exStyles.add(ex);
                occluders.add(!cloaked && !minimized && coversBehind(ie, ex) ? r : null);
                return true;
            }, null );
        }
        finally
        {
            if( region != null )
                Gdi32.INSTANCE.DeleteObject( region );
        }
        lastEnumWindowsNs = System.nanoTime() - enumStartNs;

        // Detect which monitors have a fullscreen application this tick.
        // A window is fullscreen if it covers the full monitor bounds (rcMonitor)
        // and is not a shell/desktop window.
        final Set<Rectangle> fsMonitors = new HashSet<>( );
        final char[] fullscreenClass = new char[ 256 ];
        for( int i = 0; i < handles.size( ); i++ )
        {
            final Pointer hwnd = handles.get( i );
            // Skip synthetic sentinels
            if( com.sun.jna.Pointer.createConstant( -1L ).equals( hwnd ) ) continue;
            // Fullscreen means "this window covers the whole monitor, taskbar area included" (checked
            // below) -- whatever kind of window it is: a game, a video player, or a browser in
            // F11 / video fullscreen (browsers keep their normal window style, which is why the old
            // WS_POPUP requirement missed them). A normal maximized window stops at the taskbar, so
            // it never matches. Click-through / tool / no-activate overlays and cloaked windows are excluded.
            final Rectangle wr = rects.get( i );
            if( wr == null || wr.width <= 0 || wr.height <= 0 ) continue;
            if( !couldCoverMonitor( wr ) ) continue;
            final int ex = exStyles.get( i );
            if( ( ex & ( User32.WS_EX_TRANSPARENT | User32.WS_EX_TOOLWINDOW | 0x08000000 /*WS_EX_NOACTIVATE*/ ) ) != 0 ) continue;
            if( occluders.get(i) == null
                && User32.INSTANCE.IsIconic( hwnd ) != 0 ) continue;
            // Skip shell/desktop windows that always cover the monitor
            final int length = User32.INSTANCE.GetClassNameW( hwnd, fullscreenClass, fullscreenClass.length );
            final String className = new String( fullscreenClass, 0, length ).trim( );
            if( className.equals( "Progman" )       // desktop
             || className.equals( "WorkerW" )        // desktop wallpaper worker
             || className.equals( "Shell_TrayWnd" )  // taskbar
             || className.equals( "Shell_SecondaryTrayWnd" ) // secondary taskbar
             || className.equals( "DV2ControlHost" ) // start menu
             || className.equals( "Windows.UI.Core.CoreWindow" ) ) // UWP shell chrome
                continue;
            // Cloaked windows can still have monitor-sized bounds.
            reuseFlags.setValue( 0 );
            final NativeLong cloakRes = Dwmapi.INSTANCE.DwmGetWindowAttribute( hwnd, Dwmapi.DWMWA_CLOAKED, reuseFlags, 8 );
            if( cloakRes.longValue( ) == 0 && reuseFlags.getValue( ) != 0 ) continue;
            // Find which monitor this window belongs to
            final com.group_finity.mascot.win.jna.POINT.ByValue pt2 =
                new com.group_finity.mascot.win.jna.POINT.ByValue( );
            pt2.x = wr.x + wr.width / 2;
            pt2.y = wr.y + wr.height / 2;
            final Pointer hMon = User32.INSTANCE.MonitorFromPoint( pt2, 2 );
            if( hMon == null || hMon.equals( com.sun.jna.Pointer.NULL ) ) continue;
            final com.group_finity.mascot.win.jna.MONITORINFO mi =
                new com.group_finity.mascot.win.jna.MONITORINFO( );
            mi.cbSize = new NativeLong( mi.size( ) );
            mi.write( );
            if( !User32.INSTANCE.GetMonitorInfoW( hMon, mi ) ) continue;
            mi.read( );
            final Rectangle monRect = new Rectangle(
                mi.rcMonitor.left, mi.rcMonitor.top,
                mi.rcMonitor.right - mi.rcMonitor.left,
                mi.rcMonitor.bottom - mi.rcMonitor.top );
            // Window must cover the full monitor bounds (1px tolerance).
            if( wr.x     <= monRect.x     + 1 &&
                wr.y     <= monRect.y     + 1 &&
                wr.x + wr.width  >= monRect.x + monRect.width  - 1 &&
                wr.y + wr.height >= monRect.y + monRect.height - 1 )
            {
                fsMonitors.add( monRect );
            }
        }
        // (published once, below)

        // Browser fullscreen (F11 / video fullscreen) needs no help from the browser extension: the
        // browser window then covers the whole monitor and is caught by the loop above like any
        // other fullscreen application.

        // Publish ONCE, as an immutable set, with a short hold. Two bugs lived here (Nov 2026):
        // (1) the set was published and then mutated by the browser merge above, so the tick
        //     thread could read a monitor as "not fullscreen" for an instant and the floor would
        //     jump from the monitor bottom to the taskbar top (mascots hopped onto the taskbar),
        //     and a HashSet mutated during a concurrent read is not safe anyway;
        // (2) any one-scan blip (window briefly non-popup during a fullscreen transition, a
        //     missed enumeration) had the same effect. Keeping a monitor "fullscreen" for
        //     FULLSCREEN_HOLD_MS after it was last seen absorbs those; leaving fullscreen is
        //     delayed by that much, which is harmless.
        final long nowMs = System.currentTimeMillis( );
        for( final Rectangle fm : fsMonitors ) fsLastSeenMs.put( fm, nowMs );
        fsLastSeenMs.values( ).removeIf( t -> nowMs - t > FULLSCREEN_HOLD_MS );
        final Set<Rectangle> newFs = Set.copyOf( fsLastSeenMs.keySet( ) );
        if( !newFs.equals( fullscreenMonitors ) )
            log.fine( "[Fullscreen] monitors now fullscreen: " + newFs );   // transitions only; FINE to keep the log quiet
        fullscreenMonitors = newFs;
        // Place each video in front of its browser, below real windows that cover the browser.
        Map<Rectangle, String> videoIds = Map.of();
        var server = com.group_finity.mascot.VideoAreaServer.getInstance();
        if (server != null)
        {
            var videos = server.getSyntheticAreasById();
            if (!videos.isEmpty())
            {
                final Map<Rectangle, String> ids = new java.util.IdentityHashMap<>();
                final char[] classBuffer = new char[128];
                for (var video : videos.entrySet())
                {
                    Rectangle bounds = video.getValue();
                    if (onFullscreenMonitor(bounds, newFs)) continue;
                    int owner = -1;
                    for (int i = 0; i < handles.size(); i++)
                    {
                        Rectangle host = occluders.get(i);
                        if (host == null || !host.contains(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2))
                            continue;
                        int length = User32.INSTANCE.GetClassNameW(handles.get(i), classBuffer, classBuffer.length);
                        String name = new String(classBuffer, 0, length);
                        if (!name.equals("MozillaWindowClass") && !name.equals("Chrome_WidgetWin_1")) continue;
                        if (owner < 0) owner = i;
                        if (host.contains(bounds)) { owner = i; break; }
                    }
                    if (owner >= 0)
                    {
                        handles.add(owner, VIDEO_HANDLE);
                        rects.add(owner, bounds);
                        viability.add(owner, IEResult.IE);
                        exStyles.add(owner, 0);
                        occluders.add(owner, null);
                        ids.put(bounds, video.getKey());
                    }
                }
                videoIds = ids;
            }
        }

        // Publish atomically so geometry, z-order and visibility stay paired for a tick.
        snapshot = new Snapshot(handles, rects, viability, exStyles, occluders, videoIds);
    }

    /** True when a video-tracker strip sits on a fullscreen monitor: there the screen's own
     *  floor/ceiling/walls are the workspace, so the video's edges must not add surfaces. */
    private static boolean onFullscreenMonitor( final Rectangle r, final Set<Rectangle> fs )
    {
        if( fs.isEmpty( ) ) return false;
        final int cx = r.x + r.width / 2, cy = r.y + r.height / 2;
        for( final Rectangle m : fs ) if( m.contains( cx, cy ) ) return true;
        return false;
    }

    // ── isIE / viability ─────────────────────────────────────────────────────

    private static boolean isIE( final Pointer ie )
    {
        final Boolean cached = ieCache.get( ie );
        if( Boolean.TRUE.equals( cached ) )
            return true;

        final char[] title = new char[ 1024 ];
        final int titleLength = User32.INSTANCE.GetWindowTextW( ie, title, 1024 );
        final String ieTitle = new String( title, 0, titleLength );

        var rules = interactionRules;
        if (rules == null) {
            rules = com.group_finity.mascot.config.WindowInteractionRules.read(Main.getInstance().getProperties());
            interactionRules = rules;
        }
        if (!rules.accepts(ieTitle)) return false;
        ieCache.put(ie, true);
        return true;
    }

    private static IEResult computeViabilityReuse(final Pointer ie, final Rectangle r,
                                                   boolean minimized, boolean unavailable)
    {
        if (unavailable) return IEResult.NOT_IE;

        if( User32.INSTANCE.IsZoomed( ie ) != 0 )
            return IEResult.INVALID;

        if( !minimized && isIE( ie ) )
        {
            if( r != null && r.intersects( getScreenRect( ) ) )
                return IEResult.IE;
            return IEResult.IE_OUT_OF_BOUNDS;
        }

        return IEResult.NOT_IE;
    }

    /** Allocating viability check — kept for the restoreAllIEs fallback path only. */
    private static IEResult isViableIE( final Pointer ie )
    {
        if( User32.INSTANCE.IsWindowVisible( ie ) == 0 )
            return IEResult.NOT_IE;

        LongByReference flagsRef = new LongByReference( );
        NativeLong result = Dwmapi.INSTANCE.DwmGetWindowAttribute(
            ie, Dwmapi.DWMWA_CLOAKED, flagsRef, 8 );
        if( result.longValue( ) != 0x80070057 &&
            ( result.longValue( ) != 0 || flagsRef.getValue( ) != 0 ) )
            return IEResult.NOT_IE;

        if( User32.INSTANCE.IsZoomed( ie ) != 0 )
            return IEResult.INVALID;

        if( isIE( ie ) && User32.INSTANCE.IsIconic( ie ) == 0 )
        {
            Rectangle r = getIERect( ie );
            if( r != null && r.intersects( getScreenRect( ) ) )
                return IEResult.IE;
            return IEResult.IE_OUT_OF_BOUNDS;
        }

        return IEResult.NOT_IE;
    }

    // ── Window geometry ───────────────────────────────────────────────────────

    /** Uses scanner-owned scratch resources. Returns a fresh Rectangle. */
    private static Rectangle getIERectReuse( final Pointer ie, final Pointer region )
    {
        User32.INSTANCE.GetWindowRect( ie, reuseOut );
        if( region == null || User32.INSTANCE.GetWindowRgn( ie, region ) == User32.ERROR
            || Gdi32.INSTANCE.GetRgnBox( region, reuseIn ) == User32.ERROR )
        {
            reuseIn.left   = 0;
            reuseIn.top    = 0;
            reuseIn.right  = reuseOut.right  - reuseOut.left;
            reuseIn.bottom = reuseOut.bottom - reuseOut.top;
        }
        return new Rectangle(
            reuseOut.left + reuseIn.left,
            reuseOut.top  + reuseIn.top,
            reuseIn.Width( ),
            reuseIn.Height( ) );
    }

    /** Allocating version — for one-off calls outside the shared scan. */
    private static Rectangle getIERect( final Pointer ie )
    {
        final RECT out = new RECT( );
        User32.INSTANCE.GetWindowRect( ie, out );
        final RECT in = new RECT( );
        if( getWindowRgnBox( ie, in ) == User32.ERROR )
        {
            in.left   = 0;
            in.top    = 0;
            in.right  = out.right  - out.left;
            in.bottom = out.bottom - out.top;
        }
        return new Rectangle( out.left + in.left, out.top + in.top,
                               in.Width( ), in.Height( ) );
    }

    private static int getWindowRgnBox( final Pointer window, final RECT rect )
    {
        Pointer hRgn = Gdi32.INSTANCE.CreateRectRgn( 0, 0, 0, 0 );
        try
        {
            if( User32.INSTANCE.GetWindowRgn( window, hRgn ) == User32.ERROR )
                return User32.ERROR;
            Gdi32.INSTANCE.GetRgnBox( hRgn, rect );
            return 1;
        }
        finally
        {
            Gdi32.INSTANCE.DeleteObject( hRgn );
        }
    }

    private static boolean moveIE( final Pointer ie, final Rectangle rect )
    {
        if( ie == null ) return false;
        final RECT out = new RECT( );
        User32.INSTANCE.GetWindowRect( ie, out );
        final RECT in = new RECT( );
        if( getWindowRgnBox( ie, in ) == User32.ERROR )
        {
            in.left = 0; in.top = 0;
            in.right  = out.right  - out.left;
            in.bottom = out.bottom - out.top;
        }
        User32.INSTANCE.MoveWindow( ie,
            rect.x - in.left, rect.y - in.top,
            rect.width  + out.Width()  - in.Width(),
            rect.height + out.Height() - in.Height(),
            1 );
        return true;
    }

    private static void restoreAllIEs( )
    {
        User32.INSTANCE.EnumWindows( new User32.WNDENUMPROC( )
        {
            int offset = 25;
            @Override
            public boolean callback( Pointer ie, Pointer data )
            {
                if( isViableIE( ie ) == IEResult.IE_OUT_OF_BOUNDS )
                {
                    final RECT wa   = new RECT( );
                    User32.INSTANCE.SystemParametersInfoW( User32.SPI_GETWORKAREA, 0, wa, 0 );
                    final RECT rect = new RECT( );
                    User32.INSTANCE.GetWindowRect( ie, rect );
                    rect.OffsetRect( wa.left + offset - rect.left,
                                     wa.top  + offset - rect.top );
                    User32.INSTANCE.MoveWindow( ie, rect.left, rect.top,
                                                rect.Width( ), rect.Height( ), 1 );
                    User32.INSTANCE.BringWindowToTop( ie );
                    offset += 25;
                }
                return true;
            }
        }, null );
    }

    // ── Per-instance state ────────────────────────────────────────────────────

    private static final Pointer VIDEO_HANDLE = Pointer.createConstant(-1L);
    private final Area missingIE = new Area();
    private Area activeIE = missingIE;
    private final Map<Object, WindowSurface> surfaces = new HashMap<>();
    /** Rect of the synthetic IE that won the last nearest-IE selection, or null. */
    private java.awt.Rectangle synthActiveRect = null;
    private final Area workArea  = new Area( );

    private Pointer activeIEobject = null;
    private String activeVideoId;
    private boolean activeIELocked = false;

    // Reused across ticks — Area objects recycled, not re-allocated.
    private final List<Area> allIEAreas = new ArrayList<>( );


    // ── Mascot collision boxes ────────────────────────────────────────────────
    /** HWND per mascot window, looked up once (weak keys, so disposed windows drop out). */
    private static final java.util.Map<java.awt.Component, Pointer> mascotHwnd =
        java.util.Collections.synchronizedMap( new java.util.WeakHashMap<>( ) );

    @Override
    public boolean isObscuredByWindow( final java.awt.Component mascotWindow, final Rectangle r )
    {
        if( mascotWindow == null || r == null || r.isEmpty( ) ) return false;
        // Native.getComponentPointer goes through JAWT and needs the AWT lock, which the Swing
        // EDT holds for whole seconds while it repaints a translucent window (watchdog dump,
        // Nov 2026) — so never call it on the tick thread more than once per window.
        Pointer me = mascotHwnd.get( mascotWindow );
        if( me == null )
        {
            if( !mascotWindow.isDisplayable( ) ) return false;
            me = com.sun.jna.Native.getComponentPointer( mascotWindow );
            if( me == null ) return false;
            mascotHwnd.put( mascotWindow, me );
        }
        final Snapshot snap = snapshot;
        final List<Pointer> hs = snap.handles;
        int idx = -1;
        for( int i = 0; i < hs.size( ); i++ )
            if( me.equals( hs.get( i ) ) ) { idx = i; break; }
        if( idx < 0 ) return false;                  // not enumerated (hidden) — leave collision alone
        for( int j = 0; j < idx; j++ )               // z-ordered, topmost first
        {
            final IEResult v = snap.viability.get( j );
            if( v != IEResult.IE && v != IEResult.INVALID ) continue;   // INVALID = maximized
            final Rectangle wr = snap.rects.get( j );
            if( wr != null && wr.contains( r ) ) return true;
        }
        return false;
    }

    private static boolean isCollisionHandle( final Pointer p )
    {
        return p != null && Pointer.nativeValue( p ) <= com.group_finity.mascot.environment.CollisionRegistry.HANDLE_BASE;
    }

    private static boolean isSyntheticHandle( final Pointer p )
    {
        return isCollisionHandle( p ) || VIDEO_HANDLE.equals( p );
    }

    /** Fresh (this-tick) rectangle of the collision box a pseudo-handle refers to, or null. */
    private static Rectangle collisionRect( final Pointer p )
    {
        final Rectangle r = com.group_finity.mascot.environment.CollisionRegistry.get( com.group_finity.mascot.environment.CollisionRegistry.idFromHandleValue( Pointer.nativeValue( p ) ) );
        return r == null ? null : new Rectangle( r );
    }

    // ── Per-mascot window selection ───────────────────────────────────────────

    private void updateSurfaces(Point anchor, boolean lookRight, Snapshot snap)
    {
        Rectangle mascotScreen = null;
        for (Rectangle screen : screenRects.values())
            if (screen.contains(anchor)) { mascotScreen = screen; break; }
        if (mascotScreen == null) mascotScreen = getScreenRect();

        List<Rectangle> covers = snap.occluders;
        boolean carried = com.group_finity.mascot.assistant.AgentCarry.anyCarried();
        if (carried)
        {
            covers = new ArrayList<>(covers);
            for (int i = 0; i < covers.size(); i++)
                if (isCarriedByMe(snap.handles.get(i))) covers.set(i, null);
        }
        for (Area area : allIEAreas) area.setVisible(false);
        allIEAreas.clear();
        for (int i = 0; i < snap.handles.size(); i++)
        {
            Pointer hwnd = snap.handles.get(i);
            Rectangle bounds = snap.rects.get(i);
            if (snap.viability.get(i) != IEResult.IE || !bounds.intersects(mascotScreen)
                || (carried && isCarriedByMe(hwnd))) continue;
            Object key = VIDEO_HANDLE.equals(hwnd) ? snap.videoIds.get(bounds) : hwnd;
            WindowSurface area = surfaces.computeIfAbsent(key, unused -> new WindowSurface());
            area.update(bounds, covers, i);
            allIEAreas.add(area);
        }
        for (var collision : com.group_finity.mascot.environment.CollisionRegistry.all().entrySet())
        {
            if (!com.group_finity.mascot.environment.CollisionRegistry.canCollide(ownerId, collision.getKey())
                || !collision.getValue().bounds().intersects(mascotScreen)) continue;
            Pointer hwnd = Pointer.createConstant(com.group_finity.mascot.environment.CollisionRegistry.handleValueFor(collision.getKey()));
            WindowSurface area = surfaces.computeIfAbsent(hwnd, unused -> new WindowSurface());
            area.updateMascot(collision.getValue());
            allIEAreas.add(area);
        }
        surfaces.values().removeIf(area -> !area.isVisible());

        Area selected = contactArea(anchor, lookRight);
        if (selected == null) selected = nearestArea(anchor);
        activeIE = selected == null ? missingIE : selected;
        activeIEobject = null;
        activeVideoId = null;
        if (selected != null)
            for (var entry : surfaces.entrySet())
                if (entry.getValue() == selected)
                {
                    if (entry.getKey() instanceof Pointer hwnd) activeIEobject = hwnd;
                    else
                    {
                        activeIEobject = VIDEO_HANDLE;
                        activeVideoId = (String) entry.getKey();
                    }
                    break;
                }
    }

    private Area contactArea(Point anchor, boolean lookRight)
    {
        return WindowSurface.findContact(allIEAreas, anchor, lookRight);
    }

    private final Point floorSample = new Point();

    private Area nearestArea(Point anchor)
    {
        Area floor = null, nearest = null;
        long bestDistance = Long.MAX_VALUE;
        for (int i = 0; i < allIEAreas.size(); i++)
        {
            Area area = allIEAreas.get(i);
            floorSample.setLocation(Math.max(area.getLeft(), Math.min(anchor.x, area.getRight() - 1)), area.getTop());
            if (!area.getTopBorder().isOn(floorSample)) continue;
            if (anchor.x >= area.getLeft() - 4 && anchor.x <= area.getRight() + 4
                && area.getTop() <= anchor.y)
            {
                if (floor == null || area.getTop() > floor.getTop()) floor = area;
                continue;
            }
            int dx = Math.max(area.getLeft() - anchor.x, Math.max(0, anchor.x - area.getRight()));
            int dy = Math.max(area.getTop() - anchor.y, Math.max(0, anchor.y - area.getBottom()));
            long distance = (long) dx * dx + (long) dy * dy;
            if (distance < bestDistance) { bestDistance = distance; nearest = area; }
        }
        return floor != null ? floor : nearest;
    }

    /**
     * The attached window's current IE-rect from the background snapshot — NO native call, so it
     * can't block the tick on a hung/unresponsive window. (The per-mascot env-phase stall we saw:
     * getIERect's GetWindowRect/GetWindowRgn on a frozen window — e.g. a browser tab mid-load —
     * blocking ~1s on the manager thread, charged to whichever mascot was on that window.) The
     * shared scan already publishes every visible window's IE-rect ~25Hz, so a lookup is exact and
     * ≤~40ms stale, consistent with findNearestIEFromSnapshot. Returns null if the window is no
     * longer in the snapshot (closed/minimized → mascot stops tracking it), matching getIERect's
     * "window gone" semantics. Fresh Rectangle, so callers can't alias the snapshot's copy.
     */
    private static Rectangle rectFromSnapshot( final Pointer hwnd, final Snapshot snap )
    {
        if( hwnd == null ) return null;
        final List<Pointer>   h    = snap.handles;
        final List<Rectangle> r    = snap.rects;
        for( int i = 0; i < h.size( ); i++ )
            if( hwnd.equals( h.get( i ) ) )
                return new Rectangle( r.get( i ) );
        return null;
    }

    private boolean isCarriedByMe( final Pointer h )
    {
        return com.group_finity.mascot.assistant.AgentCarry.isCarriedBy( Pointer.nativeValue( h ), ownerId );
    }

    @Override
    public void tickForMascot(Point anchor)
    {
        tickForMascot(anchor, true);
    }

    @Override
    public void tickForMascot(Point anchor, boolean lookRight)
    {
        super.tick();
        workArea.set(getWorkAreaRect(anchor));
        final Snapshot snap = snapshot;
        if (activeIELocked)
        {
            Rectangle bounds = isCollisionHandle(activeIEobject) ? collisionRect(activeIEobject)
                : activeIEobject == null || VIDEO_HANDLE.equals(activeIEobject) || isCarriedByMe(activeIEobject)
                    ? null : rectFromSnapshot(activeIEobject, snap);
            if (bounds != null)
            {
                activeIE.setVisible(bounds.intersects(getScreen().toRectangle()));
                activeIE.set(bounds);
            }
            return;
        }
        missingIE.setVisible(false);
        updateSurfaces(anchor, lookRight, snap);
    }

    @Override
    public Area getActiveIE(Point anchor, boolean lookRight)
    {
        if (activeIELocked) return activeIE;
        Area contact = contactArea(anchor, lookRight);
        return contact == null ? activeIE : contact;
    }

    @Override
    public List<Area> getContactAreas()
    {
        return activeIELocked ? List.of(activeIE) : allIEAreas;
    }

    @Override public void lockActiveIE( )   { activeIELocked = true;  }
    @Override public void unlockActiveIE( ) { activeIELocked = false; }

    // ── Environment overrides ─────────────────────────────────────────────────

    @Override public void dispose( ) { }

    private static void minimizeIE( final Pointer ie )
    {
        if( ie == null || isSyntheticHandle( ie ) )
            return;

        User32.INSTANCE.ShowWindow( ie, 6 );   // SW_MINIMIZE
    }

    @Override
    public void minimizeActiveIE( )
    {
        minimizeIE( activeIEobject );
    }

    @Override
    public void moveActiveIE( final Point point )
    {
        if( activeIEobject == null || isSyntheticHandle( activeIEobject ) ) return;
        final int w = activeIE.getWidth( );
        final int h = activeIE.getHeight( );
        moveIE( activeIEobject, new Rectangle( point.x, point.y, w, h ) );
        activeIE.set( new Rectangle( point.x, point.y, w, h ) );
    }

    @Override public void restoreIE( )     { restoreAllIEs( );  }
    @Override public Area getWorkArea( )   { return workArea;   }
    @Override public Area getActiveIE( )   { return activeIE;   }
    @Override public List<Area> getAllIE( ) { return allIEAreas; }

    @Override
    public String getActiveIETitle( )
    {
        if( activeIEobject == null ) return "";
        if( isCollisionHandle( activeIEobject ) ) return "Mascot";
        if( VIDEO_HANDLE.equals( activeIEobject ) )
            return activeVideoId == null ? "Video Area" : activeVideoId.replaceFirst("_(top|bottom|left|right)$", "");
        final char[] title = new char[ 1024 ];
        final int len = User32.INSTANCE.GetWindowTextW( activeIEobject, title, 1024 );
        return new String( title, 0, len );
    }

    @Override
    public String getForegroundWindowTitle( )
    {
        try
        {
            final Pointer hwnd = User32.INSTANCE.GetForegroundWindow( );
            if( hwnd == null ) return "";
            final char[] title = new char[ 1024 ];
            final int len = User32.INSTANCE.GetWindowTextW( hwnd, title, 1024 );
            return new String( title, 0, len );
        }
        catch( final Exception e ) { return ""; }
    }

    private static Rectangle getWorkAreaRect( final Point mascotPos )
    {
        final Rectangle cached = cachedWorkArea( mascotPos );
        if( cached != null ) return new Rectangle( cached );
        try
        {
            final com.group_finity.mascot.win.jna.POINT.ByValue pt =
                new com.group_finity.mascot.win.jna.POINT.ByValue( );
            pt.x = mascotPos.x;
            pt.y = mascotPos.y;
            final Pointer hMonitor = User32.INSTANCE.MonitorFromPoint( pt, 2 );
            if( hMonitor != null && !hMonitor.equals( Pointer.NULL ) )
            {
                final com.group_finity.mascot.win.jna.MONITORINFO mi =
                    new com.group_finity.mascot.win.jna.MONITORINFO( );
                mi.cbSize = new NativeLong( mi.size( ) );
                mi.write( );
                if( User32.INSTANCE.GetMonitorInfoW( hMonitor, mi ) )
                {
                    mi.read( );
                    final Rectangle monRect = new Rectangle(
                        mi.rcMonitor.left, mi.rcMonitor.top,
                        mi.rcMonitor.right  - mi.rcMonitor.left,
                        mi.rcMonitor.bottom - mi.rcMonitor.top );

                    // If a fullscreen app is covering this monitor, treat the
                    // full monitor bounds as the work area so the taskbar is
                    // ignored and the floor sits at the real bottom of the screen.
                    if( fullscreenMonitors.contains( monRect ) )
                        return monRect;

                    boolean isPrimary = ( mi.dwFlags.intValue( ) & 1 ) != 0;
                    if( isPrimary )
                    {
                        final RECT rect = new RECT( );
                        User32.INSTANCE.SystemParametersInfoW( User32.SPI_GETWORKAREA, 0, rect, 0 );
                        return new Rectangle( rect.left, rect.top,
                                              rect.right - rect.left, rect.bottom - rect.top );
                    }
                    return new Rectangle(
                        mi.rcWork.left, mi.rcWork.top,
                        mi.rcWork.right - mi.rcWork.left, mi.rcWork.bottom - mi.rcWork.top );
                }
            }
        }
        catch( Exception e ) { /* fall through */ }

        final RECT rect = new RECT( );
        User32.INSTANCE.SystemParametersInfoW( User32.SPI_GETWORKAREA, 0, rect, 0 );
        return new Rectangle( rect.left, rect.top,
                               rect.right - rect.left, rect.bottom - rect.top );
    }

    @Override
    public void refreshCache( )
    {
        ieCache.clear( );
        interactionRules = null;
    }
}
