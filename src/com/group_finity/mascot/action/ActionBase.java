package com.group_finity.mascot.action;

import java.util.List;
import java.util.logging.Logger;
import java.util.ResourceBundle;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.Knockback;
import com.group_finity.mascot.BattleMath;
import com.group_finity.mascot.ForcedInteractions;
import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.script.Constant;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.environment.MascotEnvironment;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.hotspot.Hotspot;
import com.group_finity.mascot.image.DynamicFace;
import com.group_finity.mascot.script.Variable;
import com.group_finity.mascot.script.VariableMap;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */
public abstract class ActionBase implements Action
{
    private static final Logger log = Logger.getLogger( ActionBase.class.getName( ) );

    // Cached scaling constant — read once from properties, reused across all init() calls
    // to avoid allocating a new Constant object every tick per mascot.
    private static Constant scalingConstant = null;

    private static Constant getScalingConstant( )
    {
        if( scalingConstant == null )
        {
            double value = Double.parseDouble( Main.getInstance( ).getProperties( ).getProperty( "Scaling", "1.0" ) );
            scalingConstant = new Constant( value );
        }
        return scalingConstant;
    }

    /** Call this when the user changes the Scaling setting so the cached value is refreshed. */
    public static void invalidateScalingConstant( )
    {
        scalingConstant = null;
    }

    public static final String PARAMETER_DURATION = "Duration";

    private static final boolean DEFAULT_CONDITION = true;

    public static final String PARAMETER_CONDITION = "Condition";

    private static final int DEFAULT_DURATION = Integer.MAX_VALUE;

    public static final String PARAMETER_DRAGGABLE = "Draggable";

    private static final boolean DEFAULT_DRAGGABLE = true;
    
    public static final String PARAMETER_AFFORDANCE = "Affordance";

    private static final String DEFAULT_AFFORDANCE = "";

    private Mascot mascot;

    private int startTime;

    private List<Animation> animations;

    private VariableMap variables;

    private ResourceBundle schema;
    private ForcedInteractions.ActionTrigger forceTrigger;
    private int forceTick, forceEndTick, forceDropTick;

    public ActionBase( ResourceBundle schema, final List<Animation> animations, final VariableMap context )
    {
        this.schema = schema;
        this.animations = animations;
        this.variables = context;
    }

    @Override
    public String toString( )
    {
        try
        {
            return "Action (" + getClass( ).getSimpleName( ) + "," + getName( ) + ")";
        }
        catch( final VariableException e )
        {
            return "Action (" + getClass( ).getSimpleName( ) + "," + null + ")";
        }
    }

    @Override
    public void init(final Mascot mascot) throws VariableException
    {
        setMascot( mascot );
        setTime( 0 );

        getVariables( ).put( "mascot", mascot );
        getVariables( ).put( "action", this );
        getVariables( ).getRawMap( ).put( "scaling", getScalingConstant( ) );

        getVariables( ).init( );
        forceTrigger = null;
        if (getVariables().getRawMap().containsKey("ForceEffect")) {
            var effect = ForcedInteractions.Effect.parse(eval("ForceEffect", String.class, ""));
            if (effect != null) {
                String selection = eval("ForceTarget", String.class, "Nearby");
                int range = eval("ForceRange", Number.class, "Contact".equalsIgnoreCase(selection) ? 2 : 100).intValue();
                forceTrigger = new ForcedInteractions.ActionTrigger(effect, selection,
                    eval("ForceBehavior", String.class, ""), eval("ForceTargetSet", String.class, ""),
                    range, eval("ForceCarryX", Number.class, 42).intValue(),
                    eval("ForceCarryY", Number.class, -54).intValue(),
                    eval("ForceDamage", Number.class, 1).intValue(),
                    withKnockback(new BattleMath.Move(eval("ForcePower", Number.class, 0).intValue(),
                        eval("ForceType", String.class, ""), eval("ForceAccuracy", Number.class, 100).intValue(),
                        "Special".equalsIgnoreCase(eval("ForceCategory", String.class, "")),
                        com.group_finity.mascot.MoveEffect.parse(eval("ForceEffects", String.class, "")),
                        "Status".equalsIgnoreCase(eval("ForceCategory", String.class, ""))), "Force", effect))
                    .consumeOnHit(eval("ForceConsume", Boolean.class, false))
                    .withHitBox(eval("ForceHitBox", String.class, ""))
                    .withActorBehavior(eval("ForceActorBehavior", String.class, ""));
                forceTick = Math.max(0, eval("ForceTick", Number.class, 0).intValue());
                forceEndTick = eval("ForceEndTick", Number.class, Integer.MAX_VALUE).intValue();
                forceDropTick = effect == ForcedInteractions.Effect.Carry
                    ? eval("ForceDropTick", Number.class, Integer.MAX_VALUE).intValue() : Integer.MAX_VALUE;
            }
        }

        for( final Animation animation : animations )
        {
            animation.init( );
        }
    }

    @Override
    public void next( ) throws LostGroundException, VariableException
    {
        initFrame( );
        
        // affordances
        if( !getMascot( ).getAffordances( ).isEmpty( ) )
            getMascot( ).getAffordances( ).clear( );
        if( !getAffordance( ).trim( ).isEmpty( ) )
            getMascot( ).getAffordances( ).add( getAffordance( ) );
        
        // hotspots
        refreshHotspots( );
        
        tick( );
        if (forceTrigger != null && mascot.getManager() != null) {
            int time = getTime();
            if (time >= forceTick() && (time == forceDropTick || time < forceDropTick && time <= forceEndTick))
                mascot.getManager().getForcedInteractions().queue(mascot, this, forceTrigger, time == forceDropTick);
        }
    }

    protected final BattleMath.Move withKnockback(BattleMath.Move move, String prefix,
            ForcedInteractions.Effect effect) throws VariableException {
        Knockback.Profile base = move.knockback();
        if (effect == ForcedInteractions.Effect.Carry) {
            base = new Knockback.Profile(eval("ForceThrowVX", Number.class, 0).doubleValue(),
                eval("ForceThrowVY", Number.class, 0).doubleValue(), 10);
        } else if (effect == ForcedInteractions.Effect.Behavior) {
            base = Knockback.Profile.NONE;
        } else if (effect == ForcedInteractions.Effect.Stumble && move.power() == 0) {
            base = Knockback.Profile.STUMBLE;
        }
        return move.withKnockback(new Knockback.Profile(
            eval(prefix + "KnockbackX", Number.class, base.x()).doubleValue(),
            eval(prefix + "KnockbackY", Number.class, base.y()).doubleValue(),
            eval(prefix + "KBDamage", Number.class, base.gain()).intValue()));
    }

    protected int forceTick() { return forceTick; }

    /** The force trigger if it would fire on the next tick, else null. For movers avoiding forced zones. */
    /** Behavior to answer an incoming attack with while this action runs, or empty when it is no counter. */
    public String counterBehavior()
    {
        if (!getVariables().getRawMap().containsKey("CounterBehavior")) return "";
        try { return eval("CounterBehavior", String.class, "").trim(); }
        catch (VariableException ignored) { return ""; }
    }

    public ForcedInteractions.ActionTrigger liveForceTrigger()
    {
        if (forceTrigger == null) return null;
        int next = getTime() + 1;
        return next >= forceTick && next <= forceEndTick && next < forceDropTick ? forceTrigger : null;
    }

    private void initFrame( )
    {
        getVariables( ).initFrame( );

        for( final Animation animation : getAnimations( ) )
        {
            animation.initFrame( );
        }
    }

    protected List<Animation> getAnimations( )
    {
        return animations;
    }

    protected abstract void tick( ) throws LostGroundException, VariableException;

    @Override
    public boolean hasNext( ) throws VariableException
    {
        final boolean effective = isEffective( );
        final boolean intime = getTime( ) < getDuration( );

        return effective && intime;
    }

    protected void refreshHotspots( )
    {
        getMascot( ).getHotspots( ).clear( );
        try
        {
            if( getAnimation( ) != null )
            {
                for( final Hotspot hotspot : getAnimation( ).getHotspots( ) )
                    getMascot( ).getHotspots( ).add( hotspot );
            }
        }
        catch( VariableException ex )
        {
            getMascot( ).getHotspots( ).clear( );
        }
    }
        
    public boolean usesAnchorForScreenBounds() throws VariableException
    {
        return eval("UseAnchorForScreenBounds", Boolean.class, false);
    }

    public Boolean isDraggable( ) throws VariableException
    {
        return eval( schema.getString( PARAMETER_DRAGGABLE ), Boolean.class, DEFAULT_DRAGGABLE );
    }

    private Boolean isEffective( ) throws VariableException
    {
        return eval( schema.getString( PARAMETER_CONDITION ), Boolean.class, DEFAULT_CONDITION );
    }

    public int getDuration( ) throws VariableException
    {
        return eval( schema.getString( PARAMETER_DURATION ), Number.class, DEFAULT_DURATION ).intValue( );
    }

    protected String getAffordance( ) throws VariableException
    {
        return eval( schema.getString( PARAMETER_AFFORDANCE ), String.class, DEFAULT_AFFORDANCE );
    }

    private void setMascot( final Mascot mascot )
    {
        this.mascot = mascot;
    }

    protected Mascot getMascot( )
    {
        return mascot;
    }

    public int getTime( )
    {
        return getMascot( ).getTime( ) - startTime;
    }

    protected void setTime( final int time )
    {
        startTime = getMascot( ).getTime( ) - time;
    }

    public String getConfiguredName()
    {
        try { return getName(); }
        catch( VariableException ignored ) { return ""; }
    }

    private String getName( ) throws VariableException
    {
        return eval( schema.getString( "Name" ), String.class, null );
    }

    public Animation getAnimation( ) throws VariableException
    {
        for( final Animation animation : getAnimations( ) )
        {
            if( animation.isEffective( getVariables( ) ) )
            {
                return animation;
            }
        }

        return null;
    }

    protected VariableMap getVariables( )
    {
        return variables;
    }

    /** Optional XML Expression="HAPPY" override, active only while this
     * action is selected. Null means use its parent's or mascot's expression. */
    public String getFaceExpressionOverride( )
    {
        try
        {
            return DynamicFace.normalizeExpressionId( eval( "Expression", String.class, null ) );
        }
        catch( VariableException | ClassCastException ignored )
        {
            return null;
        }
    }

    /** Optional action-scoped eye color. Both attributes may be script expressions. */
    public com.group_finity.mascot.image.FaceControl.ColorChoice getFaceColorOverride( )
    {
        String source=null, color=null;
        try { source=eval("FaceColorSource",String.class,null); }
        catch( VariableException | ClassCastException ignored ) { }
        try { color=eval("FaceColor",String.class,null); }
        catch( VariableException | ClassCastException ignored ) { }
        return com.group_finity.mascot.image.FaceControl.colorChoice(source,color);
    }

    protected void putVariable( final String key, final Object value )
    {
        synchronized( getVariables( ) )
        {
            getVariables( ).put( key, value );
        }
    }

    protected <T> T eval(final String name, final Class<T> type, final T defaultValue) throws VariableException
    {
        synchronized( getVariables( ) )
        {
            final Variable variable = getVariables( ).getRawMap( ).get( name );
            if( variable != null )
            {
                return type.cast( variable.get( getVariables( ) ) );
            }
        }

        return defaultValue;
    }

    // Sequence checks the next action before the next environment tick. Lock here,
    // not on first movement, so the scanner cannot replace the window at a handoff.
    protected final boolean windowActionHasNext(boolean next)
    {
        if (next && !getEnvironment().hasSyntheticTarget())
        {
            getEnvironment().lockActiveIE();
            return true;
        }
        getEnvironment().unlockActiveIE();
        return false;
    }

    protected MascotEnvironment getEnvironment( )
    {
        return getMascot( ).getEnvironment( );
    }

    protected ResourceBundle getSchema( )
    {
        return schema;
    }
}
