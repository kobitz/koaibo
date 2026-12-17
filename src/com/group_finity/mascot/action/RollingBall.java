package com.group_finity.mascot.action;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.script.VariableMap;

/**
 * Embedded action for ball-shaped mascots: falls, bounces, rolls and spins its one sprite. Never ends by itself.
 * IdleRollSpeed and IdleRollDelay optionally start a short roll after the ball comes to rest.
 */
public class RollingBall extends ActionBase {
    private static final int ANGLE_STEPS = 72;
    private BallPhysics ball;
    private final Map<Long, MascotImage> cache = new HashMap<>();
    private BufferedImage source;
    private double heldAngle;
    private Point blockedDirection;
    private Rectangle frameBounds;
    private MascotImage frame;

    public RollingBall(java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap context) {
        super(schema, animations, context);
    }

    @Override
    public void init(final com.group_finity.mascot.Mascot mascot) throws VariableException {
        super.init(mascot);
        try {
            source = javax.imageio.ImageIO.read(java.nio.file.Path.of("img", mascot.getImageSet(),
                eval("Sprite", String.class, "orb.png")).toFile());
        } catch (java.io.IOException e) {
            throw new VariableException("RollingBall sprite missing: " + e.getMessage(), e);
        }
        double scale = Math.max(0.05, mascot.getCurrentScale() * com.group_finity.mascot.Mascot.getGlobalScaling());
        ball = new BallPhysics((int) Math.max(1, Math.round(source.getWidth() * scale / 2)));
        ball.angle = heldAngle;
        heldAngle = 0;
        int diameter = ball.radius * 2;
        frameBounds = new Rectangle(0, 0, diameter, diameter);
        ball.x = mascot.getAnchor().x;
        ball.y = mascot.getAnchor().y;
        ball.vx = eval("InitialVX", Number.class, 0).doubleValue();
        ball.vy = eval("InitialVY", Number.class, 0).doubleValue();
        if (blockedDirection != null) {
            ball.vx = ItemDragCollision.releaseVelocity(ball.vx, blockedDirection.x);
            ball.vy = ItemDragCollision.releaseVelocity(ball.vy, blockedDirection.y);
            blockedDirection = null;
        }
        ball.gravity = eval("Gravity", Number.class, 2).doubleValue();
        ball.restitution = eval("Bounce", Number.class, 0.6).doubleValue();
        ball.rollDrag = eval("RollDrag", Number.class, 0.02).doubleValue();
        ball.idleRollSpeed = Math.max(0, eval("IdleRollSpeed", Number.class, 0).doubleValue()) * scale;
        ball.idleRollDelay = Math.max(1, eval("IdleRollDelay", Number.class, 60).intValue());
        ball.setScreenGravity(mascot.usesItemZGravity());
        CollisionRegistry.setAirborne(mascot.getId(), mascot.usesItemZGravity());
        ball.armCapture(mascot.getCapsule() != null && mascot.getUserData("MouseThrow") == Boolean.TRUE);
        if (mascot.getCapsule() != null) mascot.getCapsule().interruptTransfer();
        mascot.recordStat(com.group_finity.mascot.assistant.MascotStats.FELL, 1);
    }

    @Override
    public boolean hasNext() throws VariableException { return true; }

    @Override
    protected void tick() throws LostGroundException, VariableException {
        boolean screenGravity = getMascot().usesItemZGravity();
        ball.setScreenGravity(screenGravity);
        CollisionRegistry.setAirborne(getMascot().getId(), screenGravity && !ball.grounded);
        var env = getEnvironment();
        var work = env.getWorkArea();
        var capsule = getMascot().getCapsule();
        if (capsule != null && capsule.tick()) {
            ball.endCaptureFlight();
            draw();
            return;
        }
        int left = work.getLeftBorder().getX(), right = work.getRightBorder().getX(), top = work.getTopBorder().getY();
        if (env.isMultiscreen()) {
            // Allowed to cross monitors: the walls are the outer edges of all screens together.
            left = Integer.MAX_VALUE; right = Integer.MIN_VALUE; top = Integer.MAX_VALUE;
            for (var screen : env.getComplexScreen().getAreas()) {
                left = Math.min(left, screen.getLeft());
                right = Math.max(right, screen.getRight());
                top = Math.min(top, screen.getTop());
            }
        }
        ball.step(env::landingY, left, right, top, env.getWindowContactAreas());
        CollisionRegistry.setAirborne(getMascot().getId(), screenGravity && !ball.grounded);
        if (capsule != null && ball.captureThisStep) {
            double hit = capsule.catchAlong(ball.flightX, ball.flightY, ball.flightDX, ball.flightDY,
                ball.radius, ball.firstImpact);
            if (Double.isFinite(hit)) {
                ball.x = ball.flightX + ball.flightDX * hit;
                ball.y = ball.flightY + ball.flightDY * hit + ball.radius;
                ball.vx = ball.vy = 0;
                ball.endCaptureFlight();
            }
        }
        getMascot().setAnchorXY((int) Math.round(ball.x), (int) Math.round(ball.y));
        getAnimation().next(getMascot(), getTime());
        draw();
    }

    private void draw() {
        frame = frameAt(ball.angle);
        applyFrame();
    }

    private MascotImage frameAt(double angle) {
        int step = Math.floorMod((int) Math.round(angle / (2 * Math.PI) * ANGLE_STEPS), ANGLE_STEPS);
        long key = ((long) ball.radius << 8) | step;
        return cache.computeIfAbsent(key, k -> render(step));
    }

    void applyFrame() {
        if (frame != null) getMascot().setProjectileImage(frame, frameBounds);
    }

    void resumeDrag(RollingBall previous, Point blockedDirection) {
        if (previous.ball != null) heldAngle = previous.ball.angle;
        this.blockedDirection = blockedDirection;
    }

    void turnWhileDragged(double turn, Predicate<MascotImage> fits) {
        if (ball == null || Math.abs(turn) < 0.2) return;
        double angle = ball.angle + turn / ball.radius;
        MascotImage next = frameAt(angle);
        if (!fits.test(next)) return;
        ball.angle = angle;
        frame = next;
        applyFrame();
    }

    void pushedByDrag(Point move, Point clearance) {
        if (ball == null) return;
        ball.x += move.x;
        ball.y += move.y;
        ball.vx = ItemDragCollision.pushVelocity(ball.vx, move.x, clearance.x);
        ball.vy = ItemDragCollision.pushVelocity(ball.vy, move.y, clearance.y);
        ball.grounded = false;
        ball.endCaptureFlight();
        getMascot().setAnchorXY((int) Math.round(ball.x), (int) Math.round(ball.y));
    }

    private MascotImage render(int step) {
        int d = ball.radius * 2;
        BufferedImage out = new BufferedImage(d, d, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.rotate(step * 2 * Math.PI / ANGLE_STEPS, ball.radius, ball.radius);
        g.drawImage(source, 0, 0, d, d, null);
        g.dispose();
        return MascotImage.fromStraightAlpha(out, new Point(ball.radius, d));
    }
}
