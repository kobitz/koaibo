package com.group_finity.mascot.action;

import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.Random;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.dice.DieMotion;
import com.group_finity.mascot.dice.DieRoll;
import com.group_finity.mascot.dice.DieRenderer;
import com.group_finity.mascot.dice.Polyhedron;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.script.VariableMap;

/**
 * A polyhedral die that falls, bounces and tumbles with real 3D faces, then turns the face it came to rest on toward
 * the viewer and says the result. Never ends by itself.
 * Parameters: Sides (4, 6, 8, 10, 12, 20), Color (#rrggbb), Size (pixels at scale 1, default 64), InitialVX/VY,
 * Gravity, Bounce, RollDrag.
 */
public class RollingDie extends ActionBase {
    private static final double FILL = 0.9;   // physics radius as a share of the drawn circumradius

    private BallPhysics ball;
    private DieMotion motion;
    private Polyhedron solid;
    private Color color;
    private int baseSize;
    private MascotImage frame;
    private boolean announced;
    private DieRoll roll;
    private final Random random = new Random();

    public RollingDie(java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap context) {
        super(schema, animations, context);
    }

    @Override
    public void init(final Mascot mascot) throws VariableException {
        super.init(mascot);
        int sides = eval("Sides", Number.class, 6).intValue();
        if (!Polyhedron.supports(sides)) throw new VariableException("RollingDie: no d" + sides);
        solid = Polyhedron.of(sides);
        String hex = eval("Color", String.class, "");
        color = DieRenderer.defaultColor(sides);
        try { if (hex.matches("#?[0-9A-Fa-f]{6}")) color = Color.decode(hex.startsWith("#") ? hex : "#" + hex); }
        catch (NumberFormatException ignored) { }
        baseSize = Math.max(16, (int) Math.round(eval("Size", Number.class, 64).doubleValue() * Mascot.getGlobalScaling()));
        // The engine scales every frame by the mascot's own scale at draw time, so frames stay at base size.
        double scale = Math.max(0.05, mascot.getCurrentScale());
        ball = new BallPhysics((int) Math.max(1, Math.round(FILL * baseSize * scale / 2)));
        ball.x = mascot.getAnchor().x;
        ball.y = mascot.getAnchor().y;
        ball.vx = eval("InitialVX", Number.class, 0).doubleValue();
        ball.vy = eval("InitialVY", Number.class, 0).doubleValue();
        ball.gravity = eval("Gravity", Number.class, 2).doubleValue();
        ball.restitution = eval("Bounce", Number.class, 0.5).doubleValue();
        ball.rollDrag = eval("RollDrag", Number.class, 0.12).doubleValue();
        motion = new DieMotion(solid, random);
        double speed = Math.hypot(ball.vx, ball.vy);
        if (speed > 1) motion.kick(speed, ball.radius);
        roll = new DieRoll(motion, ball);
        mascot.recordStat(com.group_finity.mascot.assistant.MascotStats.FELL, 1);
    }

    @Override
    public boolean hasNext() throws VariableException { return true; }

    @Override
    protected void tick() throws LostGroundException, VariableException {
        var env = getEnvironment();
        var work = env.getWorkArea();
        int left = work.getLeftBorder().getX(), right = work.getRightBorder().getX(), top = work.getTopBorder().getY();
        if (env.isMultiscreen()) {
            left = Integer.MAX_VALUE; right = Integer.MIN_VALUE; top = Integer.MAX_VALUE;
            for (var screen : env.getComplexScreen().getAreas()) {
                left = Math.min(left, screen.getLeft());
                right = Math.max(right, screen.getRight());
                top = Math.min(top, screen.getTop());
            }
        }
        ball.step(env::landingY, left, right, top, env.getWindowContactAreas());
        advanceSpin();
        getMascot().setAnchorXY((int) Math.round(ball.x), (int) Math.round(ball.y));
        getAnimation().next(getMascot(), getTime());
        draw();
    }

    private void advanceSpin() {
        int landed = roll.update(ball);
        if (landed >= 0) {
            frame = null;
            announce(solid.numbers[landed]);
        } else if (!roll.settled()) {
            announced = false;
        }
    }

    private void announce(int value) {
        if (announced) return;
        announced = true;
        String text = Integer.toString(value);
        if (solid.sides == 20 && value == 20) text = "Natural 20!";
        else if (solid.sides == 20 && value == 1) text = "Natural 1...";
        getMascot().say(text);
    }

    private void draw() {
        if (frame == null || !roll.settled()) {
            var image = DieRenderer.render(solid, roll.motion.view(), baseSize, color, roll.motion.uprightBlend());
            int r = baseSize / 2;
            frame = new MascotImage(image, new Point(r, r + (int) Math.round(FILL * baseSize / 2)));
        }
        getMascot().setProjectileImage(frame, new Rectangle(0, 0, baseSize, baseSize));
    }
}
