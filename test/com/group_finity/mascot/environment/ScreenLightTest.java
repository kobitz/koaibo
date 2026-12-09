package com.group_finity.mascot.environment;

/** Checks Ambient Lighting's capture pacing without requiring a desktop display. */
public final class ScreenLightTest
{
    public static void main( final String[] args )
    {
        check( 0, 40 );
        check( 20, 40 );
        check( 50, 100 );
        check( 100, 200 );
        check( 200, 400 );
        check( 1500, 2000 );
    }

    private static void check( final long captureMs, final long expectedPauseMs )
    {
        final long actual = ScreenLight.samplePauseMs( captureMs );
        if( actual != expectedPauseMs )
            throw new AssertionError( "Capture " + captureMs + "ms: expected pause "
                    + expectedPauseMs + "ms, got " + actual + "ms" );
    }
}
