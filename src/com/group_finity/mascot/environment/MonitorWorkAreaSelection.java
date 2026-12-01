package com.group_finity.mascot.environment;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Set;

/** Pure selection from a shared, immutable monitor snapshot. No Win32 calls. */
public final class MonitorWorkAreaSelection {
    public record Monitor(Rectangle full,Rectangle work) { }

    private MonitorWorkAreaSelection() { }

    /** Returns the selected monitor's cached rectangle; callers must not mutate it. */
    public static Rectangle select(Monitor[] monitors,Set<Rectangle> fullscreen,Point point) {
        if(monitors.length==0) return null;
        Monitor best=null;
        long bestDistance=Long.MAX_VALUE;
        for(Monitor monitor:monitors) {
            Rectangle m=monitor.full();
            long dx=point.x<m.x ? (long)m.x-point.x
                : point.x>=m.x+m.width ? (long)point.x-(m.x+m.width-1L) : 0;
            long dy=point.y<m.y ? (long)m.y-point.y
                : point.y>=m.y+m.height ? (long)point.y-(m.y+m.height-1L) : 0;
            long distance=dx*dx+dy*dy;
            if(distance<bestDistance) {bestDistance=distance;best=monitor;}
        }
        return fullscreen.contains(best.full()) ? best.full() : best.work();
    }
}
