package com.group_finity.mascot;

/** Checks the quantization that decides when a tinted window needs repainting. */
public final class TintBucketTest
{
    public static void main( final String[] args )
    {
        same( true, 0x305090, .50f, 0x304F91, .50f );
        same( true, 0x305090, .50f, 0x305090, .51f );
        same( false, 0x305090, .50f, 0x385090, .50f );
        same( false, 0x305090, .50f, 0x305090, .60f );
        same( false, 0x305090, .50f, 0x305090, 0f );
        // Extremes clamp instead of overflowing into a neighbouring bucket.
        same( true, 0xFFFFFF, 1f, 0xFFFFFF, 2f );
        same( true, 0x000000, 0f, 0x000000, -1f );
        // Colour and opacity never collide.
        same( false, 0x000100, 0f, 0x000000, .01f * 100 );
    }

    private static void same( final boolean expected, final int rgbA, final float opacityA,
                              final int rgbB, final float opacityB )
    {
        final boolean actual = TintBucket.of( rgbA, opacityA ) == TintBucket.of( rgbB, opacityB );
        if( actual != expected )
            throw new AssertionError( "Expected " + expected + " for " + Integer.toHexString( rgbA ) + "@" + opacityA
                    + " vs " + Integer.toHexString( rgbB ) + "@" + opacityB );
    }
}
