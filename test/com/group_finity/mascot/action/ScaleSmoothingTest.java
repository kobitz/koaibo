package com.group_finity.mascot.action;

/** Checks live target slew limiting without creating a mascot window. */
public final class ScaleSmoothingTest
{
    private static void check( boolean condition, String description )
    {
        if( !condition ) throw new AssertionError( description );
    }

    public static void main( String[] args )
    {
        check( Math.abs( Scale.advanceScale( 1.0, 3.0, 0.2, true ) - 1.02 ) < 1e-9,
            "large load spike increases scale gradually" );
        check( Math.abs( Scale.advanceScale( 3.0, 1.0, 0.2, true ) - 2.98 ) < 1e-9,
            "load drop decreases scale gradually" );
        check( Math.abs( Scale.advanceScale( 1.0, 1.1, 0.2, true ) - 1.02 ) < 1e-9,
            "small manual increment is unchanged" );
        check( Scale.advanceScale( 1.0, 3.0, 1.0, false ) == 3.0,
            "fixed target retains instant scaling" );
        double current = 1.0;
        for( int i = 0; i < 400; i++ )
        {
            double next = Scale.advanceScale( current, 3.0, 0.05, true );
            check( next >= current && next <= 3.0 && next - current <= 0.020000001,
                "scale converges monotonically without overshoot" );
            current = next;
        }
        check( current == 3.0, "stable load eventually reaches target" );
        System.out.println( "ScaleSmoothingTest: passed" );
    }
}
