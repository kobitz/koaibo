package com.group_finity.mascot.dice;

import com.group_finity.mascot.action.BallPhysics;

/** Ties a die's tumbling to its ball physics: kicks on impacts, spins with the roll, settles when it stops. */
public final class DieRoll {
    public final DieMotion motion;
    private double lastVx, lastVy;
    private boolean settled;
    private int face = -1;

    public DieRoll(DieMotion motion, BallPhysics ball) {
        this.motion = motion;
        lastVx = ball.vx;
        lastVy = ball.vy;
    }

    public boolean settled() { return settled; }

    /** Advances one tick after the physics step. Returns the landed face on the tick the die finishes settling, else -1. */
    public int update(BallPhysics ball) {
        boolean impact = (lastVy > 0 && ball.vy <= 0) || (lastVx * ball.vx < 0 && Math.abs(lastVx) > 1);
        double speed = Math.hypot(lastVx, lastVy);
        lastVx = ball.vx;
        lastVy = ball.vy;
        if (settled) {
            if (ball.grounded && Math.abs(ball.vx) <= 1.0) return -1;
            settled = false;
        }
        if (motion.settling()) {
            if (!ball.grounded && Math.abs(ball.vy) > 4) motion.cancelSettle();
            else if (motion.settleStep()) {
                settled = true;
                return face;
            }
            return -1;
        }
        if (impact) motion.kick(speed, ball.radius);
        motion.tumble(ball.grounded ? 0.96 : 0.995, ball.grounded ? ball.vx / ball.radius * 0.5 : 0);
        if (ball.grounded && Math.abs(ball.vx) < 0.4 && motion.spinSpeed() < 0.03) {
            face = motion.faceTowardViewer();
            motion.settleOn(face);
        }
        return -1;
    }
}
