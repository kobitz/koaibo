package com.group_finity.mascot.environment;

import java.awt.Rectangle;

/** Checks that DXGI outputs pair with AWT monitors at common Windows display scales. */
public final class DesktopOutputMatchTest
{
    public static void main( final String[] args )
    {
        // 100%: exact rectangles.
        check( true, new Rectangle( 0, 0, 1920, 1080 ), new Rectangle( 0, 0, 1920, 1080 ), 1, 1 );
        check( false, new Rectangle( 1920, 0, 1920, 1080 ), new Rectangle( 0, 0, 1920, 1080 ), 1, 1 );

        // 150%: a 1080p panel is 1280x720 in AWT; the second monitor starts at 1280.
        check( true, new Rectangle( 0, 0, 1920, 1080 ), new Rectangle( 0, 0, 1280, 720 ), 1.5, 1.5 );
        check( true, new Rectangle( 1920, 0, 1920, 1080 ), new Rectangle( 1280, 0, 1280, 720 ), 1.5, 1.5 );
        // Identical monitors must not be swapped.
        check( false, new Rectangle( 0, 0, 1920, 1080 ), new Rectangle( 1280, 0, 1280, 720 ), 1.5, 1.5 );
        check( false, new Rectangle( 1920, 0, 1920, 1080 ), new Rectangle( 0, 0, 1280, 720 ), 1.5, 1.5 );
        // A monitor left of the primary has negative coordinates.
        check( true, new Rectangle( -1920, 0, 1920, 1080 ), new Rectangle( -1280, 0, 1280, 720 ), 1.5, 1.5 );

        // 125% on a 1366x768 panel: AWT rounds 1092.8 and 614.4.
        check( true, new Rectangle( 0, 0, 1366, 768 ), new Rectangle( 0, 0, 1093, 614 ), 1.25, 1.25 );
        // 200% on 4K.
        check( true, new Rectangle( 0, 0, 3840, 2160 ), new Rectangle( 0, 0, 1920, 1080 ), 2, 2 );

        // Different sizes never match.
        check( false, new Rectangle( 0, 0, 2560, 1440 ), new Rectangle( 0, 0, 1280, 720 ), 1.5, 1.5 );
        // An unusable scale only accepts an exact rectangle.
        check( false, new Rectangle( 0, 0, 1920, 1080 ), new Rectangle( 0, 0, 1280, 720 ), Double.NaN, 1.5 );
        check( false, new Rectangle( 0, 0, 1920, 1080 ), new Rectangle( 0, 0, 1280, 720 ), 0, 0 );
    }

    private static void check( final boolean expected, final Rectangle physical, final Rectangle awt,
                               final double scaleX, final double scaleY )
    {
        if( DesktopOutputMatch.matches( physical, awt, scaleX, scaleY ) != expected )
            throw new AssertionError( "Expected " + expected + " for " + physical + " vs " + awt
                    + " at " + scaleX + "x" + scaleY );
    }
}
