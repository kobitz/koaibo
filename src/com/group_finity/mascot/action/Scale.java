package com.group_finity.mascot.action;

import java.util.List;
import java.util.ResourceBundle;
import java.util.logging.Logger;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.Script;
import com.group_finity.mascot.script.Variable;
import com.group_finity.mascot.script.VariableMap;

/**
 * Smoothly scales the mascot toward a target scale each tick.
 * Extends ActionBase directly (not Animate) to avoid NPE from missing Animation block.
 *
 * XML usage:
 *   <Action Name="ScaleWithLoad" Type="Embedded"
 *           Class="com.group_finity.mascot.action.Scale"
 *           Target="#{mascot.environment.cpuLoad / 100.0 * 1.9 + 0.1}"
 *           Speed="0.03" />
 */
public class Scale extends ActionBase
{
    private static final Logger log = Logger.getLogger( Scale.class.getName( ) );

    public static final String PARAMETER_TARGET = "Target";
    public static final String PARAMETER_SPEED  = "Speed";

    private static final double DEFAULT_TARGET = 1.0;
    private static final double DEFAULT_SPEED  = 0.03;

    // Limit the velocity of live (per-tick) targets so a CPU-load spike cannot
    // instantly jump several visible size buckets. Fixed targets keep their
    // requested Speed, including deliberate instant changes.
    private static final double MAX_LIVE_STEP = 0.02;
    private boolean liveTarget;

    public Scale( final ResourceBundle schema, final List<Animation> animations, final VariableMap params )
    {
        super( schema, animations, params );
    }

    @Override
    public void init( final Mascot mascot ) throws VariableException
    {
        super.init( mascot );
        final Variable targetVar = getVariables( ).getRawMap( ).get(
            getSchema( ).getString( PARAMETER_TARGET ) );
        liveTarget = targetVar instanceof Script && targetVar.toString( ).startsWith( "#{" );
    }

    @Override
    protected void tick( ) throws LostGroundException, VariableException
    {
        double target = Math.max( 0.1, Math.min( 10.0, getTarget( ) ) );
        double speed  = Math.max( 0.001, Math.min( 1.0, getSpeed( ) ) );
        double current = getMascot( ).getCurrentScale( );
        double next = advanceScale( current, target, speed, liveTarget );
        getMascot( ).setCurrentScale( next );

        final Animation anim = getAnimation( );
        if( anim != null )
        {
            anim.next( getMascot( ), getTime( ) );
        }
    }

    static double advanceScale( double current, double target, double speed, boolean live )
    {
        if( !Double.isFinite( target ) || !Double.isFinite( speed ) ) return current;
        final double delta = target - current;
        if( Math.abs( delta ) <= 0.001 ) return target;
        double step = delta * speed;
        if( live ) step = Math.max( -MAX_LIVE_STEP, Math.min( MAX_LIVE_STEP, step ) );
        return current + step;
    }

    @Override
    public boolean hasNext( ) throws VariableException
    {
        return super.hasNext( );
    }

    private double getTarget( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_TARGET ), Number.class, DEFAULT_TARGET ).doubleValue( );
    }

    private double getSpeed( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_SPEED ), Number.class, DEFAULT_SPEED ).doubleValue( );
    }
}
