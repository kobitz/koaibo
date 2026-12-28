package com.group_finity.mascot.environment;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;

/** A window's original rectangle with pointwise clipping by windows above it. */
public final class WindowSurface extends Area
{
    private List<Rectangle> occluders = List.of();
    private int count;
    private boolean mascotSurface;
    private boolean videoSurface;
    private SpriteOutline outline;

    public void update(Rectangle bounds, List<Rectangle> occluders, int count)
    {
        set(bounds);
        this.occluders = occluders;
        this.count = count;
        mascotSurface = false;
        videoSurface = false;
        outline = null;
        setVisible(true);
    }

    public void updateVideo(Rectangle bounds, List<Rectangle> occluders, int count)
    {
        update(bounds, occluders, count);
        videoSurface = true;
    }

    @Override
    public boolean isSyntheticSurface()
    {
        return videoSurface || mascotSurface;
    }

    public void updateMascot(Rectangle bounds)
    {
        updateMascot(new CollisionRegistry.Surface(bounds, null));
    }

    public void updateMascot(CollisionRegistry.Surface surface)
    {
        update(surface.bounds(), List.of(), 0);
        mascotSurface = true;
        outline = surface.outline();
    }

    public SpriteOutline outline() { return outline; }

    @Override
    public boolean isMascotSurface()
    {
        return mascotSurface;
    }

    public static Area findContact(List<Area> surfaces, Point anchor, boolean lookRight)
    {
        for (int i = 0; i < surfaces.size(); i++)
        {
            Area area = surfaces.get(i);
            if ((lookRight ? area.getLeftBorder() : area.getRightBorder()).isOn(anchor)
                || area.getTopBorder().isOn(anchor) || area.getBottomBorder().isOn(anchor)) return area;
        }
        return null;
    }

    @Override
    protected Point lostContact(boolean vertical, int fixed, int from, int to)
    {
        if (from == to) return null;
        boolean forward = to > from;
        int first = to;
        boolean found = false;
        for (int i = 0; i < count; i++)
        {
            Rectangle cover = occluders.get(i);
            if (cover == null) continue;
            int cross = vertical ? cover.x : cover.y;
            int width = vertical ? cover.width : cover.height;
            if (fixed < cross || fixed >= cross + width) continue;
            int start = vertical ? cover.y : cover.x;
            int end = start + (vertical ? cover.height : cover.width) - 1;
            if (end < start) continue;
            int hit = forward ? Math.max(start, from) : Math.min(end, from);
            if (forward ? hit <= end && hit <= first : hit >= start && hit >= first)
            {
                found = true;
                first = hit;
            }
        }
        if (!found) return null;
        return vertical ? new Point(fixed, first) : new Point(first, fixed);
    }

    @Override
    protected boolean edgeVisible(int x, int y)
    {
        for (int i = 0; i < count; i++)
        {
            Rectangle cover = occluders.get(i);
            if (cover != null && cover.contains(x, y)) return false;
        }
        return true;
    }
}
