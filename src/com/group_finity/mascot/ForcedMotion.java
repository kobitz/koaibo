package com.group_finity.mascot;

import java.awt.event.MouseEvent;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.SwingUtilities;

import com.group_finity.mascot.action.Action;
import com.group_finity.mascot.action.ComplexAction;
import com.group_finity.mascot.action.Fall;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.exception.ActionInstantiationException;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;
import com.group_finity.mascot.exception.VariableException;

/** Temporary motion that uses the target's falling artwork. */
final class ForcedMotion implements Behavior
{
    private static final Logger LOG = Logger.getLogger(ForcedMotion.class.getName());

    private final Configuration configuration;
    private final Behavior previous;
    private final String imageSet;
    private Mascot carrier;
    private Action carryAction;
    private final int carryX, carryY;
    private int duration;
    private Mascot target;
    private Animation animation;
    private int ticks;
    private boolean canExit;
    private double vx, vy;

    ForcedMotion(Mascot target, Mascot carrier, Action carryAction, int carryX, int carryY,
                 int duration, double vx, double vy)
    {
        this.configuration = Main.getInstance().getConfiguration(target.getImageSet());
        this.previous = target.getBehavior();
        this.imageSet = target.getImageSet();
        this.carrier = carrier;
        this.carryAction = carryAction;
        this.carryX = carryX;
        this.carryY = carryY;
        this.duration = duration;
        canExit = carrier == null && target.getKnockbackPercent() > 0;
        this.vx = vx;
        this.vy = vy;
    }

    @Override public void init(Mascot mascot)
    {
        target = mascot;
        target.getAffordances().clear();
        target.getHotspots().clear();
        target.setSound(null);
        if (configuration == null) return;
        try
        {
            String fallName = configuration.getSchema().getString(UserBehavior.BEHAVIOURNAME_FALL);
            Action action = configuration.buildAction(fallName, Map.of());
            Fall fall = action instanceof Fall direct ? direct
                : action instanceof ComplexAction complex ? complex.findFallAction() : null;
            if (fall != null) animation = fall.prepareFallAnimation(target);
        }
        catch (ActionInstantiationException | VariableException | RuntimeException e)
        {
            LOG.log(Level.FINE, "Target has no usable fall animation", e);
        }
    }

    boolean isCarried() { return carrier != null; }

    boolean carriedBy(Mascot mascot) { return carrier == mascot; }

    /** Only an explicit release from the action that picked us up can launch us. */
    void dropAtTick(Action action, double forward, double vertical)
    {
        if (carrier == null || carryAction != action || target.isDisposed() || target.getBehavior() != this) return;
        double scale = carrier.statScale();
        vx = target.knockback.velocity(forward, scale) * (carrier.isLookRight() ? 1 : -1);
        vy = target.knockback.velocity(vertical, scale);
        if (vx == 0 && vy == 0) {
            release();
            return;
        }
        // Keep the original fallback behavior and fall art. The next tick starts flight.
        canExit = true;
        carrier = null;
        carryAction = null;
        ticks = 0;
        duration = 40 + (int) Math.max(0, -vy / 2);
        target.knockback.add(10);
    }

    @Override public void next()
    {
        if (!imageSet.equals(target.getImageSet()))
        {
            release();
            return;
        }
        if (carrier != null)
        {
            if (carrier.isDisposed() || !carrier.isAnimating() || carrier.isDragging() || !carrier.isRunningAction(carryAction))
            {
                release();
                return;
            }
            double scale = carrier.statScale();
            var anchor = carrier.getAnchor();
            var area = carrier.getEnvironment().getWorkArea();
            int x = anchor.x + (int) Math.round(carryX * scale * (carrier.isLookRight() ? 1 : -1));
            int y = anchor.y + (int) Math.round(carryY * scale);
            target.setAnchorXY(clamp(x, area.getLeft(), area.getRight()),
                clamp(y, area.getTop(), area.getBottom()));
        }
        else if (advanceHop() || ticks >= duration || outsideScreen())
        {
            boolean reset = outsideScreen();
            target.resolveBattleReaction();
            if (reset) target.resetAboveScreen();
            else if (canExit) {
                // A weak launch may stall with the sprite still partly visible.
                var area = target.getEnvironment().getWorkArea();
                var p = target.getAnchor();
                target.setAnchorXY(clamp(p.x, area.getLeft(), area.getRight()), p.y);
            }
            if (!target.isFainted()) release();
            return;
        }
        if (animation != null && animation.getDuration() > 0)
            animation.getPoseAt(ticks).applyImage(target);
        ticks++;
    }

    private boolean outsideScreen()
    {
        var env = target.getEnvironment();
        var screen = env.getScreen();
        var p = target.getAnchor();
        if (p.y >= screen.getBottom() && target.getBounds().y >= screen.getBottom()) return true;
        return canExit && !target.isScreenLoop() && (p.x < screen.getLeft() || p.x > screen.getRight())
            && screen.horizontalExit(target.getBounds(), p) != 0;
    }

    private boolean advanceHop()
    {
        var environment = target.getEnvironment();
        var area = environment.getWorkArea();
        int startX = target.getAnchor().x, startY = target.getAnchor().y;
        // A launch can clear an outside edge, never a window or an interior monitor barrier.
        var screen = environment.getScreen();
        boolean exitLeft = canExit && !target.isScreenLoop() && area.getLeft() <= screen.getLeft();
        boolean exitRight = canExit && !target.isScreenLoop() && area.getRight() >= screen.getRight();
        int endX = startX + (int) Math.round(vx);
        if (!exitLeft) endX = Math.max(endX, area.getLeft());
        if (!exitRight) endX = Math.min(endX, area.getRight());
        int endY = Math.max(area.getTop(), startY + (int) Math.round(vy));
        if (target.isFloorEnabled()) endY = Math.min(area.getBottom(), endY);
        if (endX != startX) target.setLookRight(endX > startX);
        int dx = endX - startX, dy = endY - startY;
        int steps = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        for (int i = 1; i <= steps; i++)
        {
            target.setAnchorXY(startX + dx * i / steps, startY + dy * i / steps);
            if (vy >= 0 && environment.getFloor(true).isOn(target.getAnchor())) return true;
            if (dx != 0) {
                var wall = environment.getWall(true);
                if ((exitLeft && wall == area.getLeftBorder()) || (exitRight && wall == area.getRightBorder())) continue;
                if (wall.isOn(target.getAnchor())) {
                    vx = 0;
                    break;
                }
            }
        }
        if (vy < 0 && target.getAnchor().y == area.getTop()) vy = 0;
        vx *= .9;
        vy = Math.min(24, vy + 2);
        return false;
    }

    void release()
    {
        if (target.isDisposed() || target.getBehavior() != this) return;
        Configuration current = Main.getInstance().getConfiguration(target.getImageSet());
        try
        {
            if (current != null)
            {
                String fall = current.getSchema().getString(UserBehavior.BEHAVIOURNAME_FALL);
                if (current.hasBehavior(fall))
                {
                    target.setBehavior(current.buildBehavior(fall));
                    return;
                }
            }
        }
        catch (BehaviorInstantiationException | CantBeAliveException e)
        {
            LOG.log(Level.FINE, "Could not resume the target's fall behavior", e);
        }
        if (previous != null && imageSet.equals(target.getImageSet()))
        {
            try { target.setBehavior(previous); }
            catch (CantBeAliveException e) { LOG.log(Level.FINE, "Could not resume the target's previous behavior", e); }
        }
    }

    @Override public void mousePressed(MouseEvent event) throws CantBeAliveException
    {
        if (!SwingUtilities.isLeftMouseButton(event)) return;
        release();
        if (target.getBehavior() != this) target.getBehavior().mousePressed(event);
    }

    @Override public void mouseReleased(MouseEvent event) { }

    private static int clamp(int value, int min, int max)
    {
        return Math.max(min, Math.min(max, value));
    }
}
