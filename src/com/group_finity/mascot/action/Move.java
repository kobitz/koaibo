package com.group_finity.mascot.action;

import java.awt.Point;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */
public class Move extends BorderedAction
{
    private static final Logger log = Logger.getLogger( Move.class.getName( ) );

    private static final String PARAMETER_TARGETX = "TargetX";

    private static final int DEFAULT_TARGETX = Integer.MAX_VALUE;

    private static final String PARAMETER_TARGETY = "TargetY";

    private static final int DEFAULT_TARGETY = Integer.MAX_VALUE;
    
    protected boolean turning = false;
    
    private Boolean hasTurning = null;
    private int steeringTurnStart = -1;
    private double wallReach, wallRise;
    private String wallBehavior;
    private boolean avoidZones;
    private int avoidMargin;

    @Override
    public void init( final com.group_finity.mascot.Mascot mascot ) throws VariableException
    {
        super.init( mascot );
        steeringTurnStart = -1;
        wallReach = eval("AirWallReach", Number.class, 0).doubleValue();
        wallRise = eval("AirWallRise", Number.class, 0).doubleValue();
        wallBehavior = eval("AirWallBehavior", String.class, AirWallContact.DEFAULT_BEHAVIOR);
        avoidZones = eval("AvoidForcedZones", Boolean.class, false);
        avoidMargin = Math.max(0, eval("AvoidMargin", Number.class, 8).intValue());
    }

    public Move( java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap context )
    {
        super( schema, animations, context );
    }

    @Override
    public boolean hasNext( ) throws VariableException
    {
        final int targetX = getTargetX( );
        final int targetY = getTargetY( );

        boolean hasNotReached = ( targetX != Integer.MIN_VALUE && getMascot( ).getAnchor( ).x == targetX ) ||
                                ( targetY != Integer.MIN_VALUE && getMascot( ).getAnchor( ).y == targetY );

        return super.hasNext( ) && ( !hasNotReached || turning );
    }

    @Override
    protected void tick( ) throws LostGroundException, VariableException
    {
        super.tick( );

        if( ( getBorder( ) != null ) && !getBorder( ).isOn( getMascot( ).getAnchor( ) ) )
        {
            getMascot( ).setUserData( "jumpExitVelocityX", 0 );
            log.log( Level.INFO, "Lost Ground ({0},{1})", new Object[] { getMascot( ), this } );
            throw new LostGroundException( );
        }

        int targetX = getTargetX( );
        int targetY = getTargetY( );

        boolean down = false;

        if( canSteer() )
        {
            final boolean right = getMascot().getSteeringDirection() > 0;
            if( right != getMascot().isLookRight() && hasTurningAnimation() )
            {
                turning = true;
                steeringTurnStart = getTime();
            }
            if( targetX == DEFAULT_TARGETX ) getMascot().setLookRight( right );
        }
        if( targetX != DEFAULT_TARGETX )
        {
            if( getMascot( ).getAnchor( ).x != targetX )
            {
                // activate turn animation if we change directions
                turning = hasTurningAnimation( ) && ( turning || getMascot( ).getAnchor( ).x < targetX != getMascot( ).isLookRight( ) );
                getMascot( ).setLookRight( getMascot( ).getAnchor( ).x < targetX );
            }
        }
        if( targetY != DEFAULT_TARGETY )
        {
            down = getMascot( ).getAnchor( ).y < targetY;
        }
        
        final int turnTime = steeringTurnStart < 0 ? getTime() : getTime() - steeringTurnStart;
        if( turning && turnTime >= getAnimation().getDuration() )
        {
            turning = false;
            steeringTurnStart = -1;
        }

        final int walkX0 = getMascot( ).getAnchor( ).x;
        final int walkY0 = getMascot( ).getAnchor( ).y;
        getAnimation().next( getMascot(), steeringTurnStart < 0 ? getTime() : turnTime );
        statDistance( walkX0, walkY0 );

        if( targetX != DEFAULT_TARGETX )
        {
            if( ( getMascot( ).isLookRight( ) && ( getMascot( ).getAnchor( ).x >= targetX ) ) || 
                ( !getMascot( ).isLookRight( ) && ( getMascot( ).getAnchor( ).x <= targetX ) ) )
            {
                getMascot( ).setAnchor( new Point( targetX, getMascot( ).getAnchor( ).y ) );
            }
        }
        if( targetY != DEFAULT_TARGETY )
        {
            if( ( down && ( getMascot( ).getAnchor( ).y >= targetY ) ) ||
                ( !down && ( getMascot( ).getAnchor( ).y <= targetY ) ) )
            {
                getMascot( ).setAnchor( new Point( getMascot( ).getAnchor( ).x, targetY ) );
            }
        }
        if (wallReach > 0)
        {
            Point anchor = getMascot().getAnchor();
            int probeX = anchor.x;
            if (probeX == walkX0 && canSteer()) probeX += getMascot().getSteeringDirection();
            if (AirWallContact.check(getMascot(), walkX0, walkY0, probeX, anchor.y,
                    wallReach, wallRise, wallBehavior)) return;
        }
        if (getBorder() != null)
        {
            Point lost = getBorder().lostContact(walkX0, walkY0, getMascot().getAnchor());
            if (lost != null)
            {
                getMascot().setAnchor(lost);
                getMascot().setUserData("jumpExitVelocityX", 0);
                throw new LostGroundException();
            }
        }
    }
    
    /** Accumulates on-foot distance (unscaled px) into the "walked" counter, flushed per ~second of walking. */
    private double pendingWalk = 0;
    private int walkTicks = 0;
    private void statDistance( final int x0, final int y0 )
    {
        final java.awt.Point a = getMascot( ).getAnchor( );
        final double d = Math.hypot( a.x - x0, a.y - y0 );
        if( d > 200 ) return;   // teleport / screen-loop wrap, not walking
        pendingWalk += d;
        if( ++walkTicks >= 25 )
        {
            final double scale = getMascot( ).statScale( );
            if( pendingWalk > 0 )
                getMascot( ).recordStat( com.group_finity.mascot.assistant.MascotStats.WALKED, pendingWalk / ( scale > 0 ? scale : 1 ) );
            pendingWalk = 0;
            walkTicks = 0;
        }
    }

    @Override
    public Animation getAnimation( ) throws VariableException
    {
        // had to expose both animations and varibles for this
        // is there a better way?
        List<Animation> animations = super.getAnimations( );
        for( int index = 0; index < animations.size( ); index++ )
        {
            if( animations.get( index ).isEffective( getVariables( ) ) && 
                turning == animations.get( index ).isTurn( ) )
            {
                return animations.get( index );
            }
        }

        return null;
    }
    
    protected boolean hasTurningAnimation( )
    {
        if( hasTurning == null )
        {
            hasTurning = false;
            List<Animation> animations = super.getAnimations( );
            for( int index = 0; index < animations.size( ); index++ )
            {
                if( animations.get( index ).isTurn( ) )
                {
                    hasTurning = true;
                    break;
                }
            }
        }
        return hasTurning;
    }
    
    protected boolean isTurning( )
    {
        return turning;
    }

    public int getTargetX( ) throws VariableException
    {
        final int target = eval( getSchema( ).getString( PARAMETER_TARGETX ), Number.class, DEFAULT_TARGETX ).intValue( );
        if( target == DEFAULT_TARGETX ) return target;
        if( avoidZones ) return avoidForcedZones( steerTarget( target ) );
        return steerTarget( target );
    }

    /** Stops short of any active forced-action zone (campfire hop box and the like) instead of walking into it. */
    private int avoidForcedZones( final int target )
    {
        return getMascot().clampTargetToForcedZones( target, (int) Math.ceil( avoidMargin * getMascot().statScale() ) );
    }

    private int steerTarget( final int target ) throws VariableException
    {
        if( !canSteer() ) return target;
        final int x = getMascot().getAnchor().x;
        final int direction = getMascot().getSteeringDirection();
        if( target == x || Integer.compare( target, x ) == direction ) return target;
        final int redirected = x + direction * Math.abs( target - x );
        setTargetX( redirected );
        return redirected;
    }

    private boolean canSteer() throws VariableException
    {
        return getMascot() != null && getMascot().getSteeringDirection() != 0 && eval( "Steerable", Boolean.class, false );
    }

    public int getTargetY( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_TARGETY ), Number.class, DEFAULT_TARGETY ).intValue( );
    }

    /**
     * Override TargetX at runtime (used by hold-cancel to stop the mascot in place).
     * Injects a constant into the variable map, shadowing the original script expression.
     */
    public void setTargetX( final int x )
    {
        getVariables().put( getSchema().getString( PARAMETER_TARGETX ),
            new com.group_finity.mascot.script.Constant( x ) );
    }

    /**
     * Override TargetY at runtime.
     */
    public void setTargetY( final int y )
    {
        getVariables().put( getSchema().getString( PARAMETER_TARGETY ),
            new com.group_finity.mascot.script.Constant( y ) );
    }

    // Estimated total ticks to reach target based on animation velocity.
    // Returns Integer.MAX_VALUE if target or velocity cannot be determined.
    public int getEstimatedDuration( ) throws VariableException
    {
        int targetX = getTargetX( );
        if( targetX == DEFAULT_TARGETX ) return Integer.MAX_VALUE;
        com.group_finity.mascot.animation.Animation anim = getAnimation( );
        if( anim == null ) return Integer.MAX_VALUE;
        double velocityX = anim.getVelocityX( );
        if( velocityX == 0 ) return Integer.MAX_VALUE;
        int distance = Math.abs( targetX - getMascot( ).getAnchor( ).x );
        return (int)Math.ceil( (double)distance / Math.abs( velocityX ) );
    }
}
