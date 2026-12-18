package com.group_finity.mascot.action;

import java.awt.Point;
import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.Wall;

/** Opt-in swept leading-edge contact for airborne poses. No sprite scans. */
final class AirWallContact {
    static final String KEY = "airWallContactPending";
    static final String DEFAULT_BEHAVIOR = "AirWallGrab";
    private AirWallContact() {}

    // Return fraction of the motion at contact, or NaN for no approaching contact.
    static double crossing(int start, int end, int wall, int reach) {
        int direction = Integer.compare(end, start);
        if (direction == 0 || reach <= 0) return Double.NaN;
        long gap = ((long)wall - start) * direction;
        if (gap < 0 || gap > (long)Math.abs((long)end-start) + reach) return Double.NaN;
        return Math.max(0.0, (gap-reach)/(double)Math.abs((long)end-start));
    }

    static boolean check(Mascot m, int x0, int y0, int x1, int y1,
                         double nativeReach, double nativeRise) {
        return check(m, x0, y0, x1, y1, nativeReach, nativeRise, DEFAULT_BEHAVIOR);
    }

    static boolean check(Mascot m, int x0, int y0, int x1, int y1,
                         double nativeReach, double nativeRise, String behavior) {
        if (nativeReach <= 0 || x0 == x1) return false;
        final int reach = Math.max(1, (int)Math.round(nativeReach*m.statScale()));
        final int rise = (int)Math.round(nativeRise*m.statScale());
        final boolean right = x1 > x0;
        final var env = m.getEnvironment();
        final Area work = env.getWorkArea();
        final var windows = env.getWindowContactAreas();
        final int oldX = m.getAnchor().x, oldY = m.getAnchor().y;
        final boolean oldFacing = m.isLookRight();
        double best = Double.POSITIVE_INFINITY;
        int hitX = 0, hitY = 0;
        try {
            for (int i = 0; i <= windows.size(); i++) {
                Area area = i == windows.size() ? work : windows.get(i);
                boolean rightBorder = area == work ? right : !right;
                Wall wall = rightBorder ? area.getRightBorder() : area.getLeftBorder();
                if (!area.isVisible()) continue;
                double t = crossing(x0,x1,wall.getX(),reach);
                if (!Double.isFinite(t) || t >= best) continue;
                int y = (int)Math.round(y0+(y1-y0)*t)-rise;
                // Do not grab an extension of a wall or turn a floor landing into a grab.
                if (y <= wall.getTop() || y >= wall.getBottom()) continue;
                m.setLookRight(right);
                m.setAnchorXY(wall.getX(),y);
                // Reuse engine wall policy (screen loop, monitor seams, active window).
                if (env.getWall(true) != wall) continue;
                best=t; hitX=wall.getX(); hitY=y;
            }
        } finally {
            m.setAnchorXY(oldX,oldY); m.setLookRight(oldFacing);
        }
        if (!Double.isFinite(best)) return false;
        m.setLookRight(right); m.setAnchorXY(hitX,hitY);
        m.setUserData("jumpExitVelocityX",0);
        m.setUserData("jumpCurrentTargetX",null);
        m.setUserData("jumpCurrentTargetY",null);
        m.setUserData(KEY, behavior);
        return true;
    }
}
