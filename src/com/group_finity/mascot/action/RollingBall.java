package com.group_finity.mascot.action;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.script.VariableMap;

/**
 * Embedded action for ball-shaped mascots: falls, bounces, rolls and spins its one sprite. Never ends by itself.
 * Parameters: Sprite (file in the image set), InitialVX, InitialVY, Gravity, Bounce (restitution 0-1), RollDrag.
 */
public class RollingBall extends ActionBase {
    private static final int ANGLE_STEPS = 72;
    private BallPhysics ball;
    private final Map<Long, MascotImage> cache = new HashMap<>();
    private BufferedImage source;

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
        ball.x = mascot.getAnchor().x;
        ball.y = mascot.getAnchor().y;
        ball.vx = eval("InitialVX", Number.class, 0).doubleValue();
        ball.vy = eval("InitialVY", Number.class, 0).doubleValue();
        ball.gravity = eval("Gravity", Number.class, 2).doubleValue();
        ball.restitution = eval("Bounce", Number.class, 0.6).doubleValue();
        ball.rollDrag = eval("RollDrag", Number.class, 0.02).doubleValue();
        mascot.recordStat(com.group_finity.mascot.assistant.MascotStats.FELL, 1);
    }

    @Override
    public boolean hasNext() throws VariableException { return true; }

    @Override
    protected void tick() throws LostGroundException, VariableException {
        var env = getEnvironment();
        var work = env.getWorkArea();
        var windows = env.getAllIE();
        boxes.clear();
        for (int i = 0; i < windows.size(); i++) {
            var a = windows.get(i);
            boxes.add(new int[] {a.getLeft(), a.getTop(), a.getRight(), a.getBottom()});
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
        ball.step((x, lo, hi) -> landing(env, x, lo, hi), left, right, top, boxes);
        getMascot().setAnchorXY((int) Math.round(ball.x), (int) Math.round(ball.y));
        draw();
        getAnimation().next(getMascot(), getTime());
        draw();
    }

    private final java.util.List<int[]> boxes = new java.util.ArrayList<>();
    private final Point probe = new Point();

    /** Floors the engine reports, plus the top of every window on this screen: the engine only lists the window
     *  nearest the anchor, which a fast, bouncing ball can be far from. */
    private int landing(com.group_finity.mascot.environment.MascotEnvironment env, int x, int lo, int hi) {
        int best = env.landingY(x, lo, hi);
        var windows = env.getAllIE();
        for (int i = 0; i < windows.size(); i++) {
            var area = windows.get(i);
            int top = area.getTop();
            if (top < lo || top > hi || top >= best) continue;
            probe.setLocation(x, top);
            if (area.getTopBorder().isOn(probe)) best = top;
        }
        return best;
    }

    private void draw() {
        int step = Math.floorMod((int) Math.round(ball.angle / (2 * Math.PI) * ANGLE_STEPS), ANGLE_STEPS);
        long key = ((long) ball.radius << 8) | step;
        MascotImage frame = cache.computeIfAbsent(key, k -> render(step));
        getMascot().setProjectileImage(frame, new Rectangle(0, 0, frame.getBufferedImage().getWidth(), frame.getBufferedImage().getHeight()));
    }

    private MascotImage render(int step) {
        int d = ball.radius * 2;
        BufferedImage out = new BufferedImage(d, d, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.rotate(step * 2 * Math.PI / ANGLE_STEPS, ball.radius, ball.radius);
        g.drawImage(source, 0, 0, d, d, null);
        g.dispose();
        return new MascotImage(out, new Point(ball.radius, d));
    }
}
