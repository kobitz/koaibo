package com.group_finity.mascot.action;

import java.awt.Point;
import java.util.List;
import com.group_finity.mascot.environment.Area;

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
    private boolean screenGravity;
    private double height, heightVelocity;
    public final int radius;
    private final Point probe = new Point();
    double flightX, flightY, flightDX, flightDY, firstImpact;
    double idleRollSpeed;
    int idleRollDelay = 60;
    private int idleTicks;
    private int idleDirection = 1;
    private boolean captureFlight;
    boolean captureThisStep;
    public double gravity = 2, restitution = 0.6, airDrag = 0.01, rollDrag = 0.02, rest = 2.5;

    public BallPhysics(int radius) { this.radius = Math.max(1, radius); }

    /**
     * Advances one tick.
     * @param landing first floor between two y values at an x (the Fall rule), or NO_FLOOR
     * @param left   inner x of the left wall; right likewise
     * @param ceiling y of the ceiling the ball's top bounces off
     */
    public void step(Landing landing, int left, int right, int ceiling) {
        step(landing, left, right, ceiling, java.util.List.of());
    }

    void armCapture(boolean thrownByMouse) {
        captureFlight = thrownByMouse && Math.hypot(vx, vy) >= 5;
    }

    void endCaptureFlight() {
        captureFlight = false;
        captureThisStep = false;
    }

    private void startIdleRoll() {
        if (idleRollSpeed <= 0 || !grounded || vx != 0 || screenGravity && vy != 0) {
            idleTicks = 0;
            return;
        }
        if (++idleTicks < idleRollDelay) return;
        vx = idleDirection * idleRollSpeed;
        idleDirection = -idleDirection;
        idleTicks = 0;
    }

    void setScreenGravity(boolean enabled) {
        if (screenGravity == enabled) return;
        screenGravity = enabled;
        height = enabled ? radius : 0;
        heightVelocity = 0;
        grounded = false;
    }

    /** As above, with exposed sides and undersides of interactive windows. */
    public void step(Landing landing, int left, int right, int ceiling, List<Area> windows) {
        boolean wasGrounded = grounded;
        startIdleRoll();
        captureThisStep = captureFlight;
        if (screenGravity) y = Math.max(y, ceiling + 2 * radius);
        double oldY = y, oldX = x;
        if (!screenGravity) vy += gravity;
        vx -= vx * airDrag;
        flightX = oldX;
        flightY = oldY - radius;
        flightDX = vx;
        flightDY = vy;
        firstImpact = Double.POSITIVE_INFINITY;
        x += vx;
        y += vy;

        double side = Double.POSITIVE_INFINITY;
        int sideX = 0;
        if (x - radius < left) { sideX = left + radius; side = contactTime(sideX - oldX, vx); }
        else if (x + radius > right) { sideX = right - radius; side = contactTime(sideX - oldX, vx); }
        double underside = Double.POSITIVE_INFINITY;
        int undersideY = 0;
        if (y - 2 * radius < ceiling) {
            undersideY = ceiling + 2 * radius;
            // A freshly called ball can spawn above the screen. Its fall enters through the top.
            if (vy < 0 || oldY >= undersideY) underside = contactTime(undersideY - oldY, vy);
        }
        for (Area area : windows) {
            if (!area.isVisible()) continue;
            if (vx != 0) {
                boolean rightward = vx > 0;
                int edge = rightward ? area.getLeft() : area.getRight();
                int contactX = edge + (rightward ? -radius : radius);
                double time = (contactX - oldX) / vx;
                if (time >= 0 && time <= 1 && time < side) {
                    double centerY = flightY + time * vy;
                    if (centerY >= area.getTop() && centerY < area.getBottom()) {
                        probe.setLocation(edge, (int) centerY);
                        if ((rightward ? area.getLeftBorder() : area.getRightBorder()).isOn(probe)) {
                            side = time;
                            sideX = contactX;
                        }
                    }
                }
            }
            if (vy < 0) {
                int contactY = area.getBottom() + 2 * radius;
                double time = (contactY - oldY) / vy;
                if (time >= 0 && time <= 1 && time < underside) {
                    probe.setLocation((int) Math.round(oldX + time * vx), area.getBottom());
                    if (area.getBottomBorder().isOn(probe)) {
                        underside = time;
                        undersideY = contactY;
                    }
                }
            }
        }
        if (side <= 1) {
            x = sideX;
            vx = -vx * restitution;
            firstImpact = side;
        }
        if (underside <= 1) {
            y = undersideY;
            vy = Math.abs(vy) * restitution;
            firstImpact = Math.min(firstImpact, underside);
        }
        grounded = false;
        if (vy >= 0) {
            int floor = landing.find((int) Math.round(x), (int) Math.floor(oldY) - 2, (int) Math.ceil(y));
            if (floor != NO_FLOOR) {
                firstImpact = Math.min(firstImpact, contactTime(floor - oldY, flightDY));
                y = floor;
                if (screenGravity || vy > rest) vy = -vy * restitution;
                else { vy = 0; grounded = true; }
                if (grounded) {
                    vx -= vx * rollDrag;
                    if (Math.abs(vx) < 0.05) vx = 0;
                }
            }
        }
        if (screenGravity) {
            if (!wasGrounded) {
                heightVelocity -= gravity;
                height += heightVelocity;
            }
            if (height <= 0) {
                double impact = heightVelocity == 0 ? 0 : 1 - height / heightVelocity;
                firstImpact = Math.min(firstImpact, Math.max(0, impact));
                height = 0;
                heightVelocity = -heightVelocity > rest ? -heightVelocity * restitution : 0;
                grounded = heightVelocity == 0;
                if (grounded) {
                    vx *= 1 - rollDrag;
                    vy *= 1 - rollDrag;
                    if (Math.abs(vx) < 0.05) vx = 0;
                    if (Math.abs(vy) < 0.05) vy = 0;
                }
            }
        }
        if (Double.isFinite(firstImpact)) captureFlight = false;
        rollDistance(screenGravity ? Math.copySign(Math.hypot(vx, vy), vx == 0 ? vy : vx) : vx);
    }

    void rollDistance(double distance) {
        angle += distance / radius;
    }

    private static double contactTime(double distance, double displacement) {
        return displacement == 0 ? 0 : Math.max(0, Math.min(1, distance / displacement));
    }
}
