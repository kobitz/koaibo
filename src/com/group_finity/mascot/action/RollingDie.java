package com.group_finity.mascot.action;

import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.dice.DiceTheme;
import com.group_finity.mascot.dice.DiceThemes;
import com.group_finity.mascot.dice.DieBody;
import com.group_finity.mascot.dice.DieRenderer;
import com.group_finity.mascot.dice.Polyhedron;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.environment.SpriteOutline;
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
    private RollingDie heldSource;
    private volatile boolean liftPending;
    private Point blockedDirection;
    private MascotImage frame;
    private Rectangle frameBounds;
    private boolean placing;
    /** The number showing, 0 while moving; picks the theme. */
    private int rolled;
    private DiceTheme frameTheme;
    private long framedAt;
    /** Animated themes redraw a resting die about eight times a second. */
    private static final long EFFECT_FRAME_MS = 120;
    private final Random random = new Random();

    public RollingDie(java.util.ResourceBundle schema, final List<Animation> animations, final VariableMap context) {
        super(schema, animations, context);
    }

    @Override
    public void init(final Mascot mascot) throws VariableException {
        super.init(mascot);
        settings = launch == null ? readSettings() : launch.settings();
        int size = settings.size();
        frameBounds = new Rectangle(0, 0, size, size);
        // The engine scales every frame by the mascot's own scale at draw time, so frames stay at base size.
        double scale = Math.max(0.05, mascot.getCurrentScale());
        double radius = size * scale / 2;
        RollingDie source = heldSource;
        heldSource = null;
        boolean reuse = source != null && source.body != null && source.solid.sides == settings.sides()
            && source.body.radius == radius;
        solid = reuse ? source.solid : Polyhedron.of(settings.sides());
        body = reuse ? source.body : new DieBody(solid, radius, random);
        body.setSpriteSize(size);
        if (reuse && settings.size() == source.settings.size() && settings.color().equals(source.settings.color()))
        {
            frame = source.frame;
            frameTheme = source.frameTheme;
        }
        rolled = reuse ? source.rolled : 0;
        if (reuse) Arrays.fill(body.w, 0);
        if (source != null && source.body != null && !reuse) {
            System.arraycopy(source.body.r, 0, body.r, 0, body.r.length);
            source.endStackSupport();
        }
        body.p[0] = mascot.getAnchor().x;
        body.p[1] = mascot.getAnchor().y;
        body.v[0] = launch == null ? eval("InitialVX", Number.class, 0).doubleValue() : launch.vx();
        body.v[1] = launch == null ? eval("InitialVY", Number.class, 0).doubleValue() : launch.vy();
        if (blockedDirection != null) {
            body.v[0] = ItemDragCollision.releaseVelocity(body.v[0], blockedDirection.x);
            body.v[1] = ItemDragCollision.releaseVelocity(body.v[1], blockedDirection.y);
            blockedDirection = null;
        }
        body.gravity = settings.gravity();
        body.restitution = settings.bounce();
        body.friction = settings.friction();
        double speed = Math.hypot(body.v[0], body.v[1]);
        boolean mouseThrow = mascot.getUserData("MouseThrow") == Boolean.TRUE;
        boolean screenGravity = mascot.usesItemZGravity();
        body.setScreenGravity(screenGravity, screenGravity);
        CollisionRegistry.setAirborne(mascot.getId(), screenGravity);
        placing = !screenGravity && mouseThrow && speed <= 3;
        if (reuse && speed > 0.35) body.wake();
        liftPending = !screenGravity && source != null && mouseThrow && body.v[1] < -1 && mascot.getManager() != null;
        if (liftPending) mascot.getManager().queueDieLift(this);
        else if (speed > 1) body.spinUp(speed, random);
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

    public boolean isMenuRoll() { return launch != null; }

    /** Copy the source die's evaluated properties, independent of XML expressions or cursor motion. */
    public void prepareReroll(RollingDie source, double vx, double vy) {
        launch = new Launch(source.settings, vx, vy);
    }

    void endStackSupport() {
        if (body != null) body.endStackSupport();
    }

    void resumeDrag(RollingDie source, Point blockedDirection) {
        heldSource = source;
        this.blockedDirection = blockedDirection;
    }

    boolean canCarrySideways(int previousX, int dx, int dy) {
        if (body == null || !body.asleep || dy != 0) return false;
        double traction = Math.min(3, Math.max(1, 2 * body.gravity * body.friction));
        return Math.abs(dx - previousX) <= traction && Math.abs(dx) <= body.radius * 0.25;
    }

    /** Resolve a throw through the touching column before any dice integrate this tick. */
    public List<Mascot> transferLift(List<Mascot> mascots) {
        if (!liftPending) return List.of();
        liftPending = false;
        Mascot base = getMascot();
        if (!base.isAnimating() || activeDie(base) != this || base.isDisposed()) return List.of();

        List<RollingDie> column = new ArrayList<>();
        column.add(this);
        var lower = CollisionRegistry.surface(base.getId());
        while (lower != null) {
            RollingDie nearest = null;
            CollisionRegistry.Surface uppermostContact = null;
            Mascot support = column.get(column.size() - 1).getMascot();
            for (Mascot candidate : mascots) {
                if (candidate.isDisposed() || !candidate.isAnimating()
                    || !CollisionRegistry.canCollide(support.getId(), candidate.getId())) continue;
                RollingDie die = activeDie(candidate);
                if (die == null || die.body == null || die.liftPending) continue;
                var upper = CollisionRegistry.surface(candidate.getId());
                if (upper == null || !touchingAbove(lower, upper)) continue;
                if (uppermostContact == null || upper.bounds().getMaxY() > uppermostContact.bounds().getMaxY()) {
                    nearest = die;
                    uppermostContact = upper;
                }
            }
            if (nearest == null) break;
            column.add(nearest);
            lower = uppermostContact;
        }
        int compressed = 1;
        double speedSum = body.v[1];
        while (compressed < column.size() && column.get(compressed).body.v[1] > speedSum / compressed) {
            speedSum += column.get(compressed++).body.v[1];
        }
        if (compressed > 1) {
            double[] incoming = column.subList(0, compressed).stream().mapToDouble(die -> die.body.v[1]).toArray();
            double[] outgoing = liftSpeeds(incoming);
            for (int i = 0; i < compressed; i++) {
                RollingDie die = column.get(i);
                if (die.body.asleep) die.getMascot().clearDiceRollResult();
                die.body.wake();
                die.body.v[1] = outgoing[i];
                die.placing = false;
            }
        }
        double speed = Math.hypot(body.v[0], body.v[1]);
        if (speed > 1) body.spinUp(speed, random);
        return column.size() > 1 ? column.stream().map(RollingDie::getMascot).toList() : List.of();
    }

    private static boolean touchingAbove(CollisionRegistry.Surface lower, CollisionRegistry.Surface upper) {
        Rectangle base = lower.bounds(), rider = upper.bounds();
        return rider.getCenterY() < base.getCenterY() && Math.abs(rider.getMaxY() - base.y) <= 3
            && Math.abs(SpriteOutline.gap(rider, upper.outline(), base, lower.outline(), false)) <= 3;
    }

    /** Equal-mass contact shares normal momentum, with a damped rebound that separates the column. */
    static double[] liftSpeeds(double[] incoming) {
        double sum = 0;
        for (double speed : incoming) sum += speed;
        double mean = sum / incoming.length;
        double energy = 0;
        for (double speed : incoming) energy += (speed - mean) * (speed - mean);
        double spread = Math.min(Math.abs(mean) * 0.6, 0.5 * Math.sqrt(energy / incoming.length));
        double[] outgoing = new double[incoming.length];
        for (int i = 0; i < outgoing.length; i++) {
            outgoing[i] = mean + spread * (1 - 2.0 * i / (outgoing.length - 1));
        }
        return outgoing;
    }

    public static boolean risingAfterLift(Mascot mascot) {
        RollingDie die = activeDie(mascot);
        return die != null && die.body != null && !die.body.asleep && die.body.v[1] < 0;
    }

    private static RollingDie activeDie(Mascot mascot) {
        return mascot.getBehavior() instanceof UserBehavior behavior && behavior.getAction() instanceof RollingDie die
            ? die : null;
    }

    void applyFrame() {
        if (frame != null) getMascot().setProjectileImage(frame, frameBounds);
    }

    boolean restsOn(RollingDie support, Rectangle upper, Rectangle lower) {
        if (body == null || !body.asleep || support.body == null || !support.body.asleep) return false;
        if (body.seatedOn(support.body)) return true;
        // A rolling die can also settle naturally on a broad face without an assisted seat.
        return Math.abs(upper.y + upper.height - lower.y) <= 3
            && upper.getCenterY() < lower.getCenterY()
            && upper.getCenterX() >= lower.x && upper.getCenterX() < lower.x + lower.width;
    }

    void movedByDrag(Point move, Point clearance, boolean seated) {
        if (body == null) return;
        if (!seated) {
            if (body.asleep) getMascot().clearDiceRollResult();
            body.wake();
            placing = false;
            body.v[0] = ItemDragCollision.pushVelocity(body.v[0], move.x, clearance.x);
            body.v[1] = ItemDragCollision.pushVelocity(body.v[1], move.y, clearance.y);
        }
        body.p[0] += move.x;
        body.p[1] += move.y;
        getMascot().setAnchorXY((int) Math.round(body.p[0]), (int) Math.round(body.p[1]));
    }

    void turnWhileDragged(double turn, double torque, Predicate<MascotImage> fits) {
        if (body == null || Math.abs(turn) + Math.abs(torque) < 0.2) return;
        for (double fraction : new double[] {1, 0.5}) {
            double[] rotation = body.dragRotation(turn * fraction, torque * fraction);
            MascotImage next = renderFrame(rotation);
            if (!fits.test(next)) continue;
            System.arraycopy(rotation, 0, body.r, 0, rotation.length);
            frame = next;
            applyFrame();
            return;
        }
    }

    private MascotImage renderFrame(double[] rotation) {
        int size = settings.size();
        frameTheme = theme();
        framedAt = System.currentTimeMillis();
        var image = DieRenderer.render(solid, rotation, size, settings.color(), 0, getMascot().usesItemZGravity(),
            frameTheme, (framedAt % 1_000_000) / 1000.0);
        return MascotImage.fromStraightAlpha(image, new Point(size / 2, size / 2));
    }

    @Override
    public boolean hasNext() throws VariableException { return true; }

    @Override
    protected void tick() throws LostGroundException, VariableException {
        if (liftPending) {
            if (frame == null) frame = renderFrame(body.r);
            applyFrame();
            return;
        }
        double scale = getMascot().getCurrentScale();
        body.setSpriteSize(settings.size(), Math.abs(scale - 1) <= .005 ? 1 : scale);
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
        boolean screenGravity = getMascot().usesItemZGravity();
        body.setScreenGravity(screenGravity, false);
        CollisionRegistry.setAirborne(getMascot().getId(), screenGravity && !body.screenGrounded());
        List<Area> windows = env.getWindowContactAreas();
        final int l = left, r = right, t = top;
        DieBody.Arena arena = new DieBody.Arena() {
            public int floor(int x, int lo, int hi) { return env.landingY(x, lo, hi, body.p[1]); }
            public int left() { return l; }
            public int right() { return r; }
            public int ceiling() { return t; }
            public List<Area> windows() { return windows; }
        };
        boolean wasAsleep = body.asleep;
        boolean landed = (!screenGravity && placing && tryStack(arena)) || body.step(arena);
        CollisionRegistry.setAirborne(getMascot().getId(), screenGravity && !body.screenGrounded());
        if (body.touched() || landed) placing = false;
        getMascot().setAnchorXY((int) Math.round(body.p[0]), (int) Math.round(body.p[1]));
        getAnimation().next(getMascot(), getTime());
        // The XML pose sets a fallback sprite each tick. Keep applying the last rendered frame while asleep.
        int value = landed
            ? solid.numbers[screenGravity ? body.screenResultFace() : DieRenderer.rolledFace(solid, body.r)] : 0;
        if (!body.asleep) rolled = 0;
        else if (landed) rolled = value;
        if (frame == null || !wasAsleep || !body.asleep || landed || themeNeedsRedraw()) frame = renderFrame(body.r);
        applyFrame();
        if (wasAsleep && !body.asleep) getMascot().clearDiceRollResult();
        if (landed) announce(value);
    }

    private DiceTheme theme() {
        var main = Main.getInstance();
        if (main == null) return null;
        String id = DiceThemes.select(main.getProperties(), getMascot().getImageSet(), solid.sides, rolled);
        return id == null ? null : DiceThemes.all().get(id);
    }

    /** A resting die: redraw when its theme is changed or edited, or to advance an effect. */
    private boolean themeNeedsRedraw() {
        DiceTheme theme = theme();
        if (!java.util.Objects.equals(theme, frameTheme)) return true;
        return theme != null && theme.animated() && System.currentTimeMillis() - framedAt >= EFFECT_FRAME_MS;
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
        getMascot().showDiceRollResult(text);
    }

}
