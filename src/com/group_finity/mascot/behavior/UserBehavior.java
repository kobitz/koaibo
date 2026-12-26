package com.group_finity.mascot.behavior;

import java.awt.Point;
import java.awt.event.MouseEvent;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.SwingUtilities;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.action.Action;
import com.group_finity.mascot.action.ActionBase;
//import com.group_finity.mascot.action.Dragged;
//import com.group_finity.mascot.action.Regist;
import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.environment.MascotEnvironment;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.hotspot.Hotspot;

/**
 * Simple Sample Behavior.
 *
 * Original Author: Yuki Yamada of Group Finity
 * (http://www.group-finity.com/Shimeji/) Currently developed by Shimeji-ee
 * Group.
 */
public class UserBehavior implements Behavior
{
    private static final Logger log = Logger.getLogger( UserBehavior.class.getName() );

    public static final String BEHAVIOURNAME_FALL = "Fall";

    public static final String BEHAVIOURNAME_DRAGGED = "Dragged";

    public static final String BEHAVIOURNAME_THROWN = "Thrown";
    
    private enum HotspotResult { INACTIVE, ACTIVE_NULL, ACTIVE };

    private final String name;

    private final Configuration configuration;

    private final Action action;

    private Mascot mascot;

    public UserBehavior( final String name, final Action action, final Configuration configuration )
    {
        this.name = name;
        this.configuration = configuration;
        this.action = action;
    }

    @Override
    public String toString( )
    {
        return "Behavior(" + getName( ) + ")";
    }

    @Override
    public synchronized void init( final Mascot mascot ) throws CantBeAliveException
    {
        this.setMascot( mascot );

        log.log( Level.INFO, "Default Behavior({0},{1})", new Object[ ]
        {
             this.getMascot( ), this
        } );

        try
        {
            getAction( ).init( mascot );
            if( mascot.getBehavior() == this && !getAction( ).hasNext( ) )
            {
                try
                {
                    mascot.setBehavior( this.getConfiguration( ).buildNextBehavior( getName( ), mascot ) );
                }
                catch( final BehaviorInstantiationException e )
                {
                    throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedInitialiseFollowingBehaviourErrorMessage" ), e );
                }
            }
        }
        catch( final VariableException e )
        {
            throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "VariableEvaluationErrorMessage" ), e );
        }
    }

    private Configuration getConfiguration( )
    {
        return this.configuration;
    }

    private java.util.function.BooleanSupplier triggerHeld;

    /** Native press that started this behavior, or null for non-keyboard/mouse invocation. */
    public void setTriggerHeld(java.util.function.BooleanSupplier triggerHeld)
    {
        this.triggerHeld = triggerHeld;
    }

    public java.util.function.BooleanSupplier getTriggerHeld() { return triggerHeld; }

    public Action getAction( )
    {
        return this.action;
    }

    /** True while this is the falling, dragged or thrown behavior, where movement is physics or the mouse, not walking. */
    public boolean isFreeFall( )
    {
        return BEHAVIOURNAME_FALL.equals( name ) || BEHAVIOURNAME_DRAGGED.equals( name ) || BEHAVIOURNAME_THROWN.equals( name );
    }

    public String getName( )
    {
        return this.name;
    }

    /**
     * On Mouse Pressed. Start dragging.
     *
     * @ Throws CantBeAliveException
     */
    public synchronized void mousePressed( final MouseEvent event ) throws CantBeAliveException
    {
        if( SwingUtilities.isLeftMouseButton( event ) )
        {
            boolean handled = false;

            // check for hotspots
            if( !mascot.getHotspots( ).isEmpty( ) )
            {
                for( final Hotspot hotspot : mascot.getHotspots( ) )
                {
                    if( hotspot.contains( mascot, event.getPoint( ) ) &&
                        Main.getInstance( ).getConfiguration( mascot.getImageSet( ) ).isBehaviorEnabled( hotspot.getBehaviour( ), mascot ) )
                    {
                        // activate hotspot
                        handled = true;
                        try
                        {
                            getMascot( ).setCursorPosition( event.getPoint( ) );
                            if( hotspot.getBehaviour( ) != null )
                                getMascot( ).setBehavior( configuration.buildBehavior( hotspot.getBehaviour( ), mascot ) );
                        }
                        catch( final BehaviorInstantiationException e )
                        {
                            throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedInitialiseFollowingBehaviourErrorMessage" ), e );
                        }
                        break;
                    }
                }
            }

            // check if this action has dragging disabled
            if( !handled && action != null && action instanceof ActionBase )
            {
                try
                {
                    handled = !( (ActionBase)action ).isDraggable( );
                }
                catch( VariableException ex )
                {
                    throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedDragActionInitialiseErrorMessage" ), ex );
                }
            }

            if( !handled )
            {
                // Begin dragging
                try
                {
                    if (action instanceof com.group_finity.mascot.action.LegacyMotion motion &&
                            com.group_finity.mascot.action.LegacyMotion.event(mascot, "DRAG_START"))
                        mascot.setBehavior(configuration.buildBehavior(motion.nextName()));
                    else getMascot( ).setBehavior( configuration.buildBehavior( configuration.getSchema( ).getString( BEHAVIOURNAME_DRAGGED ) ) );
                }
                catch( final BehaviorInstantiationException e )
                {
                    throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedDragActionInitialiseErrorMessage" ), e );
                }
            }
        }
    }

    /**
     * On Mouse Release. End dragging.
     *
     * @ Throws CantBeAliveException
     */
    public synchronized void mouseReleased( final MouseEvent event ) throws CantBeAliveException
    {
        if( SwingUtilities.isLeftMouseButton( event ) )
        {
            if( getMascot( ).isHotspotClicked( ) )
                getMascot( ).setCursorPosition( null );

            // check if we are in the middle of a drag, otherwise we do nothing
            if( getMascot( ).isDragging( ) )
            {
                try
                {
                    getMascot( ).setDragging( false );
                    var mascot = getMascot();
                    if (action instanceof com.group_finity.mascot.action.LegacyMotion motion) {
                        mascot.setBehavior(configuration.buildBehavior(motion.release()));
                        return;
                    }
                    if (!mascot.isItemMascot()) seatGentleDrop(mascot, event.getLocationOnScreen());
                    mascot.setUserData("MouseThrow", Boolean.TRUE);
                    try {
                        mascot.setBehavior(configuration.buildBehavior(configuration.getSchema().getString(BEHAVIOURNAME_THROWN)));
                    } finally {
                        mascot.setUserData("MouseThrow", null);
                    }
                }
                catch( final BehaviorInstantiationException e )
                {
                    throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedDropActionInitialiseErrorMessage" ), e );
                }
            }
        }
    }

    private static void seatGentleDrop(Mascot mascot, Point pointer)
    {
        var environment = mascot.getEnvironment();
        var cursor = environment.getCursor();
        // Preserve flicks. A gentle release can have its anchor below the surface
        // even with the pointer above it, because the held pose has a grab offset.
        if (Math.abs(cursor.getDx()) > 10 || Math.abs(cursor.getDy()) > 10) return;
        Point anchor = mascot.getAnchor();
        int reach = Math.max(8, (int)Math.round(32 * mascot.getCurrentScale()));
        int landing = environment.landingY(anchor.x, anchor.y - reach, anchor.y);
        var workArea = environment.getWorkArea();
        int desktopFloor = workArea.getBottom();
        if (landing == Integer.MAX_VALUE && anchor.y > desktopFloor
                && workArea.toRectangle().contains(pointer))
            landing = environment.landingY(anchor.x, desktopFloor, desktopFloor);
        if (landing != Integer.MAX_VALUE) mascot.setAnchorXY(anchor.x, landing);
    }

    @Override
    public synchronized void next( ) throws CantBeAliveException
    {
        try
        {
            if( getAction( ).hasNext( ) )
            {
                getAction( ).next( );
            }
            if (getMascot().isDisposed() || getMascot().getBehavior() != this) return;

            if (getMascot().getUserData("airWallContactPending") instanceof String wallCatch)
            {
                getMascot().setUserData("airWallContactPending", null);
                try
                {
                    getMascot().setBehavior(configuration.buildBehavior(wallCatch, getMascot()));
                    getMascot().getBehavior().next(); // paint the cling on this same tick
                    return;
                }
                catch (final BehaviorInstantiationException e)
                {
                    throw new CantBeAliveException(Main.getInstance().getLanguageBundle().getString("FailedInitialiseFollowingActionsErrorMessage"), e);
                }
            }

            HotspotResult hotspotIsActive = HotspotResult.INACTIVE;
            if( getMascot( ).isHotspotClicked( ) )
            {
                // activate any hotspots that emerge while mouse is held down
                if( !mascot.getHotspots( ).isEmpty( ) )
                {
                    for( final Hotspot hotspot : mascot.getHotspots( ) )
                    {
                        if( hotspot.contains( mascot, mascot.getCursorPosition( ) ) )
                        {
                            // activate hotspot
                            hotspotIsActive = HotspotResult.ACTIVE_NULL;
                            try
                            {
                                // no need to set cursor position, it's already set
                                if( hotspot.getBehaviour( ) != null )
                                {
                                    hotspotIsActive = HotspotResult.ACTIVE;
                                    getMascot( ).setBehavior( configuration.buildBehavior( hotspot.getBehaviour( ), mascot ) );
                                }
                            }
                            catch( final BehaviorInstantiationException e )
                            {
                                throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedInitialiseFollowingBehaviourErrorMessage" ), e );
                            }
                            break;
                        }
                    }
                }

                if( hotspotIsActive == HotspotResult.INACTIVE )
                {
                    getMascot( ).setCursorPosition( null );
                }
            }

            if( hotspotIsActive != HotspotResult.ACTIVE )
            {
                if( getAction( ).hasNext( ) )
                {
                    final var screen = getEnvironment().getScreen();
                    final var bounds = getMascot().getBounds();
                    final Point anchor = getMascot().getAnchor();
                    final boolean anchorBounds = getAction() instanceof com.group_finity.mascot.action.ActionBase action
                        && action.usesAnchorForScreenBounds() && !getMascot().isScreenLoop();
                    final int horizontalExit = anchorBounds
                        ? (anchor.x < screen.getLeft() ? -1 : anchor.x > screen.getRight() ? 1 : 0)
                        : screen.horizontalExit(bounds, anchor);
                    if (horizontalExit != 0 || (anchorBounds ? anchor.y > screen.getBottom() : screen.getBottom() <= bounds.y))
                    {
                        log.log( Level.INFO, "Out of the screen bounds({0},{1})", new Object[ ] { getMascot( ), this } );

                        // Screen Loop: teleport to opposite horizontal border, preserving Y and current behavior.
                        if (getMascot().isScreenLoop() && horizontalExit != 0)
                        {
                            final int teleportX = getEnvironment().getScreenLoopTeleportX(horizontalExit > 0);
                            getMascot( ).setAnchor( new Point( teleportX, getMascot( ).getAnchor( ).y ) );
                            // No behavior change — mascot continues its current action seamlessly.
                        }
                        else
                        {
                            if( Boolean.parseBoolean( Main.getInstance( ).getProperties( ).getProperty( "Multiscreen", "true" ) ) )
                            {
                                getMascot( ).setAnchor( new Point( (int)( Math.random( ) * ( getEnvironment( ).getScreen( ).getRight( ) - getEnvironment( ).getScreen( ).getLeft( ) ) ) + getEnvironment( ).getScreen( ).getLeft( ),
                                                                  getEnvironment( ).getScreen( ).getTop( ) - 256 ) );
                            }
                            else
                            {
                                getMascot( ).setAnchor( new Point( (int)( Math.random( ) * ( getEnvironment( ).getWorkArea( ).getRight( ) - getEnvironment( ).getWorkArea( ).getLeft( ) ) ) + getEnvironment( ).getWorkArea( ).getLeft( ),
                                                                  getEnvironment( ).getWorkArea( ).getTop( ) - 256 ) );
                            }

                            try
                            {
                                getMascot( ).setBehavior( this.getConfiguration( ).buildBehavior( configuration.getSchema( ).getString( BEHAVIOURNAME_FALL ) ) );
                            }
                            catch( final BehaviorInstantiationException e )
                            {
                                throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedFallingActionInitialiseErrorMessage" ), e );
                            }
                        }
                    }
                }
                else
                {
                    log.log( Level.INFO, "Completed Behavior ({0},{1})", new Object[ ] { getMascot( ), this } );

                    try
                    {
                        getMascot( ).setBehavior( this.getConfiguration( ).buildNextBehavior( getName( ), getMascot( ) ) );
                    }
                    catch( final BehaviorInstantiationException e )
                    {
                        throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedInitialiseFollowingActionsErrorMessage" ), e );
                    }
                }
            }
        }
        catch( final LostGroundException e )
        {
            log.log( Level.INFO, "Lost Ground ({0},{1})", new Object[ ] { getMascot( ), this } );

            try
            {
                getMascot( ).setCursorPosition( null );
                getMascot( ).setDragging( false );

                // Nudge away from wall before falling so engine resolves to correct side.
                // mascot.isLookRight() faces AWAY from the wall it's clinging to.
                // ie.leftBorder + lookRight=true  → outside left  → nudge left  (-x)
                // ie.leftBorder + lookRight=false → inside window  → nudge right (+x)
                // ie.rightBorder + lookRight=false → outside right → nudge right (+x)
                // ie.rightBorder + lookRight=true  → inside window → nudge left  (-x)
                // workArea.rightBorder → always outside → nudge left
                // workArea.leftBorder  → always outside → nudge right
                MascotEnvironment env = getMascot( ).getEnvironment( );
                Point anchor = getMascot( ).getAnchor( );
                int nudge = (int) Math.round( 4 * getMascot( ).getCurrentScale( ) );
                Point newAnchor = null;
                boolean lookRight = getMascot( ).isLookRight( );
                if( env.getActiveIE( ).getLeftBorder( ).isOn( anchor ) ) {
                    newAnchor = new Point( anchor.x + ( lookRight ? -nudge : nudge ), anchor.y );
                } else if( env.getActiveIE( ).getRightBorder( ).isOn( anchor ) ) {
                    newAnchor = new Point( anchor.x + ( lookRight ? -nudge : nudge ), anchor.y );
                } else if( env.getWorkArea( ).getRightBorder( ).isOn( anchor ) ) {
                    newAnchor = new Point( anchor.x - nudge, anchor.y );
                } else if( env.getWorkArea( ).getLeftBorder( ).isOn( anchor ) ) {
                    newAnchor = new Point( anchor.x + nudge, anchor.y );
                }
                if( newAnchor != null )
                    getMascot( ).setAnchor( newAnchor );

                getMascot( ).setBehavior( configuration.buildBehavior( configuration.getSchema( ).getString( BEHAVIOURNAME_FALL ) ) );
            }
            catch( final BehaviorInstantiationException ex )
            {
                throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "FailedFallingActionInitialiseErrorMessage" ), e );
            }
        }
        catch( final VariableException e )
        {
            throw new CantBeAliveException( Main.getInstance( ).getLanguageBundle( ).getString( "VariableEvaluationErrorMessage" ), e );
        }
    }

    private void setMascot( final Mascot mascot )
    {
        this.mascot = mascot;
    }

    private Mascot getMascot( )
    {
        return this.mascot;
    }

    protected MascotEnvironment getEnvironment( )
    {
        return getMascot( ).getEnvironment( );
    }
}
