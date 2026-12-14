package com.group_finity.mascot.action;

import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.Random;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.dice.DieBody;
import com.group_finity.mascot.dice.DieRenderer;
import com.group_finity.mascot.dice.Polyhedron;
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
    private Color color;
    private int baseSize;
    private MascotImage frame;
    private boolean dirty = true;
    private final Random random = new Random();
    private final List<int[]> boxes = new java.util.ArrayList<>();
    private DieBody.Arena arena;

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
        body = new DieBody(solid, baseSize * scale / 2, random);
        body.p[0] = mascot.getAnchor().x;
        body.p[1] = mascot.getAnchor().y;      // the anchor is the die's centre
        body.v[0] = eval("InitialVX", Number.class, 0).doubleValue();
        body.v[1] = eval("InitialVY", Number.class, 0).doubleValue();
        body.gravity = eval("Gravity", Number.class, 2).doubleValue();
        body.restitution = eval("Bounce", Number.class, 0.45).doubleValue();
        body.friction = eval("Friction", Number.class, 0.55).doubleValue();
        double speed = Math.hypot(body.v[0], body.v[1]);
        if (speed > 1) body.spinUp(speed, random);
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
        boxes.clear();
        for (var area : env.getWindowContactAreas())
            if (area.isVisible()) boxes.add(new int[] {area.getLeft(), area.getTop(), area.getRight(), area.getBottom()});
        final int l = left, r = right, t = top;
        arena = new DieBody.Arena() {
            public int floor(int x, int lo, int hi) { return env.landingY(x, lo, hi); }
            public int left() { return l; }
            public int right() { return r; }
            public int ceiling() { return t; }
            public List<int[]> boxes() { return boxes; }
        };
        boolean landed = body.step(arena);
        if (landed) dirty = true;
        getMascot().setAnchorXY((int) Math.round(body.p[0]), (int) Math.round(body.p[1]));
        getAnimation().next(getMascot(), getTime());
        draw();
        if (landed) announce(solid.numbers[body.faceTowardViewer()]);
    }

    private void announce(int value) {
        String text = Integer.toString(value);
        if (solid.sides == 20 && value == 20) text = "Natural 20!";
        else if (solid.sides == 20 && value == 1) text = "Natural 1...";
        getMascot().say(text);
    }

    private void draw() {
        // The pose in actions.xml puts its own image on the mascot every tick, so ours goes back on every tick too.
        if (frame == null || !body.asleep || dirty) {
            var image = DieRenderer.render(solid, body.r, baseSize, color, 0);
            frame = new MascotImage(image, new Point(baseSize / 2, baseSize / 2));
            dirty = false;
        }
        getMascot().setProjectileImage(frame, new Rectangle(0, 0, baseSize, baseSize));
    }
}
