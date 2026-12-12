package com.group_finity.mascot;

import java.awt.Point;
import com.group_finity.mascot.environment.Border;
import com.group_finity.mascot.environment.FloorCeiling;
import com.group_finity.mascot.environment.Wall;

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
        private final Border surface;
        private final Point target;
        private final double range;
        private final Runnable done;
        private int ticks;

        private Approach(Border surface, Point target, double range, Runnable done)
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
                if (border.isOn(anchor) && (border instanceof FloorCeiling || border instanceof Wall))
                    return new Approach(border, new Point(target), range, done);
            return null;
        }

        @Override public boolean step(Mascot caster)
        {
            if (caster.isDragging() || caster.isDisposed() || !surface.isOn(caster.getAnchor())) return false;
            Point centre = caster.centre();
            if (inRange(centre, target, range * 0.95) || ++ticks > APPROACH_MAX_TICKS) return finish();
            int step = Math.max(1, (int) Math.round(APPROACH_STEP * caster.statScale()));
            Point anchor = caster.getAnchor();
            Point next;
            if (surface instanceof FloorCeiling line)
                next = new Point(stepToward(anchor.x, target.x, step, line.getLeft(), line.getRight()), line.getY());
            else if (surface instanceof Wall line)
                next = new Point(line.getX(), stepToward(anchor.y, target.y, step, line.getTop(), line.getBottom()));
            else return finish();
            if (next.equals(anchor)) return finish();
            if (surface instanceof FloorCeiling) caster.setLookRight(target.x >= anchor.x);
            caster.setAnchorXY(next.x, next.y);
            return true;
        }

        private boolean finish()
        {
            done.run();
            return false;
        }
    }

    /** A short arc from the caster to just short of the target. */
    static final class Leap implements MoveScript
    {
        private final Point start, end;
        private final double height;
        private int tick;

        Leap(Point start, Point end, double height)
        {
            this.start = start;
            this.end = end;
            this.height = height;
        }

        static Leap start(Mascot caster, Point target)
        {
            Point anchor = caster.getAnchor();
            double scale = caster.statScale();
            boolean onFloor = caster.getEnvironment().getFloor().isOn(anchor);
            Point end = leapEnd(anchor, caster.centre(), target, LEAP_REACH * scale, onFloor);
            double distance = anchor.distance(end);
            return distance < 1 ? null : new Leap(new Point(anchor), end, Math.min(LEAP_HEIGHT, 0.4 * distance) * scale);
        }

        @Override public boolean step(Mascot caster)
        {
            if (caster.isDragging() || caster.isDisposed() || tick >= LEAP_TICKS) return false;
            Point at = leapPoint(start, end, ++tick / (double) LEAP_TICKS, height);
            caster.setAnchorXY(at.x, at.y);
            return true;
        }
    }
}
