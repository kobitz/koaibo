package com.group_finity.mascot.action;

import java.awt.Point;
import java.util.List;
import java.util.logging.Logger;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */
public class Fall extends ActionBase {

	private static final Logger log = Logger.getLogger(Fall.class.getName());

	public static final String PARAMETER_INITIALVX = "InitialVX";

	private static final int DEFAULT_INITIALVX = 0;

	private static final String PARAMETER_INITIALVY = "InitialVY";

	private static final int DEFAULT_INITIALVY = 0;

	public static final String PARAMETER_RESISTANCEX = "ResistanceX";

	private static final double DEFAULT_RESISTANCEX = 0.05;

	public static final String PARAMETER_RESISTANCEY = "ResistanceY";

	private static final double DEFAULT_RESISTANCEY = 0.1;

	public static final String PARAMETER_GRAVITY = "Gravity";

	private static final double DEFAULT_GRAVITY = 2;

	public static final String VARIABLE_VELOCITYX = "VelocityX";

	public static final String VARIABLE_VELOCITYY = "VelocityY";

	private double velocityX;

	private double velocityY;

	private double modX;

	private double modY;
    private boolean fastFallOnDown;
    private int airSteerDelayTicks;
    private int airSteerFallback;
    private int ignoredWindowTop;
    private Integer releaseColumn;
    private int fastFallDelayTicks;
    private int downFallStartTick;
    private boolean fastFallActive;
    private boolean glideHangFirstLoop;
    private int glideStartTick;
    private int glideHangTicks;
    private boolean glideSuppressed;
    private volatile boolean gliding;
    private volatile boolean glideCancelled;

    public boolean isFastFallActive() { return fastFallActive; }

    public boolean isGlideSuppressed() { return glideSuppressed; }
    public boolean isGliding() { return gliding; }
    public boolean isGlideCancelled() { return glideCancelled; }

	public Fall( java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap context )
        {
            super( schema, animations, context );
	}

	@Override
	public void init(final Mascot mascot) throws VariableException {
		super.init(mascot);
        mascot.recordStat( com.group_finity.mascot.assistant.MascotStats.FELL, 1 );
        fastFallOnDown = eval( "FastFallOnDown", Boolean.class, false );
        airSteerDelayTicks = eval("AirSteerDelayTicks", Number.class, 0).intValue();
        airSteerFallback = eval("AirSteerFallback", Number.class, 0).intValue();
        fastFallDelayTicks = Math.max(0, eval("FastFallDelayTicks", Number.class, 0).intValue());
        downFallStartTick = -1;
        fastFallActive = false;
        glideCancelled = eval( "GlideBlocked", Boolean.class, false );
        glideSuppressed = glideCancelled;
        gliding = false;
        glideHangFirstLoop = eval("GlideHangFirstLoop", Boolean.class, false);
        glideStartTick = -1;
        glideHangTicks = 0;

		this.setVelocityX(getInitialVx());
		this.setVelocityY(getInitialVy());
        var environment = getEnvironment();
        Point anchor = mascot.getAnchor();
        ignoredWindowTop = Integer.MIN_VALUE;
        releaseColumn = null;
        if (eval("DropThroughWindow", Boolean.class, false) && environment.isOnWindowFloor())
        {
            ignoredWindowTop = anchor.y;
            releaseColumn = anchor.x;
        }

        int releaseOffset = eval("CeilingReleaseOffsetY", Number.class, 0).intValue();
        if (releaseOffset > 0)
        {
            releaseColumn = anchor.x;
            int y = anchor.y + releaseOffset;
            int support = environment.landingY(anchor.x, anchor.y + 1, y);
            mascot.setAnchorXY(anchor.x, Math.min(y, support));
        }
	}

    /** Use this pack's fall art independently of its fall physics and statistics. */
    public Animation prepareFallAnimation(Mascot mascot) throws VariableException {
        super.init(mascot);
        return getAnimation();
    }

	@Override
	public boolean hasNext() throws VariableException {

		Point pos = getMascot().getAnchor();
		boolean onBorder = false;
		if ( pos.y != ignoredWindowTop && getEnvironment().getFloor().isOn(pos) ) {
			onBorder = true;
		}
		if ( checksWallAt(pos.x) && getEnvironment().getWall().isOn(pos) ) {
			onBorder = true;
		}
		return super.hasNext() && !onBorder;
	}

    @Override
    protected void tick( ) throws LostGroundException, VariableException
    {
        final int time = getTime();
        final boolean down = fastFallOnDown && getMascot().getAimDirection() > 0;
        if (down)
        {
            glideSuppressed = true;
            if (gliding) glideCancelled = true;
        }
        if (!down || getVelocityY() < 0) downFallStartTick = -1;
        else if (downFallStartTick < 0) downFallStartTick = time;
        fastFallActive = down && (fastFallDelayTicks == 0
            || downFallStartTick >= 0 && time - downFallStartTick >= fastFallDelayTicks);
        gliding = eval( "GlideOpen", Boolean.class, false );
        if (glideHangFirstLoop)
        {
            if (!gliding) glideStartTick = -1;
            else if (glideStartTick < 0)
            {
                glideStartTick = time;
                glideHangTicks = getAnimation().getDuration();
            }
        }

        int direction = time < airSteerDelayTicks ? 0 : getMascot().getSteeringDirection();
        if (time >= airSteerDelayTicks && direction == 0) direction = airSteerFallback;
        if (direction != 0)
            setVelocityX(direction * Math.max(Math.abs(getVelocityX()), 5 * getMascot().getCurrentScale()));

        if( this.getVelocityX( ) != 0 )
        {
            getMascot( ).setLookRight( this.getVelocityX( ) > 0 );
        }

        this.setVelocityX( this.getVelocityX( ) - ( this.getVelocityX( ) * getResistanceX( ) ) );
        if (glideStartTick >= 0 && time - glideStartTick < glideHangTicks)
        {
            setVelocityY(0);
            setModY(0);
        }
        else
        {
            setVelocityY(getVelocityY() - getVelocityY() * getResistanceY() + getGravity());
        }

        putVariable( getSchema( ).getString( VARIABLE_VELOCITYX ), getVelocityX( ) );
        putVariable( getSchema( ).getString( VARIABLE_VELOCITYY ), getVelocityY( ) );

        this.setModX( this.getModX( ) + ( this.getVelocityX( ) % 1 ) );
        this.setModY( this.getModY( ) + ( this.getVelocityY( ) % 1 ) );

        int dx = (int) this.getVelocityX( ) + (int) this.getModX( );
        int dy = (int) this.getVelocityY( ) + (int) this.getModY( );

        this.setModX( this.getModX( ) % 1 );
        this.setModY( this.getModY( ) % 1 );

        int dev = Math.max( 1, Math.max( Math.abs( dx ), Math.abs( dy ) ) );

        // Read start coords as ints so in-place setAnchorXY calls don't clobber them
        final int startX = getMascot( ).getAnchor( ).x;
        final int startY = getMascot( ).getAnchor( ).y;

        final double airReach = eval("AirWallReach", Number.class, 0).doubleValue();
        final double airRise = eval("AirWallRise", Number.class, 0).doubleValue();
        int previousX=startX, previousY=startY;
        final int snapRange = (int) (21 * getMascot().getCurrentScale());
        for( int i = 0; i <= dev; ++i )
        {
            int x = startX + dx * i / dev;
            int y = startY + dy * i / dev;

            getMascot( ).setAnchorXY( x, y );
            if( dy > 0 )
            {
                int landing = ignoredWindowTop == Integer.MIN_VALUE
                    ? getEnvironment().landingY(x, y - snapRange, y)
                    : getEnvironment().landingY(x, y - snapRange, y, Double.NEGATIVE_INFINITY, ignoredWindowTop);
                if (landing != Integer.MAX_VALUE)
                {
                    getMascot().setAnchorXY(x, landing);
                    break;
                }
            }
            if (AirWallContact.check(getMascot(), previousX, previousY, x, y, airReach, airRise))
            {
                getMascot().setUserData(AirWallContact.KEY,
                    eval("AirWallBehavior", String.class, AirWallContact.DEFAULT_BEHAVIOR));
                return;
            }
            previousX=x; previousY=y;
            if( checksWallAt(x) && getEnvironment().getWall(true).isOn(getMascot().getAnchor()) )
            {
                break;
            }
        }

        getAnimation().next(getMascot(), glideStartTick >= 0 ? time - glideStartTick : time);
    }

    // Sliding past the edge being released should not immediately reattach to it.
    // The normal wall rules resume as soon as the mascot moves sideways.
    private boolean checksWallAt(int x)
    {
        if (releaseColumn != null && x == releaseColumn) return false;
        releaseColumn = null;
        return true;
    }

    private int getInitialVx( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_INITIALVX ), Number.class, DEFAULT_INITIALVX ).intValue( );
    }

    private int getInitialVy( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_INITIALVY ), Number.class, DEFAULT_INITIALVY ).intValue( );
    }

    private double getGravity( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_GRAVITY ), Number.class, DEFAULT_GRAVITY ).doubleValue( );
    }

    private double getResistanceX( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_RESISTANCEX ), Number.class, DEFAULT_RESISTANCEX ).doubleValue( );
    }

    private double getResistanceY( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_RESISTANCEY ), Number.class, DEFAULT_RESISTANCEY ).doubleValue( );
    }

	private void setVelocityY(final double velocityY) {
		this.velocityY = velocityY;
	}

	private double getVelocityY() {
		return this.velocityY;
	}

	public void setVelocityX(final double velocityX) {
		this.velocityX = velocityX;
	}

	private double getVelocityX() {
		return this.velocityX;
	}

	private void setModX(final double modX) {
		this.modX = modX;
	}

	private double getModX() {
		return this.modX;
	}

	private void setModY(final double modY) {
		this.modY = modY;
	}

	private double getModY() {
		return this.modY;
	}

}
