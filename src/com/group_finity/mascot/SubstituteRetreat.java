package com.group_finity.mascot;

import java.awt.Point;
import com.group_finity.mascot.environment.Border;
import com.group_finity.mascot.environment.FloorCeiling;
import com.group_finity.mascot.environment.Wall;

/** Short backward slide along the surface supporting a Substitute caster. */
final class SubstituteRetreat implements MoveScript
{
    private static final int TICKS = 8;
    private final Border surface;
    private final int start;
    private final int end;
    private int tick;

    private SubstituteRetreat(Border surface, int start, int end)
    {
        this.surface = surface;
        this.start = start;
        this.end = end;
    }

    static SubstituteRetreat start(Mascot caster, Point aim)
    {
        var environment = caster.getEnvironment();
        Point anchor = caster.getAnchor();
        int distance = Math.max(1, (int)Math.round(64 * caster.statScale()));
        Border floor = environment.getFloor();
        Border ceiling = environment.getCeiling();
        for (Border border : new Border[] {floor, ceiling, environment.getWall()})
        {
            if (!border.isOn(anchor)) continue;
            if (border instanceof FloorCeiling line)
            {
                int direction = away(anchor.x, aim.x, caster.isLookRight() ? -1 : 1);
                int end = clamp(anchor.x + direction * distance, line.getLeft(), line.getRight());
                return end == anchor.x ? null : new SubstituteRetreat(line, anchor.x, end);
            }
            if (border instanceof Wall line)
            {
                int direction = away(anchor.y, aim.y, 0);
                int end = clamp(anchor.y + direction * distance, line.getTop(), line.getBottom());
                return end == anchor.y ? null : new SubstituteRetreat(line, anchor.y, end);
            }
        }
        return null;
    }

    @Override public boolean step(Mascot caster)
    {
        if (tick >= TICKS || caster.isDragging() || !surface.isOn(caster.getAnchor())) return false;
        int along = start + (end - start) * ++tick / TICKS;
        if (surface instanceof FloorCeiling line)
            caster.setAnchorXY(clamp(along, line.getLeft(), line.getRight()), line.getY());
        else if (surface instanceof Wall line)
            caster.setAnchorXY(line.getX(), clamp(along, line.getTop(), line.getBottom()));
        return true;
    }

    static int away(int position, int aim, int samePosition)
    {
        return aim == position ? samePosition : Integer.compare(position, aim);
    }

    private static int clamp(int value, int min, int max)
    {
        return Math.max(min, Math.min(max, value));
    }
}
