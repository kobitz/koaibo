package com.group_finity.mascot.environment;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Process-wide registry of "Collision" rectangles. A mascot with Collision enabled publishes
 * the screen-space bounds of its non-transparent pixels each tick; other mascots' environments
 * treat those rectangles like windows (IEs). Rectangles are never mutated after publishing.
 */
public final class CollisionRegistry
{
    private CollisionRegistry( ) { }

    /** Minimum alpha (0-255) for a pixel to count as solid (~10%). */
    public static final int ALPHA_MIN = 26;

    /** Pseudo window-handle values at or below this encode a mascot id (see {@link #idFromHandleValue}). */
    public static final long HANDLE_BASE = -1000L;

    public record Surface(Rectangle bounds, SpriteOutline outline) { }

    private static final Map<Integer, Surface> SURFACES = new ConcurrentHashMap<>( );
    private static final java.util.Set<Integer> AIRBORNE = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, Object> NON_COLLIDING_GROUPS = new ConcurrentHashMap<>();
    private static final Map<BufferedImage, Rectangle> BOUNDS_CACHE =
        Collections.synchronizedMap( new WeakHashMap<BufferedImage, Rectangle>( ) );
    private static final Map<BufferedImage, SpriteOutline> OUTLINE_CACHE =
        Collections.synchronizedMap(new WeakHashMap<>());
    private static final Rectangle NONE = new Rectangle( 0, 0, 0, 0 );

    public static void publish( final int mascotId, final Rectangle r )
    {
        publish(mascotId, r, null);
    }

    public static void publish(int mascotId, Rectangle bounds, SpriteOutline outline)
    {
        if (bounds == null || bounds.isEmpty()) SURFACES.remove(mascotId);
        else SURFACES.put(mascotId, new Surface(new Rectangle(bounds), outline));
    }

    /** Keep the same painted silhouette while a drag translates the sprite. */
    public static void move(int mascotId, int dx, int dy)
    {
        if (dx == 0 && dy == 0) return;
        SURFACES.computeIfPresent(mascotId, (id, surface) -> {
            Rectangle bounds = new Rectangle(surface.bounds());
            bounds.translate(dx, dy);
            return new Surface(bounds, surface.outline());
        });
    }

    public static void remove( final int mascotId ) { SURFACES.remove( mascotId ); }

    /** Members with the same temporary group token can still collide with all other mascots. */
    public static void joinNonCollidingGroup(int mascotId, Object group) {
        NON_COLLIDING_GROUPS.put(mascotId, group);
    }

    public static void leaveNonCollidingGroup(int mascotId, Object group) {
        NON_COLLIDING_GROUPS.remove(mascotId, group);
    }

    public static void setAirborne(int mascotId, boolean airborne) {
        if (airborne) AIRBORNE.add(mascotId);
        else AIRBORNE.remove(mascotId);
    }

    public static boolean canCollide(int receiver, int other) {
        if (receiver == other || AIRBORNE.contains(receiver) != AIRBORNE.contains(other)) return false;
        Object group = NON_COLLIDING_GROUPS.get(receiver);
        return group == null || group != NON_COLLIDING_GROUPS.get(other);
    }

    /** Live view. Published bounds are immutable by convention. */
    public static Map<Integer, Surface> all() { return SURFACES; }

    public static Surface surface(int mascotId) { return SURFACES.get(mascotId); }

    public static Rectangle get(final int mascotId) {
        Surface surface = SURFACES.get(mascotId);
        return surface == null ? null : surface.bounds();
    }

    public static SpriteOutline cachedOutline(BufferedImage image, Rectangle opaque)
    {
        return OUTLINE_CACHE.computeIfAbsent(image, sprite -> new SpriteOutline(sprite, opaque));
    }

    public static long handleValueFor( final int mascotId ) { return HANDLE_BASE - mascotId; }

    /** @return the mascot id encoded in a pseudo-handle value, or -1 if it isn't one. */
    public static int idFromHandleValue( final long v )
    {
        return v <= HANDLE_BASE ? (int) ( HANDLE_BASE - v ) : -1;
    }

    /** Opaque bounds of {@code img}, cached per image instance. Null if fully transparent. */
    public static Rectangle cachedOpaqueBounds( final BufferedImage img )
    {
        if( img == null ) return null;
        Rectangle r = BOUNDS_CACHE.get( img );
        if( r == null )
        {
            r = opaqueBounds( img, ALPHA_MIN );
            if( r == null ) r = NONE;
            BOUNDS_CACHE.put( img, r );
        }
        return r == NONE ? null : r;
    }

    /**
     * Smallest rectangle (image pixel coordinates) containing every pixel whose alpha is
     * at least {@code alphaMin}; null if there is none.
     */
    public static Rectangle opaqueBounds( final BufferedImage img, final int alphaMin )
    {
        final int w = img.getWidth( ), h = img.getHeight( );
        final int[] row = new int[ w ];
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for( int y = 0; y < h; y++ )
        {
            img.getRGB( 0, y, w, 1, row, 0, w );
            int first = -1, last = -1;
            for( int x = 0; x < w; x++ )
            {
                if( ( row[ x ] >>> 24 ) >= alphaMin )
                {
                    if( first < 0 ) first = x;
                    last = x;
                }
            }
            if( first >= 0 )
            {
                if( y < minY ) minY = y;
                maxY = y;
                if( first < minX ) minX = first;
                if( last > maxX ) maxX = last;
            }
        }
        if( maxX < 0 ) return null;
        return new Rectangle( minX, minY, maxX - minX + 1, maxY - minY + 1 );
    }
}
