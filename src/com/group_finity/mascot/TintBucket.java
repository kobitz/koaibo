package com.group_finity.mascot;

/**
 * Quantized tint used as a cache key. Two tints in the same bucket share one composite, so a window
 * that already shows one never needs to be repainted for the other.
 */
final class TintBucket
{
    private TintBucket() { }

    /** Nearest 8 per colour channel. */
    static int color( final int rgb )
    {
        final int r = Math.round( ( ( rgb >> 16 ) & 255 ) / 8f ) * 8;
        final int g = Math.round( ( ( rgb >> 8 ) & 255 ) / 8f ) * 8;
        final int b = Math.round( ( rgb & 255 ) / 8f ) * 8;
        return ( r << 16 ) | ( g << 8 ) | b;
    }

    /** Nearest 4 of 255 alpha steps. */
    static int alpha( final float opacity )
    {
        final int alpha = Math.max( 0, Math.min( 255, Math.round( opacity * 255 ) ) );
        return ( alpha / 4 ) * 4;
    }

    static long of( final int rgb, final float opacity )
    {
        return ( (long) color( rgb ) << 8 ) | alpha( opacity );
    }
}
