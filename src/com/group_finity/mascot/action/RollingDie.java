package com.group_finity.mascot.action;

import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.Random;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.dice.DieBody;
import com.group_finity.mascot.dice.DieRenderer;
import com.group_finity.mascot.dice.Polyhedron;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.script.VariableMap;

/**
 * A polyhedral die simulated as a rigid body: it falls, bounces, tumbles and topples until it rests on a face of its
 * own accord, then says the face that came up. Never ends by itself.
 * Parameters: Sides (4, 6, 8, 10, 12, 20), Color (#rrggbb), Size (pixels at scale 1, default 64), InitialVX/VY,
 * Gravity, Bounce, RollDrag.
 */
public class RollingDie extends ActionBase {
    private DieBody body;
    private Polyhedron solid;
    private record Settings(int sides, Color color, int size, double gravity, double bounce, double friction) { }
    private record Launch(Settings settings, double vx, double vy) { }

    private Settings settings;
    private Launch launch;
    private MascotImage frame;
    private Rectangle frameBounds;
    private boolean placing;
    private final Random random = new Random();

    public RollingDie(java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap context) {
        super(schema, animations, context);
    }

    @Override
    public void init(final Mascot mascot) throws VariableException {
        super.init(mascot);
        settings = launch == null ? readSettings() : launch.settings();
        solid = Polyhedron.of(settings.sides());
        int size = settings.size();
        frameBounds = new Rectangle(0, 0, size, size);
        // The engine scales every frame by the mascot's own scale at draw time, so frames stay at base size.
        double scale = Math.max(0.05, mascot.getCurrentScale());
        body = new DieBody(solid, size * scale / 2, random);
        body.p[0] = mascot.getAnchor().x;
        body.p[1] = mascot.getAnchor().y;
        body.v[0] = launch == null ? eval("InitialVX", Number.class, 0).doubleValue() : launch.vx();
        body.v[1] = launch == null ? eval("InitialVY", Number.class, 0).doubleValue() : launch.vy();
        body.gravity = settings.gravity();
        body.restitution = settings.bounce();
        body.friction = settings.friction();
        double speed = Math.hypot(body.v[0], body.v[1]);
        placing = mascot.getUserData("MouseThrow") == Boolean.TRUE && speed <= 3;
        if (speed > 1) body.spinUp(speed, random);
        mascot.recordStat(com.group_finity.mascot.assistant.MascotStats.FELL, 1);
    }

    private Settings readSettings() throws VariableException {
        int sides = eval("Sides", Number.class, 6).intValue();
        if (!Polyhedron.supports(sides)) throw new VariableException("RollingDie: no d" + sides);
        String hex = eval("Color", String.class, "");
        Color color = DieRenderer.defaultColor(sides);
        try { if (hex.matches("#?[0-9A-Fa-f]{6}")) color = Color.decode(hex.startsWith("#") ? hex : "#" + hex); }
        catch (NumberFormatException ignored) { }
        int size = Math.max(16, (int) Math.round(eval("Size", Number.class, 64).doubleValue() * Mascot.getGlobalScaling()));
        return new Settings(sides, color, size, eval("Gravity", Number.class, 2).doubleValue(),
            eval("Bounce", Number.class, 0.45).doubleValue(), eval("Friction", Number.class, 0.55).doubleValue());
    }

    /** Screen-space diameter used to give menu dice separate launch positions. */
    public double diameter() {
        return body.radius * 2;
    }

    /** Copy the source die's evaluated properties, independent of XML expressions or cursor motion. */
    public void prepareReroll(RollingDie source, double vx, double vy) {
        launch = new Launch(source.settings, vx, vy);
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
        List<Area> windows = env.getWindowContactAreas();
        final int l = left, r = right, t = top;
        DieBody.Arena arena = new DieBody.Arena() {
            public int floor(int x, int lo, int hi) { return env.landingY(x, lo, hi); }
            public int left() { return l; }
            public int right() { return r; }
            public int ceiling() { return t; }
            public List<Area> windows() { return windows; }
        };
        boolean wasAsleep = body.asleep;
        boolean landed = (placing && tryStack(arena)) || body.step(arena);
        if (body.touched() || landed) placing = false;
        getMascot().setAnchorXY((int) Math.round(body.p[0]), (int) Math.round(body.p[1]));
        getAnimation().next(getMascot(), getTime());
        // The XML pose sets a fallback sprite each tick. Keep applying the last rendered frame while asleep.
        if (!wasAsleep || !body.asleep) {
            int size = settings.size();
            var image = DieRenderer.render(solid, body.r, size, settings.color(), 0);
            frame = new MascotImage(image, new Point(size / 2, size / 2));
        }
        getMascot().setProjectileImage(frame, frameBounds);
        if (wasAsleep && !body.asleep) getMascot().clearDiceRollResult();
        if (landed) announce(solid.numbers[DieRenderer.largestVisibleFace(solid, body.r)]);
    }

    private boolean tryStack(DieBody.Arena arena) {
        var mascot = getMascot();
        var manager = mascot.getManager();
        if (manager == null) return false;
        for (Mascot other : manager.getMascotList()) {
            if (other == mascot || !(other.getBehavior() instanceof UserBehavior behavior)
                || !(behavior.getAction() instanceof RollingDie support) || !support.body.asleep) continue;
            Rectangle bounds = CollisionRegistry.get(other.getId());
            if (bounds != null && body.tryStackOn(arena, support.body, bounds)) return true;
        }
        return false;
    }

    private void announce(int value) {
        if (getMascot().recordDiceRollResult(value)) return;
        String text = Integer.toString(value);
        if (solid.sides == 20 && value == 20) text = "Natural 20!";
        else if (solid.sides == 20 && value == 1) text = "Natural 1...";
        getMascot().say(text);
    }

}
