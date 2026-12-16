package com.group_finity.mascot.image;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.group_finity.mascot.Main;

/**
 * Produces scaled MascotImages without blocking the manager thread.
 * Shared by mascots using the same source frame.
 * Uses a background thread for GDI-heavy NativeImage construction.
 * Respects the Filter setting from settings.properties (bicubic or nearest).
 */
public class ScalableNativeImage
{
    // Finer 2% buckets make the continuous scale lerp visible without
    // enlarging the bounded worker queue or the two-entry native image cache.
    private static final double ROUND = 50.0;
    private static final int MAX_PENDING_SCALES = 2;

    private static final ExecutorService WORKER =
        Executors.newSingleThreadExecutor( r -> {
            Thread t = new Thread( r, "ScaleWorker" );
            t.setDaemon( true );
            return t;
        } );

    private final MascotImage  source;
    private final String       imageSet;
    // A tiny immutable cache keeps adjacent scale buckets available when clones
    // use different sizes or an animation changes size back and forth.
    private volatile CachedEntry[] ready = new CachedEntry[ 0 ];

    // At most one worker task per source frame, with two pending *distinct* scale
    // buckets. Superseded requests are discarded before they reach the GDI queue;
    // previously every changing scale enqueued another expensive native bitmap.
    private final Object buildLock = new Object( );
    private final ArrayDeque<ScaleRequest> pending = new ArrayDeque<>( MAX_PENDING_SCALES );
    private ScaleRequest buildingRequest;
    private boolean workerScheduled;

    // Full-resolution source PNG (premultiplied + mirrored to match this frame), loaded once on
    // the worker thread the first time a scaled frame is built. Lets dynamic resizing rasterize
    // straight from the source instead of upscaling the already-(globalScaling)-shrunk bitmap.
    private volatile java.awt.image.BufferedImage nativeSource = null;
    private volatile boolean                      nativeSourceLoaded = false;

    public ScalableNativeImage( MascotImage source )
    {
        this( source, null );
    }

    public ScalableNativeImage( MascotImage source, String imageSet )
    {
        this.source   = source;
        this.imageSet = imageSet;
    }

    public MascotImage getSource( ) { return source; }

    /** Shared bucket rule for foreground scaling and background prewarming. */
    public static double quantizeScale( double scale )
    {
        return Math.round( scale * ROUND ) / ROUND;
    }

    /**
     * Opt-in foreground resize for small animated sprites. Every pose uses the
     * same current scale, never a previously cached size or a different pose.
     * Quantize to the nearest output pixel instead of a 2% scale bucket.
     * Keep the existing two-entry cache and do not queue speculative work.
     */
    public MascotImage getExact( double scale )
    {
        final BufferedImage src = source.getBufferedImage( );
        if( src == null || !Double.isFinite( scale ) ) return source;
        final int dimension = Math.max( src.getWidth( ), src.getHeight( ) );
        final double rounded = Math.max( 1, Math.round( scale * dimension ) ) / (double) dimension;
        if( rounded == 1.0 ) return source;
        for( CachedEntry entry : ready )
            if( entry.scale == rounded ) return entry.image;

        final String filterProp = imageSet != null
            ? Main.getInstance( ).getProperties( ).getProperty( "Filter.imageset." + imageSet,
                Main.getInstance( ).getProperties( ).getProperty( "Filter", "false" ) )
            : Main.getInstance( ).getProperties( ).getProperty( "Filter", "false" );
        final Object interpolation = filterProp.equalsIgnoreCase( "bicubic" )
            ? RenderingHints.VALUE_INTERPOLATION_BICUBIC
            : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR;
        final int w = Math.max( 1, (int) Math.round( src.getWidth( ) * rounded ) );
        final int h = Math.max( 1, (int) Math.round( src.getHeight( ) * rounded ) );
        BufferedImage drawSrc = loadNativeSource( );
        if( drawSrc == null ) drawSrc = src;
        final BufferedImage scaled = new BufferedImage( w, h, BufferedImage.TYPE_INT_ARGB_PRE );
        final Graphics2D g = scaled.createGraphics( );
        try
        {
            g.setRenderingHint( RenderingHints.KEY_INTERPOLATION, interpolation );
            g.drawImage( drawSrc, 0, 0, w, h, null );
        }
        finally { g.dispose( ); }
        final Point center = source.getCenter( );
        final MascotImage result = new MascotImage( scaled, new Point(
            (int) Math.round( center.x * rounded ), (int) Math.round( center.y * rounded ) ), source.getLightRgb(),
            source.usesStraightAlpha() );
        synchronized( buildLock )
        {
            for( CachedEntry entry : ready )
                if( entry.scale == rounded ) return entry.image;
            CachedEntry[] old = ready;
            ready = old.length == 0
                ? new CachedEntry[] { new CachedEntry( rounded, result ) }
                : new CachedEntry[] { new CachedEntry( rounded, result ), old[ 0 ] };
        }
        return result;
    }

    /** True only when this exact scale bucket has finished building. */
    public boolean hasScale( double scale )
    {
        final double rounded = quantizeScale( scale );
        for( CachedEntry entry : ready )
            if( entry.scale == rounded ) return true;
        return false;
    }

    public MascotImage get( double scale )
    {
        double rounded = quantizeScale( scale );
        CachedEntry[] cached = ready;
        for( CachedEntry entry : cached )
            if( entry.scale == rounded ) return entry.image;

        if( source.getBufferedImage( ) == null )
            return closestReady( cached, rounded );

        synchronized( buildLock )
        {
            // A build may have completed while the caller read the settings.
            for( CachedEntry entry : ready )
                if( entry.scale == rounded ) return entry.image;

            boolean alreadyQueued = buildingRequest != null && buildingRequest.scale == rounded;
            if( !alreadyQueued )
                for( ScaleRequest request : pending )
                    if( request.scale == rounded ) { alreadyQueued = true; break; }

            if( !alreadyQueued )
            {
                // Only consult settings for a *new* request, not for every
                // mascot tick while its scale is waiting in the worker queue.
                final String filterProp = imageSet != null
                    ? Main.getInstance( ).getProperties( ).getProperty( "Filter.imageset." + imageSet,
                        Main.getInstance( ).getProperties( ).getProperty( "Filter", "false" ) )
                    : Main.getInstance( ).getProperties( ).getProperty( "Filter", "false" );
                final Object interpolation = filterProp.equalsIgnoreCase( "bicubic" )
                    ? RenderingHints.VALUE_INTERPOLATION_BICUBIC
                    : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR;
                if( pending.size( ) == MAX_PENDING_SCALES ) pending.removeFirst( );
                pending.addLast( new ScaleRequest( rounded, interpolation ) );
            }
            if( !workerScheduled )
            {
                workerScheduled = true;
                WORKER.execute( this::buildNext );
            }
        }
        // A clone may have requested a different size while our image was
        // building. Pick the closest completed size, not the newest one.
        return closestReady( ready, rounded );
    }

    private static MascotImage closestReady( CachedEntry[] entries, double scale )
    {
        CachedEntry best = null;
        for( CachedEntry entry : entries )
            if( best == null || Math.abs( entry.scale - scale ) < Math.abs( best.scale - scale ) )
                best = entry;
        return best == null ? null : best.image;
    }

    private void buildNext( )
    {
        final ScaleRequest request;
        synchronized( buildLock )
        {
            request = pending.pollFirst( );
            buildingRequest = request;
        }

        try
        {
            if( request != null )
            {
                final double finalScale = request.scale;
                final BufferedImage src = source.getBufferedImage( );
                final Point center = source.getCenter( );

                // Match the old anchor and output dimensions, but draw pixels directly
                // from the original PNG where available (avoids double resampling).
                int w = Math.max( 1, (int) Math.round( src.getWidth( ) * finalScale ) );
                int h = Math.max( 1, (int) Math.round( src.getHeight( ) * finalScale ) );
                BufferedImage drawSrc = loadNativeSource( );
                if( drawSrc == null ) drawSrc = src;

                BufferedImage scaled = new BufferedImage( w, h, BufferedImage.TYPE_INT_ARGB_PRE );
                Graphics2D g = scaled.createGraphics( );
                try
                {
                    g.setRenderingHint( RenderingHints.KEY_INTERPOLATION, request.interpolation );
                    g.drawImage( drawSrc, 0, 0, w, h, null );
                }
                finally { g.dispose( ); }

                Point newCenter = new Point(
                    (int) Math.round( center.x * finalScale ),
                    (int) Math.round( center.y * finalScale ) );
                MascotImage result = new MascotImage( scaled, newCenter, source.getLightRgb(), source.usesStraightAlpha() );
                synchronized( buildLock )
                {
                    CachedEntry[] old = ready;
                    ready = old.length == 0
                        ? new CachedEntry[] { new CachedEntry( finalScale, result ) }
                        : new CachedEntry[] { new CachedEntry( finalScale, result ), old[ 0 ] };
                }
            }
        }
        catch( Exception e ) { /* leave the previous cached image available */ }
        finally
        {
            synchronized( buildLock )
            {
                buildingRequest = null;
                if( !pending.isEmpty( ) )
                    WORKER.execute( this::buildNext ); // next turn in the shared queue, fairly
                else
                    workerScheduled = false;
            }
        }
    }

    /**
     * Load the full-resolution source PNG for this frame once, premultiplied by the current
     * Opacity and mirrored to match a right-facing (flipped) frame, so it composites identically
     * to the globalScaling-baked bitmap — only at higher resolution. Runs on the worker thread.
     * Returns null (and is not retried) when there is no on-disk source or the read fails, in
     * which case the caller falls back to resampling the baked bitmap.
     */
    private synchronized BufferedImage loadNativeSource( )
    {
        if( nativeSourceLoaded )
            return nativeSource;

        try
        {
            final java.nio.file.Path path = source.getSourcePath( );
            if( path != null )
            {
                final double opacity = Double.parseDouble(
                    Main.getInstance( ).getProperties( ).getProperty( "Opacity", "1.0" ) );
                BufferedImage raw = SpriteTint.read( path );
                if( raw != null )
                {
                    BufferedImage pm = ImagePairLoader.premultiply( raw, opacity );
                    nativeSource = source.isSourceFlipped( ) ? ImagePairLoader.flip( pm ) : pm;
                }
            }
        }
        catch( Exception e )
        {
            nativeSource = null;
        }
        nativeSourceLoaded = true;
        return nativeSource;
    }

    private static class CachedEntry
    {
        final double      scale;
        final MascotImage image;
        CachedEntry( double s, MascotImage i ) { scale = s; image = i; }
    }

    private static class ScaleRequest
    {
        final double scale;
        final Object interpolation;
        ScaleRequest( double s, Object i ) { scale = s; interpolation = i; }
    }
}
