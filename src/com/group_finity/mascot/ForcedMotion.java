package com.group_finity.mascot;

import java.awt.event.MouseEvent;
import com.group_finity.mascot.environment.Area;
import java.util.Collection;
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
    private Behavior afterLanding;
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
    void dropAtTick(Action action, Knockback.Profile launch)
    {
        if (carrier == null || carryAction != action || target.isDisposed() || target.getBehavior() != this) return;
        double scale = carrier.statScale();
        vx = target.knockback.velocity(launch.x(), scale) * (carrier.isLookRight() ? 1 : -1);
        vy = target.knockback.velocity(launch.y(), scale);
        if (vx == 0 && vy == 0) {
            release();
            return;
        }
        // Keep the original fallback behavior and fall art. The next tick starts flight.
        carrier = null;
        carryAction = null;
        ticks = 0;
        duration = 40 + (int) Math.max(0, -vy / 2);
        target.knockback.add(launch.gain());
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
            var screens = carrier.getEnvironment().getComplexScreen().getAreas();
            if (x < area.getLeft() || x > area.getRight()) {
                int sign = x < area.getLeft() ? -1 : 1;
                if (!connected(screens, area, sign, 0, y)) x = clamp(x, area.getLeft(), area.getRight());
            }
            target.setAnchorXY(x, clamp(y, area.getTop(), area.getBottom()));
        }
        else
        {
            boolean finished = advanceHop() || ticks >= duration;
            boolean reset = outsideScreen();
            if (finished || reset) {
                finishFlight(reset);
                return;
            }
        }
        if (animation != null && animation.getDuration() > 0)
            animation.getPoseAt(ticks).applyImage(target);
        ticks++;
    }

    ForcedMotion then(Behavior behavior) {
        afterLanding = behavior;
        return this;
    }

    private void finishFlight(boolean reset)
    {
        target.resolveBattleReaction();
        if (reset) target.resetAboveScreen();
        else {
            // A weak launch may stall with the sprite still partly visible.
            var area = target.getEnvironment().getWorkArea();
            var p = target.getAnchor();
            // The work area still belongs to the launch monitor on the crossing tick.
            if (p.x < area.getLeft() || p.x > area.getRight()) {
                var screens = target.getEnvironment().getComplexScreen().getAreas();
                if (!connected(screens, area, p.x < area.getLeft() ? -1 : 1, 0, p.y))
                    target.setAnchorXY(clamp(p.x, area.getLeft(), area.getRight()), p.y);
            }
        }
        if (!reset && afterLanding != null && target.getBehavior() == this && !target.isDisposed() && !target.isFainted()) {
            try {
                target.setBehavior(afterLanding);
                return;
            } catch (CantBeAliveException failure) {
                LOG.log(Level.FINE, "Could not start the landing behavior", failure);
            }
        }
        if (!target.isFainted()) release();
    }

    private boolean outsideScreen()
    {
        var env = target.getEnvironment();
        var screen = env.getScreen();
        var p = target.getAnchor();
        if (p.y >= screen.getBottom() && target.getBounds().y >= screen.getBottom()) return true;
        return !target.isScreenLoop() && (p.x < screen.getLeft() || p.x > screen.getRight())
            && screen.horizontalExit(target.getBounds(), p) != 0;
    }

    // Work areas can be inset by a dock. Test adjacency using the full monitor
    // bounds and the coordinate where the flight actually crosses the edge.
    static boolean connected(Collection<Area> screens, Area work, int dx, int dy, int along)
    {
        int cx = work.getLeft() + work.getWidth() / 2;
        int cy = work.getTop() + work.getHeight() / 2;
        for (Area from : screens) {
            if (!from.contains(cx, cy)) continue;
            for (Area to : screens) {
                if (from == to) continue;
                if (dx != 0) {
                    if (dx < 0 ? from.getLeft() != to.getRight() : from.getRight() != to.getLeft()) continue;
                    if (along >= Math.max(from.getTop(), to.getTop()) && along < Math.min(from.getBottom(), to.getBottom())) return true;
                } else {
                    if (dy < 0 ? from.getTop() != to.getBottom() : from.getBottom() != to.getTop()) continue;
                    if (along >= Math.max(from.getLeft(), to.getLeft()) && along < Math.min(from.getRight(), to.getRight())) return true;
                }
            }
            break;
        }
        return false;
    }

    private boolean advanceHop()
    {
        var environment = target.getEnvironment();
        var area = environment.getWorkArea();
        int startX = target.getAnchor().x, startY = target.getAnchor().y;
        var screen = environment.getScreen();
        boolean loop = target.isScreenLoop();
        boolean cross = !loop || environment.isMultiscreen();
        int endX = startX + (int) Math.round(vx);
        int endY = startY + (int) Math.round(vy);
        int stepX = endX - startX, stepY = endY - startY;
        boolean passWall = false, passFloor = false;
        if (stepX != 0) {
            int edge = stepX < 0 ? area.getLeft() : area.getRight();
            if (stepX < 0 ? endX <= edge : endX >= edge) {
                int y = startY + (int) ((long) stepY * (edge - startX) / stepX);
                passWall = !loop && (stepX < 0 ? edge <= screen.getLeft() : edge >= screen.getRight())
                    || cross && connected(environment.getComplexScreen().getAreas(), area, stepX, 0, y);
                if (!passWall) endX = edge;
            }
        }
        if (stepY != 0) {
            int edge = stepY < 0 ? area.getTop() : area.getBottom();
            if (stepY < 0 ? endY <= edge : endY >= edge) {
                int x = startX + (int) ((long) (endX - startX) * (edge - startY) / stepY);
                boolean pass = cross && connected(environment.getComplexScreen().getAreas(), area, 0, stepY, x);
                passFloor = pass && stepY > 0;
                if (!pass && (stepY < 0 || target.isFloorEnabled())) endY = edge;
            }
        }
        if (endX != startX) target.setLookRight(endX > startX);
        int dx = endX - startX, dy = endY - startY;
        int steps = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        for (int i = 1; i <= steps; i++)
        {
            target.setAnchorXY(startX + dx * i / steps, startY + dy * i / steps);
            if (vy >= 0) {
                var floor = environment.getFloor(true);
                if ((!passFloor || floor != area.getBottomBorder()) && floor.isOn(target.getAnchor())) return true;
            }
            if (dx != 0) {
                var wall = environment.getWall(true);
                if (passWall && wall == (dx < 0 ? area.getLeftBorder() : area.getRightBorder())) continue;
                if (wall.isOn(target.getAnchor())) {
                    vx = 0;
                    break;
                }
            }
        }
        if (vy < 0 && endY != startY + stepY && target.getAnchor().y == area.getTop()) vy = 0;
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
