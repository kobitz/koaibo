package com.group_finity.mascot;

import java.util.LinkedHashMap;

/** Transfers held direction keys and short taps from the native hook to the mascot tick. */
final class SteeringInput
{
    enum Movement
    {
        WALK( "SteerWalk" ), RUN( "SteerRun" ), DASH( "SteerDash" );

        final String behavior;
        final Sample left = new Sample( -1, this );
        final Sample right = new Sample( 1, this );

        Movement( final String behavior ) { this.behavior = behavior; }
    }

    record Sample( int direction, Movement movement ) {}

    private static final Sample IDLE = new Sample( 0, Movement.RUN );
    private final LinkedHashMap<String, Integer> held = new LinkedHashMap<>();
    private Movement movement = Movement.RUN;
    private int pending;

    synchronized void press( final String key, final int direction, final Movement selected )
    {
        if( held.isEmpty() || selected != Movement.RUN ) movement = selected;
        held.remove( key );
        held.put( key, direction );
        pending = direction;
    }

    /** A new modifier selects a loop until the last direction key is released. */
    synchronized void selectMovement( final Movement selected )
    {
        if( !held.isEmpty() ) movement = selected;
    }

    synchronized void release( final String key )
    {
        held.remove( key );
    }

    synchronized Sample sample()
    {
        if( pending != 0 )
        {
            final int direction = pending;
            pending = 0;
            return direction < 0 ? movement.left : movement.right;
        }
        int direction = 0;
        for( final int heldDirection : held.values() ) direction = heldDirection;
        if( direction == 0 ) return IDLE;
        return direction < 0 ? movement.left : movement.right;
    }
}
