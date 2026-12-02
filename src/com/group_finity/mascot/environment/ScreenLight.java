package com.group_finity.mascot.environment;

import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Ambient Lighting light source: the average colour of each monitor, sampled a few times a second on
 * one daemon thread. Local only (a screen grab shrunk to a coarse pixel grid; nothing is stored
 * or sent). The thread sleeps while nobody has asked for a colour in the last few seconds, so it
 * costs nothing when Ambient Lighting is off. Protected (DRM) video usually captures as black.
 */
public final class ScreenLight
{
    private static final Logger log = Logger.getLogger( ScreenLight.class.getName( ) );

    // Respond quickly to lighting changes, but cap screen-capture duty cycle:
    // Robot reads each full monitor even though we only retain a 32x18 average.
    // Fast captures update roughly 4-6 times/second; expensive captures back off
    // so Ambient Lighting cannot saturate the desktop compositor.
    private static final long   MIN_PERIOD_MS = 150;
    private static final long   IDLE_MS   = 5000;   // stop sampling when nobody asked for this long
    private static final int    GRID_X = 32, GRID_Y = 18;

    private static final class Sample
    {
        final Rectangle bounds; final int rgb;
        Sample( Rectangle b, int rgb ) { this.bounds = b; this.rgb = rgb; }
    }

    private static volatile Sample[] samples = new Sample[ 0 ];
    private static volatile long lastAskMs = 0;
    private static Thread thread;

    private ScreenLight( ) { }

    /** Average RGB (0xRRGGBB) of the monitor containing the point, or -1 when unknown. */
    public static int rgbAt( final int x, final int y )
    {
        lastAskMs = System.currentTimeMillis( );
        ensureStarted( );
        for( final Sample s : samples )
            if( s.bounds.contains( x, y ) ) return s.rgb;
        return -1;
    }

    private static synchronized void ensureStarted( )
    {
        if( thread != null && thread.isAlive( ) ) return;
        thread = new Thread( ScreenLight::loop, "ScreenLight" );
        thread.setDaemon( true );
        thread.setPriority( Thread.MIN_PRIORITY );
        thread.start( );
    }

    private static void loop( )
    {
        // Only this worker accesses the map. Keeping each Robot across samples
        // avoids recreating native capture resources every half-second.
        final Map<GraphicsDevice, Robot> robots = new IdentityHashMap<>( );
        try
        {
            // An unavailable screen capture must not keep this worker alive
            // forever after Ambient Lighting is switched off.
            while( System.currentTimeMillis( ) - lastAskMs < IDLE_MS )
            {
                final long scanStartNs = System.nanoTime( );
                try { samples = scan( robots ); }
                catch( Throwable t )
                {
                    // A display may have been disconnected or reconfigured.
                    // Retry next time with fresh native capture handles.
                    robots.clear( );
                    log.fine( "[ScreenLight] scan failed: " + t );
                    samples = new Sample[ 0 ];
                }
                final long captureMs = Math.max( 0L, ( System.nanoTime( ) - scanStartNs ) / 1_000_000L );
                Thread.sleep( samplePauseMs( captureMs ) );
            }
        }
        catch( InterruptedException e ) { Thread.currentThread( ).interrupt( ); }
        finally { samples = new Sample[ 0 ]; }
    }

    /** Minimum pause between scans, with at most ~1/3 time spent capturing. */
    static long samplePauseMs( final long captureMs )
    {
        return Math.max( MIN_PERIOD_MS, Math.min( 2000L, Math.max( 0L, captureMs ) * 2L ) );
    }

    private static Sample[] scan( final Map<GraphicsDevice, Robot> robots ) throws Exception
    {
        if( GraphicsEnvironment.isHeadless( ) ) return new Sample[ 0 ];
        final GraphicsDevice[] devs = GraphicsEnvironment.getLocalGraphicsEnvironment( ).getScreenDevices( );
        robots.keySet( ).retainAll( Arrays.asList( devs ) ); // drop unplugged monitors
        final Sample[] out = new Sample[ devs.length ];
        int n = 0;
        for( final GraphicsDevice d : devs )
        {
            final Rectangle b = d.getDefaultConfiguration( ).getBounds( );
            Robot robot = robots.get( d );
            if( robot == null )
            {
                robot = new Robot( d );
                robots.put( d, robot );
            }
            final BufferedImage img = robot.createScreenCapture( b );
            long r = 0, g = 0, bl = 0; int c = 0;
            try
            {
                final int w = img.getWidth( ), h = img.getHeight( );
                for( int gy = 0; gy < GRID_Y; gy++ )
                    for( int gx = 0; gx < GRID_X; gx++ )
                    {
                        final int p = img.getRGB( ( gx * 2 + 1 ) * w / ( GRID_X * 2 ), ( gy * 2 + 1 ) * h / ( GRID_Y * 2 ) );
                        r += ( p >> 16 ) & 255; g += ( p >> 8 ) & 255; bl += p & 255; c++;
                    }
            }
            finally { img.flush( ); }
            out[ n++ ] = new Sample( b, ( (int) ( r / c ) << 16 ) | ( (int) ( g / c ) << 8 ) | (int) ( bl / c ) );
        }
        return n == out.length ? out : java.util.Arrays.copyOf( out, n );
    }
}
