package com.group_finity.mascot.action;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/**
 * Original Author: Yuki Yamada of Group Finity
 * (http://www.group-finity.com/Shimeji/) Currently developed by Shimeji-ee
 * Group.
 */
public class Transform extends Animate
{
    private static final Logger log = Logger.getLogger( Transform.class.getName( ) );
    
    public static final String PARAMETER_TRANSFORMBEHAVIOUR = "TransformBehaviour";

    private static final String DEFAULT_TRANSFORMBEHAVIOUR = "";

    public static final String PARAMETER_TRANSFORMMASCOT = "TransformMascot";

    private static final String DEFAULT_TRANSFORMMASCOT = "";

    public Transform( java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap params )
    {
        super( schema, animations, params );
    }

    @Override
    protected void tick( ) throws LostGroundException, VariableException
    {
        // Optional live scale target: keep the existing mascot scale lerping
        // while the transformation animation plays. Other transforms are unchanged.
        final Number target = eval( getSchema( ).getString( Scale.PARAMETER_TARGET ), Number.class, null );
        if( target != null )
        {
            final double speed = Math.max( 0.001, Math.min( 1.0,
                eval( getSchema( ).getString( Scale.PARAMETER_SPEED ), Number.class, 0.03 ).doubleValue( ) ) );
            final double boundedTarget = Math.max( 0.1, Math.min( 10.0, target.doubleValue( ) ) );
            final double current = getMascot( ).getCurrentScale( );
            getMascot( ).setCurrentScale( Scale.advanceScale( current, boundedTarget, speed, true ) );
        }
        super.tick( );

        if( ( getTime( ) == getAnimation( ).getDuration( ) - 1 || getAnimation( ).getDuration( ) == 1 ) && isTransformationEnabled( ) )
        {
            transform( );
        }
    }

    protected void transform( ) throws VariableException
    {
        String requested = getTransformMascot();
        String childType = Main.getInstance().getConfiguration(requested) == null ? getMascot().getImageSet() : requested;
        applyForm(getMascot(), childType, getTransformBehavior());
    }

    static void applyForm(com.group_finity.mascot.Mascot mascot, String childType, String nextBehavior)
    {
        try
        {
            mascot.setImageSet( childType );
            if (mascot.isDisposed()) return;
            var config = Main.getInstance().getConfiguration(childType);
            mascot.setBehavior(nextBehavior.isBlank()
                ? config.buildNextBehavior(null, mascot)
                : config.buildBehavior(nextBehavior, mascot));
        }
        catch( final BehaviorInstantiationException e )
        {
            log.log( Level.SEVERE, "Fatal Exception", e );
            Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedCreateNewShimejiErrorMessage" ), e );
        }
        catch( final CantBeAliveException e )
        {
            log.log( Level.SEVERE, "Fatal Exception", e );
            Main.showError( Main.getInstance( ).getLanguageBundle( ).getString( "FailedCreateNewShimejiErrorMessage" ), e );
        }
    }

    protected boolean isTransformationEnabled( )
    {
        String perMascot = Main.getInstance( ).getProperties( ).getProperty( "Transformation.mascot" + getMascot( ).getId( ) );
        if( perMascot != null ) return Boolean.parseBoolean( perMascot );
        String perImageSet = Main.getInstance( ).getProperties( ).getProperty( "Transformation.imageset." + getMascot( ).getImageSet( ) );
        if( perImageSet != null ) return Boolean.parseBoolean( perImageSet );
        return Boolean.parseBoolean( Main.getInstance( ).getProperties( ).getProperty( "Transformation", "true" ) );
    }

    private String getTransformBehavior( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_TRANSFORMBEHAVIOUR ), String.class, DEFAULT_TRANSFORMBEHAVIOUR );
    }

    private String getTransformMascot( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_TRANSFORMMASCOT ), String.class, DEFAULT_TRANSFORMMASCOT );
    }
}
