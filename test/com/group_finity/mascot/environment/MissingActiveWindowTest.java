package com.group_finity.mascot.environment;

import java.awt.Rectangle;

/** A missing active window must not enable random legacy window-throw behavior. */
public final class MissingActiveWindowTest
{
    private static void check( final boolean condition, final String reason )
    {
        if( !condition ) throw new AssertionError( reason );
    }

    public static void main( final String[] args )
    {
        final Area work = new Area();
        work.set( new Rectangle( 0, 0, 1920, 1040 ) );

        final Area empty = MascotEnvironment.usableActiveIE( new Area(), work, false );
        check( !empty.isVisible(), "zero-size active window must be hidden" );
        check( empty.getBottom() + 64 == 64, "reproduces legacy stray (0,64) jump target" );
        check( !MascotEnvironment.usableActiveIE( null, work, false ).isVisible(), "null window hidden" );

        final Area elsewhere = new Area();
        elsewhere.set( new Rectangle( 2200, 50, 600, 400 ) );
        check( !MascotEnvironment.usableActiveIE( elsewhere, work, false ).isVisible(), "off-monitor hidden" );
        check( MascotEnvironment.usableActiveIE( elsewhere, work, true ).isVisible(), "multiscreen keeps valid window" );

        final Area valid = new Area();
        valid.set( new Rectangle( 100, 60, 700, 500 ) );
        check( MascotEnvironment.usableActiveIE( valid, work, false ) == valid, "valid window retained" );
        System.out.println( "MissingActiveWindowTest OK" );
    }
}
