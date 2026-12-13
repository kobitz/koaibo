package com.group_finity.mascot.action;

/**
 * Rigid-ball motion with no engine dependencies: gravity, restitution bounces off floors, walls and ceiling,
 * rolling friction on the ground, and spin that follows the ground speed. Positions are the contact point at the
 * bottom of the ball; screen y grows downward.
 */
public final class BallPhysics {
    public static final int NO_FLOOR = Integer.MAX_VALUE;

    @FunctionalInterface public interface Landing { int find(int x, int lowY, int highY); }

    public double x, y, vx, vy, angle;
    public boolean grounded;
    public final int radius;
    public double gravity = 2, restitution = 0.6, airDrag = 0.01, rollDrag = 0.02, rest = 2.5;

    public BallPhysics(int radius) { this.radius = Math.max(1, radius); }

    /**
     * Advances one tick.
     * @param landing first floor between two y values at an x (the Fall rule), or NO_FLOOR
     * @param left   inner x of the left wall; right likewise
     * @param ceiling y of the ceiling the ball's top bounces off
     */
    public void step(Landing landing, int left, int right, int ceiling) {
        double oldY = y;
        vy += gravity;
        vx -= vx * airDrag;
        x += vx;
        y += vy;
        if (x - radius < left) { x = left + radius; vx = Math.abs(vx) * restitution; }
        else if (x + radius > right) { x = right - radius; vx = -Math.abs(vx) * restitution; }
        if (y - 2 * radius < ceiling) { y = ceiling + 2 * radius; vy = Math.abs(vy) * restitution; }
        grounded = false;
        if (vy >= 0) {
            int floor = landing.find((int) Math.round(x), (int) Math.floor(oldY) - 2, (int) Math.ceil(y));
            if (floor != NO_FLOOR) {
                y = floor;
                if (vy > rest) vy = -vy * restitution;
                else { vy = 0; grounded = true; }
                if (grounded) {
                    vx -= vx * rollDrag;
                    if (Math.abs(vx) < 0.05) vx = 0;
                }
            }
        }
        angle += vx / radius;
    }
}
