package com.group_finity.mascot.action;

import java.awt.Point;
import java.util.List;
import java.util.ResourceBundle;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.environment.Border;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/** Reels the actor horizontally toward a nearby mascot or a point in empty space. */
public final class ReelForward extends Animate
{
    static final String SCAN_TARGET = "reelForwardScanTarget";

    private int direction;
    private int destination;
    private int speed;
    private Border support;
    private boolean forwardReel;
    private boolean destinationAtScreenEdge;
    private double wallReach, wallRise;
    private String wallBehavior;

    public ReelForward(ResourceBundle schema, List<Animation> animations, VariableMap context)
    {
        super(schema, animations, context);
    }

    @Override
    public void init(Mascot actor) throws VariableException
    {
        super.init(actor);
        Point start = actor.getAnchor();
        direction = actor.isLookRight() ? 1 : -1;
        double scale = actor.getCurrentScale() * eval("scaling", Number.class, 1).doubleValue();
        int range = pixels("ReelRange", 320, scale);
        int gap = pixels("ReelTargetGap", 30, scale);
        int lane = pixels("ReelLane", 30, scale);
        int freeDistance = pixels("ReelFreeDistance", 168, scale);
        speed = pixels("ReelSpeed", 32, scale);

        int nearest = range + 1;
        if (eval("ReelUseScanTarget", Boolean.class, false))
        {
            Object captured = actor.getUserData(SCAN_TARGET);
            actor.setUserData(SCAN_TARGET, null);
            if (captured instanceof Point point)
                nearest = forwardDistance(point, start, direction, range, lane);
        }
        else if (actor.getManager() != null)
        {
            for (Mascot candidate : actor.getManager().getMascotList())
            {
                if (candidate == actor || candidate.isDisposed() || candidate.isFainted() || candidate.isDragging())
                    continue;
                nearest = Math.min(nearest, forwardDistance(candidate.getAnchor(), start, direction, range, lane));
            }
        }

        var area = actor.getEnvironment().getWorkArea();
        int distance = nearest <= range ? Math.max(0, nearest - gap) : freeDistance;
        destination = Math.max(area.getLeft(), Math.min(area.getRight(), start.x + direction * distance));
        forwardReel = distance > 0;
        destinationAtScreenEdge = destination == (direction > 0 ? area.getRight() : area.getLeft());
        support = actor.getEnvironment().getFloor();
        if (!support.isOn(start)) support = null;
        wallReach = eval("AirWallReach", Number.class, 0).doubleValue();
        wallRise = support == null ? 0 : eval("AirWallRise", Number.class, 0).doubleValue();
        wallBehavior = eval("AirWallBehavior", String.class, AirWallContact.DEFAULT_BEHAVIOR);
    }

    private int pixels(String parameter, int fallback, double scale) throws VariableException
    {
        return Math.max(1, (int) Math.round(scale * eval(parameter, Number.class, fallback).doubleValue()));
    }

    private static int forwardDistance(Point target, Point start, int direction, int range, int lane)
    {
        int distance = (target.x - start.x) * direction;
        return distance > 0 && Math.abs(target.y - start.y) <= lane ? distance : range + 1;
    }

    @Override
    protected void tick() throws LostGroundException, VariableException
    {
        super.tick();
        Mascot actor = getMascot();
        Point current = actor.getAnchor();
        int remaining = (destination - current.x) * direction;
        if (!forwardReel) return;

        int travel = Math.max(0, Math.min(speed, remaining));
        if (travel == 0 && !destinationAtScreenEdge) return;
        // Probe out of a clamped destination so a throw started against the screen edge
        // can catch the wall even though there is no movement left.
        int wallProbeX = current.x + direction * Math.max(1, travel);
        if (AirWallContact.check(actor, current.x, current.y, wallProbeX, current.y,
                wallReach, wallRise, wallBehavior)) return;
        if (travel == 0) return;

        Point next = new Point(current.x + direction * travel, current.y);
        if (support != null)
        {
            Point edge = support.lostContact(current.x, current.y, next);
            if (edge != null)
            {
                actor.setAnchor(edge);
                destination = edge.x;
                return;
            }
        }
        actor.setAnchor(next);
    }
}
