package com.group_finity.mascot.action;

import com.group_finity.mascot.Main;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.environment.SpriteOutline;
import com.group_finity.mascot.environment.Location;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.script.VariableMap;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */
public class Dragged extends ActionBase
{
    private static final Logger log = Logger.getLogger( Dragged.class.getName( ) );

    private static final String VARIABLE_FOOTX = "FootX";

    private static final String VARIABLE_FOOTDX = "FootDX";

    public static final String PARAMETER_OFFSETX = "OffsetX";

    private static final int DEFAULT_OFFSETX = 0;

    public static final String PARAMETER_OFFSETY = "OffsetY";

    private static final int DEFAULT_OFFSETY = 120;

    public static final String PARAMETER_OFFSETTYPE = "OffsetType";

    private static final String DEFAULT_OFFSETTYPE = "ImageAnchor";

    public static final String PARAMETER_FACEDIRECTION = "FaceDirection";

    private static final boolean DEFAULT_FACEDIRECTION = false;

    private double footX;

    private double footDx;

    private int lastCursorX = Integer.MIN_VALUE;

    private int timeToRegist;

    private double scaling;
    private RollingDie heldDie;
    private RollingBall heldBall;
    private Point blockedDirection;
    private int previousDX;
    private int previousDY;

    private record Contact(Mascot mascot, Behavior behavior, Rectangle bounds, SpriteOutline outline) {
        Action action() {
            return behavior instanceof UserBehavior user ? user.getAction() : null;
        }
    }

    public void holdRollingItem(Action previous, Mascot mascot)
    {
        if (!mascot.isItemMascot()) return;
        if (previous instanceof RollingDie die)
        {
            heldDie = die;
        }
        if (previous instanceof RollingBall ball) heldBall = ball;
    }

    public void releaseRollingItem(Action next)
    {
        if (heldDie != null)
        {
            if (next instanceof RollingDie die) die.resumeDrag(heldDie, blockedDirection);
            else heldDie.endStackSupport();
        }
        if (heldBall != null && next instanceof RollingBall ball) ball.resumeDrag(heldBall, blockedDirection);
    }

    public Dragged( java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap context )
    {
        super( schema, animations, context );
    }

    @Override
    public void init(final Mascot mascot) throws VariableException
    {
        super.init( mascot );
        mascot.recordStat( com.group_finity.mascot.assistant.MascotStats.CARRIED, 1 );

        scaling = Double.parseDouble( Main.getInstance( ).getProperties( ).getProperty( "Scaling", "1.0" ) );

        // Combined factor: static image scaling * current dynamic scale
        double combinedScaling = scaling * mascot.getCurrentScale( );

        setFootX( getEnvironment( ).getCursor( ).getX( ) + (int)Math.round( getOffsetX( ) * combinedScaling ) );
        setTimeToRegist( 250 );
    }

    @Override
    public boolean hasNext( ) throws VariableException
    {
        return super.hasNext( ) && getTime( ) < getTimeToRegist( );
    }

    @Override
    protected void tick( ) throws LostGroundException, VariableException
    {
        if( isFaceDirection( ) )
        {
            int cursorX = getEnvironment( ).getCursor( ).getX( );
            if( lastCursorX != Integer.MIN_VALUE && cursorX != lastCursorX )
                getMascot( ).setLookRight( cursorX > lastCursorX );
            lastCursorX = cursorX;
        }
        else
        {
            getMascot( ).setLookRight( false );
        }
        getMascot( ).setDragging( true );

        final Location cursor = getEnvironment( ).getCursor( );

        // Combined factor: static image scaling * current dynamic scale
        double combinedScaling = scaling * getMascot( ).getCurrentScale( );

        int offsetX = (int)Math.round( getOffsetX( ) * combinedScaling );
        int offsetY = (int)Math.round( getOffsetY( ) * combinedScaling );
        if( getOffsetType( ).equals( getSchema( ).getString( "Origin" ) ) )
        {
            offsetX = 0 - offsetX + getMascot( ).getImage( ).getCenter( ).x;
            offsetY = 0 - offsetY + getMascot( ).getImage( ).getCenter( ).y;
        }

        if( Math.abs( cursor.getX( ) - getMascot( ).getAnchor( ).x + offsetX ) >= 5 )
        {
            this.setTime( 0 );
        }

        final int newX = cursor.getX( );

        setFootDx( ( getFootDx( ) + ( ( newX - getFootX( ) ) * 0.1 ) ) * 0.8 );
        setFootX( getFootX( ) + getFootDx( ) );

        putVariable( getSchema( ).getString( VARIABLE_FOOTDX ), getFootDx( ) );
        putVariable( getSchema( ).getString( VARIABLE_FOOTX ), getFootX( ) );

        getAnimation( ).next( getMascot( ), getTime( ) );

        Point target = new Point(cursor.getX() + offsetX, cursor.getY() + offsetY);
        moveWithContacts(target);
        getMascot().setAnchor(target);
        
        // recreates old lukewarm behaviour while keeping hasNext deterministic
        if( getTime( ) == getTimeToRegist( ) - 1 && Math.random( ) >= 0.1 )
            timeToRegist++;
    }

    private void moveWithContacts(Point target)
    {
        Mascot mascot = getMascot();
        if (heldDie != null) heldDie.applyFrame();
        if (heldBall != null) heldBall.applyFrame();

        Point anchor = mascot.getAnchor();
        int requestedX = target.x - anchor.x, requestedY = target.y - anchor.y;
        blockedDirection = null;
        if (requestedX == 0 && requestedY == 0)
        {
            previousDX = previousDY = 0;
            return;
        }

        var surface = CollisionRegistry.surface(mascot.getId());
        Rectangle bounds = surface == null ? null : surface.bounds();
        if (bounds == null && heldDie == null && heldBall == null) return;
        var manager = mascot.getManager();
        var contacts = new ArrayList<Contact>();
        var stack = new ArrayList<Contact>();
        Point delta = new Point(requestedX, requestedY);
        double torque = 0;
        if (bounds != null && manager != null)
        {
            for (Mascot other : manager.getMascotList())
            {
                if (other.isDisposed() || !CollisionRegistry.canCollide(mascot.getId(), other.getId())) continue;
                var published = CollisionRegistry.surface(other.getId());
                if (published != null) contacts.add(new Contact(other, other.getBehavior(),
                    new Rectangle(published.bounds()), published.outline()));
            }
            // Static friction can carry a very steady sideways drag. Vertical motion is always
            // handled by contact: the lower die can push upward, but cannot pull a rider down.
            if (!mascot.usesItemZGravity() && heldDie != null && heldDie.canCarrySideways(previousDX, requestedX, requestedY))
                gatherStack(contacts, stack, bounds);
            Rectangle movingBounds = new Rectangle(bounds);
            for (Contact rider : stack) movingBounds.add(rider.bounds());
            var items = new ArrayList<ItemDragCollision.Item>();
            items.add(new ItemDragCollision.Item(movingBounds, stack.isEmpty() ? null : desktop(mascot),
                mascot.isFloorEnabled(), stack.isEmpty() ? surface.outline() : null));
            for (Contact contact : contacts)
            {
                Mascot other = contact.mascot();
                boolean fixed = !other.isAnimating() || other.isDragging() || !(contact.behavior() instanceof UserBehavior);
                items.add(new ItemDragCollision.Item(contact.bounds(), fixed ? contact.bounds() : desktop(other),
                    fixed || other.isFloorEnabled(), contact.outline()));
            }
            List<Point> motion = ItemDragCollision.push(items, requestedX, requestedY);
            delta = motion.get(0);
            if (delta.x != requestedX || delta.y != requestedY)
                blockedDirection = new Point(Integer.compare(requestedX, delta.x), Integer.compare(requestedY, delta.y));
            movingBounds.translate(delta.x, delta.y);
            // Calculate post-push gaps before publishing any translated rectangles.
            var clearance = new ArrayList<Point>(contacts.size());
            for (int i = 0; i < contacts.size(); i++) {
                Point push = motion.get(i + 1);
                clearance.add(push.x == 0 && push.y == 0 ? null : ItemDragCollision.clearance(items, motion, i + 1));
            }
            for (int i = 0; i < contacts.size(); i++)
            {
                Contact contact = contacts.get(i);
                Point push = motion.get(i + 1);
                moveContact(contact, push, clearance.get(i), false);
                if (heldDie != null || heldBall != null)
                    torque += ItemDragCollision.contactTorque(movingBounds, items.get(0).outline(),
                        contact.bounds(), contact.outline(),
                        push.x != 0 ? push.x : requestedX - delta.x, push.y != 0 ? push.y : requestedY - delta.y);
            }
            for (Contact rider : stack) moveContact(rider, delta, null, true);
            bounds = new Rectangle(bounds);
            bounds.translate(delta.x, delta.y);
            CollisionRegistry.move(mascot.getId(), delta.x, delta.y);
        }
        target.setLocation(anchor.x + delta.x, anchor.y + delta.y);
        double turn = ItemDragCollision.gestureTurn(previousDX, previousDY, delta.x, delta.y);
        previousDX = delta.x;
        previousDY = delta.y;
        if (!stack.isEmpty()) return;
        Rectangle translated = bounds;
        SpriteOutline original = surface == null ? null : surface.outline();
        if (heldDie != null) heldDie.turnWhileDragged(turn, torque,
            frame -> rotationFits(frame, target, translated, original, contacts));
        else if (heldBall != null) heldBall.turnWhileDragged(turn + torque,
            frame -> rotationFits(frame, target, translated, original, contacts));
    }

    private void gatherStack(List<Contact> contacts, List<Contact> stack, Rectangle base)
    {
        if (heldDie == null) return;
        for (int i = -1; i < stack.size(); i++)
        {
            RollingDie support = i < 0 ? heldDie : (RollingDie) stack.get(i).action();
            Rectangle supportBounds = i < 0 ? base : stack.get(i).bounds();
            for (var candidates = contacts.iterator(); candidates.hasNext(); )
            {
                Contact candidate = candidates.next();
                if (candidate.action() instanceof RollingDie die && candidate.mascot().isAnimating()
                    && !candidate.mascot().isDragging() && die.restsOn(support, candidate.bounds(), supportBounds))
                {
                    stack.add(candidate);
                    candidates.remove();
                }
            }
        }
    }

    private void moveContact(Contact contact, Point move, Point clearance, boolean seated)
    {
        if (move.x == 0 && move.y == 0) return;
        Mascot other = contact.mascot();
        if (other.isDisposed() || other.getBehavior() != contact.behavior()) return;
        if (contact.action() instanceof RollingDie die) die.movedByDrag(move, clearance, seated);
        else if (contact.action() instanceof RollingBall ball) ball.pushedByDrag(move, clearance);
        else other.setAnchorXY(other.getAnchor().x + move.x, other.getAnchor().y + move.y);
        contact.bounds().translate(move.x, move.y);
        CollisionRegistry.move(other.getId(), move.x, move.y);
        getMascot().getManager().repaintPushedMascot(other);
    }

    private boolean rotationFits(MascotImage frame, Point anchor, Rectangle original, SpriteOutline originalOutline,
        List<Contact> contacts)
    {
        if (original == null || contacts.isEmpty()) return true;
        Rectangle opaque = CollisionRegistry.cachedOpaqueBounds(frame.getBufferedImage());
        if (opaque == null) return true;
        double current = getMascot().getCurrentScale();
        double scale = Math.abs(current - 1) <= .005 ? 1
            : Math.max(current, com.group_finity.mascot.image.ScalableNativeImage.quantizeScale(current));
        int left = anchor.x - frame.getCenter().x;
        int top = anchor.y - frame.getCenter().y;
        Point start = new Point(left + (int) Math.floor(opaque.x * scale), top + (int) Math.floor(opaque.y * scale));
        Rectangle turned = new Rectangle(start);
        turned.add(left + (int) Math.ceil((opaque.x + opaque.width) * scale),
            top + (int) Math.ceil((opaque.y + opaque.height) * scale));
        SpriteOutline turnedOutline = scale == 1 ? CollisionRegistry.cachedOutline(frame.getBufferedImage(), opaque) : null;
        for (Contact contact : contacts)
        {
            if (turnedOutline == null) {
                if (ItemDragCollision.overlapArea(turned, contact.bounds())
                    > ItemDragCollision.overlapArea(original, contact.bounds())) return false;
            } else if (SpriteOutline.overlap(turned, turnedOutline, contact.bounds(), contact.outline())
                > SpriteOutline.overlap(original, originalOutline, contact.bounds(), contact.outline())) return false;
        }
        return true;
    }

    private static Rectangle desktop(Mascot mascot)
    {
        var env = mascot.getEnvironment();
        Rectangle arena = env.getWorkArea().toRectangle();
        if (env.isMultiscreen())
        {
            for (var screen : env.getComplexScreen().getAreas()) arena.add(screen.toRectangle());
        }
        return arena;
    }

    @Override
    protected void refreshHotspots( )
    {
        // action does not support hotspots
        getMascot( ).getHotspots( ).clear( );
    }

    public void setTimeToRegist( final int timeToRegist )
    {
        this.timeToRegist = timeToRegist;
    }

    private int getTimeToRegist( )
    {
        return timeToRegist;
    }

    private void setFootX( final double footX )
    {
        this.footX = footX;
    }

    private double getFootX( )
    {
        return footX;
    }

    private void setFootDx( final double footDx )
    {
        this.footDx = footDx;
    }

    private double getFootDx( )
    {
        return footDx;
    }
        
    private int getOffsetX( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_OFFSETX ), Number.class, DEFAULT_OFFSETX ).intValue( );
    }

    private int getOffsetY( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_OFFSETY ), Number.class, DEFAULT_OFFSETY ).intValue( );
    }

    private String getOffsetType( ) throws VariableException
    {
        return eval( getSchema( ).getString( PARAMETER_OFFSETTYPE ), String.class, DEFAULT_OFFSETTYPE );
    }

    private boolean isFaceDirection( ) throws VariableException
    {
        try
        {
            return eval( getSchema( ).getString( PARAMETER_FACEDIRECTION ), Boolean.class, DEFAULT_FACEDIRECTION );
        }
        catch( java.util.MissingResourceException e )
        {
            return eval( PARAMETER_FACEDIRECTION, Boolean.class, DEFAULT_FACEDIRECTION );
        }
    }
}
