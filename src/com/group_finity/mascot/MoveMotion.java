package com.group_finity.mascot;

import java.awt.Point;
import java.awt.Rectangle;
import com.group_finity.mascot.action.ActionBase;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.environment.Border;
import com.group_finity.mascot.environment.FloorCeiling;

/** Pure movement maths and the scripts a caster plays to get into range of a move and to leap at its target. */
final class MoveMotion
{
    static final int APPROACH_STEP = 6;
    static final int APPROACH_MAX_TICKS = 125;
    static final int LEAP_TICKS = 12;
    static final int LEAP_REACH = 24;
    static final int LEAP_HEIGHT = 70;

    private MoveMotion() { }

    static boolean inRange(Point from, Point target, double range)
    {
        return range <= 0 || from.distance(target) <= range;
    }

    /** One step along a surface toward a coordinate, never past it and never outside [min, max]. */
    static int stepToward(int position, int goal, int step, int min, int max)
    {
        int next = position + Integer.compare(goal, position) * Math.min(step, Math.abs(goal - position));
        return Math.max(min, Math.min(max, next));
    }

    /** Where a leap at the target ends: the target pulled back toward the caster by the reach, in anchor space. */
    static Point leapEnd(Point anchor, Point centre, Point target, double reach, boolean onFloor)
    {
        double dx = target.x - centre.x, dy = target.y - centre.y, length = Math.hypot(dx, dy);
        double keep = length <= reach || length == 0 ? 0 : 1 - reach / length;
        int y = (int) Math.round(anchor.y + dy * keep);
        return new Point((int) Math.round(anchor.x + dx * keep), onFloor ? Math.min(y, anchor.y) : y);
    }

    static Point leapPoint(Point start, Point end, double progress, double height)
    {
        double t = Math.max(0, Math.min(1, progress));
        return new Point((int) Math.round(start.x + (end.x - start.x) * t),
            (int) Math.round(start.y + (end.y - start.y) * t - Math.sin(Math.PI * t) * height));
    }

    /** Slides the caster along its surface until the target is in range, then asks for the move again. */
    static final class Approach implements MoveScript
    {
        private final FloorCeiling surface;
        private final Point target;
        private final double range;
        private final Runnable done;
        private int ticks;

        private Approach(FloorCeiling surface, Point target, double range, Runnable done)
        {
            this.surface = surface;
            this.target = target;
            this.range = range;
            this.done = done;
        }

        static Approach start(Mascot caster, Point target, double range, Runnable done)
        {
            var environment = caster.getEnvironment();
            Point anchor = caster.getAnchor();
            for (Border border : new Border[] { environment.getFloor(), environment.getCeiling(), environment.getWall() })
                if (border instanceof FloorCeiling surface && surface.isOn(anchor))
                    return new Approach(surface, new Point(target), range, done);
            return null;
        }

        @Override public boolean step(Mascot caster)
        {
            if (caster.isDragging() || caster.isDisposed() || !surface.isOn(caster.getAnchor())) return false;
            Point centre = caster.centre();
            if (inRange(centre, target, range * 0.95) || ++ticks > APPROACH_MAX_TICKS) return finish();
            int step = Math.max(1, (int) Math.round(APPROACH_STEP * caster.statScale()));
            Point anchor = caster.getAnchor();
            Point next = new Point(stepToward(anchor.x, target.x, step, surface.getLeft(), surface.getRight()), surface.getY());
            if (next.equals(anchor) || !surface.isOn(next)
                    || surface.lostContact(anchor.x, anchor.y, next) != null) return finish();
            caster.setLookRight(target.x >= anchor.x);
            caster.setAnchorXY(next.x, next.y);
            return true;
        }

        private boolean finish()
        {
            done.run();
            return false;
        }
    }

    /** Plays one of the caster's own actions (Run, Walk, Jumping...) as the scripted movement. */
    static final class ActionScript implements MoveScript
    {
        private final com.group_finity.mascot.action.Action action;
        private final java.util.function.BooleanSupplier stop;
        private final Runnable done;
        private final int maxTicks;
        private int ticks;
        private boolean finished;

        private ActionScript(com.group_finity.mascot.action.Action action, java.util.function.BooleanSupplier stop, Runnable done, int maxTicks)
        {
            this.action = action;
            this.stop = stop;
            this.done = done;
            this.maxTicks = maxTicks;
        }

        /** Builds and starts the named action with the given parameters, or null when the pack has no such action or it will not start. */
        static ActionScript start(Mascot caster, String name, java.util.Map<String, String> params,
                                  java.util.function.BooleanSupplier stop, Runnable done, int maxTicks)
        {
            var config = caster.getConfiguration();
            if (config == null || config.getActionBuilderFor(name) == null) return null;
            try
            {
                var action = config.buildAction(name, params);
                action.init(caster);
                return action.hasNext() ? new ActionScript(action, stop, done, maxTicks) : null;
            }
            catch (Exception | LinkageError cannotStart)
            {
                return null;
            }
        }

        @Override public boolean step(Mascot caster)
        {
            if (finished) return false;
            if (caster.isDragging() || caster.isDisposed()) return end(false);
            try
            {
                if (stop.getAsBoolean() || ++ticks > maxTicks || !action.hasNext()) return end(true);
                action.next();
                return action.hasNext() || end(true);
            }
            catch (Exception failed)
            {
                return end(true);
            }
        }

        private boolean end(boolean report)
        {
            finished = true;
            if (report && done != null) done.run();
            return false;
        }
    }

    /** First of the names that the caster's pack defines as an action, or null. */
    static String firstAction(Mascot caster, String... names)
    {
        var config = caster.getConfiguration();
        if (config == null) return null;
        for (String name : names) if (config.getActionBuilderFor(name) != null) return name;
        return null;
    }

    /** The x to stop at on a floor so the target is within the range: the target's x less the horizontal part of the reach. */
    static int stopX(Point centre, Point target, double range)
    {
        double dy = target.y - centre.y;
        double horizontal = Math.sqrt(Math.max(0, range * range - dy * dy)) * 0.85;
        return (int) Math.round(target.x - Integer.compare(target.x, centre.x) * horizontal);
    }

    /** Picks a point in reach without following the aim off the caster's current monitor. */
    static Point rangeLanding(Point anchor, Point centre, Point target, double range, Rectangle workArea)
    {
        Point end = leapEnd(anchor, centre, target, range * 0.7, false);
        int inset = Math.min(6, (workArea.width - 1) / 2);
        end.x = Math.max(workArea.x + inset, Math.min(end.x, workArea.x + workArea.width - 1 - inset));
        end.y = Math.max(workArea.y, Math.min(end.y, workArea.y + workArea.height));
        Point endCentre = new Point(end.x + centre.x - anchor.x, end.y + centre.y - anchor.y);
        return !end.equals(anchor) && inRange(endCentre, target, range) ? end : null;
    }

    /** A short arc from the caster to an attack or repositioning point. */
    static final class Leap implements MoveScript
    {
        private final Point start, end;
        private final double height;
        private final Runnable done;
        private final int duration, ceiling;
        private final Animation animation;
        private int tick;

        private Leap(Point start, Point end, double height, int duration, int ceiling, Animation animation, Runnable done)
        {
            this.start = new Point(start);
            this.end = end;
            this.height = height;
            this.duration = duration;
            this.ceiling = ceiling;
            this.animation = animation;
            this.done = done;
        }

        static Leap start(Mascot caster, Point target, Runnable done)
        {
            Point anchor = caster.getAnchor();
            double scale = caster.statScale();
            boolean onFloor = caster.getEnvironment().getFloor().isOn(anchor);
            Point end = leapEnd(anchor, caster.centre(), target, LEAP_REACH * scale, onFloor);
            double distance = anchor.distance(end);
            return distance < 1 ? null : new Leap(anchor, end, Math.min(LEAP_HEIGHT, 0.4 * distance) * scale,
                LEAP_TICKS, Integer.MIN_VALUE, null, done);
        }

        static Leap approach(Mascot caster, Point target, double range, Runnable done)
        {
            var env = caster.getEnvironment();
            var work = env.getWorkArea();
            Point anchor = caster.getAnchor();
            if (!env.getFloor().isOn(anchor) && !env.getCeiling().isOn(anchor) && !env.getWall().isOn(anchor)
                    && !work.getLeftBorder().isOn(anchor) && !work.getRightBorder().isOn(anchor)) return null;
            Rectangle area = work.toRectangle();
            if (area.isEmpty()) return null;
            Point end = rangeLanding(anchor, caster.centre(), target, range, area);
            if (end == null) return null;

            double scale = caster.statScale();
            double distance = anchor.distance(end);
            if (end.x != anchor.x) caster.setLookRight(end.x > anchor.x);
            return new Leap(anchor, end, Math.min(LEAP_HEIGHT * scale, 0.4 * distance),
                Math.max(LEAP_TICKS, (int) Math.ceil(distance / Math.max(1, 24 * scale))), area.y,
                jumpAnimation(caster, end), done);
        }

        private static Animation jumpAnimation(Mascot caster, Point end)
        {
            var config = caster.getConfiguration();
            if (config == null || config.getActionBuilderFor("Jumping") == null) return null;
            try {
                if (config.buildAction("Jumping", java.util.Map.of("TargetX", Integer.toString(end.x),
                        "TargetY", Integer.toString(end.y))) instanceof ActionBase action) {
                    action.init(caster);
                    return action.getAnimation();
                }
            } catch (Exception | LinkageError unavailable) {
                // A pack can use its current pose when it has no usable jump animation.
            }
            return null;
        }

        @Override public boolean step(Mascot caster)
        {
            if (caster.isDragging() || caster.isDisposed()) return false;
            if (tick >= duration)
            {
                if (done != null) done.run();
                return false;
            }
            Point at = leapPoint(start, end, ++tick / (double) duration, height);
            caster.setAnchorXY(at.x, Math.max(ceiling, at.y));
            if (animation != null) animation.getPoseAt(tick - 1).applyImage(caster);
            return true;
        }
    }
}
