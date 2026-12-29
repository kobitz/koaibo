package com.group_finity.mascot;

import com.group_finity.mascot.action.Animate;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.animation.Pose;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;
import com.group_finity.mascot.hotspot.Hotspot;
import com.group_finity.mascot.script.Variable;
import com.group_finity.mascot.script.VariableMap;

import java.awt.Point;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;

/** Desktop integration check. Run from a disposable checkout with assertions enabled. */
public final class ForcedMotionSmoke {
    private static final Configuration config = new Configuration();
    private static final Manager manager = new Manager();
    private static final class Pet extends Mascot {
        int time;
        Pet() throws Exception {
            super("koaibo");
            setManager(manager);
            setAnimating(true);
            setAnchor(new Point(400, 300));
            getEnvironment().tick();
            start(new VariableMap());
        }
        @Override public int getTime() { return time; }
        @Override public Rectangle getBounds() { return new Rectangle(getAnchor().x-32, getAnchor().y-64, 64, 64); }
        @Override public Rectangle getInteractionBounds() { return getBounds(); }
        @Override public double statScale() { return 1; }
        void start(VariableMap params) throws Exception {
            var art = new Animation(Variable.parse("true"), new Pose[]{new Pose((Path)null, 100)}, new Hotspot[0], false);
            var action = new Animate(config.getSchema(), List.of(art), params) {
                @Override protected void tick() { }
            };
            setBehavior(new UserBehavior("Test", action, config));
        }
        void step(int tick, Pet target) throws Exception {
            time = tick;
            ((UserBehavior)getBehavior()).getAction().next();
            manager.getForcedInteractions().apply(List.of(this, target));
        }
    }

    private static void carry(int sign, String name, boolean interrupt) throws Exception {
        Pet actor = new Pet(), target = new Pet();
        int floor = actor.getEnvironment().getWorkArea().getBottom();
        actor.setAnchorXY(400, floor);
        target.setAnchorXY(400 + 40 * sign, floor);
        actor.setLookRight(sign > 0);
        var initial = target.getBehavior();
        actor.setBehavior(config.buildBehavior(name));
        actor.step(4, target);
        assert target.getBehavior() instanceof ForcedMotion : "pickup";
        var held = (ForcedMotion)target.getBehavior();
        assert held.carriedBy(actor);
        actor.setAnchorXY(400 + 10 * sign, floor);
        held.next();
        assert target.getAnchor().equals(new Point(400 + 50 * sign, floor - 34)) : target.getAnchor();
        if (interrupt) {
            actor.setDragging(true);
            held.next();
        } else actor.step(36, target);
        if (interrupt || name.equals("CarryMascot")) {
            assert target.getBehavior() == initial && target.getKnockbackPercent() == 0 : "safe drop";
            return;
        }
        assert !held.isCarried() && target.getKnockbackPercent() == 10;
        Point from = new Point(target.getAnchor());
        held.next();
        assert target.getAnchor().equals(new Point(from.x + sign * 24, from.y - 18)) : target.getAnchor();
        for (int i = 0; i < 80 && target.getBehavior() == held; ++i) held.next();
        assert target.getBehavior() == initial && target.getKnockbackPercent() == 10 : "landing";
    }

    private static void hop(int initial, int x, int y, int gain) throws Exception {
        Pet actor = new Pet(), target = new Pet();
        target.setAnchorXY(420, 300);
        target.knockback.add(initial);
        var params = new VariableMap();
        params.put("ForceEffect", "Hop");
        params.put("ForceTarget", "Sweep");
        params.put("ForceKnockbackX", x);
        params.put("ForceKnockbackY", y);
        params.put("ForceKBDamage", gain);
        actor.start(params);
        var before = target.battleHealth();
        actor.step(0, target);
        actor.step(1, target);
        assert target.getKnockbackPercent() == initial + gain : "one gain per sweep";
        target.getBehavior().next();
        assert target.getAnchor().equals(new Point(420 + (int)Math.round(x * (1+initial/100.0)),
            300 + (int)Math.round(y * (1+initial/100.0)))) : target.getAnchor();
        assert target.battleHealth().equals(before) : "non-damaging hit";
        assert target.savedData().get("knockback").equals(Integer.toString(initial + gain));
    }

    private static void damage() throws Exception {
        Pet actor = new Pet(), target = new Pet();
        // An unregistered test pack otherwise has only one HP.
        var health = Mascot.class.getDeclaredField("health");
        health.setAccessible(true);
        ((MascotHealth)health.get(target)).setMaximum(100);
        var move = new BattleMath.Move(0, "Normal", 100).withKnockback(new Knockback.Profile(24, -24, 80));
        ForcedInteractions.hit(actor, target, move, 1);
        assert target.battleHealth().damage() == 1;
        assert target.getKnockbackPercent() == 80;
        assert actor.getKnockbackPercent() == 0;
        ForcedInteractions.hit(actor, target, move, 1);
        assert target.getKnockbackPercent() == 160;
        assert target.battleHealth().damage() == 2;
    }

    private static void monitorCrossing(int sign, boolean throwing) throws Exception {
        Pet actor = new Pet(), target = new Pet();
        var env = target.getEnvironment();
        var displays = env.getComplexScreen().getAreas();
        for (var left : displays) for (var right : displays) {
            if (left.getRight() != right.getLeft()) continue;
            int top = Math.max(left.getTop(), right.getTop());
            int bottom = Math.min(left.getBottom(), right.getBottom());
            if (bottom - top < 300) continue;
            int seam = left.getRight(), y = (top + bottom) / 2;
            target.setAnchorXY(seam - sign * 8, y);
            actor.setAnchorXY(seam - sign * 48, y);
            actor.setLookRight(sign > 0);
            actor.getEnvironment().tick();
            env.tick();
            target.knockback.add(50);
            var launch = new Knockback.Profile(24, -18, 10);
            if (throwing) {
                var action = ((UserBehavior)actor.getBehavior()).getAction();
                var held = new ForcedMotion(target, actor, action, 40, 0, 0, 0, 0);
                target.setBehavior(held);
                held.next();
                held.dropAtTick(action, launch);
            } else ForcedInteractions.knock(target, actor, launch);
            var motion = target.getBehavior();
            motion.next();
            assert target.getAnchor().equals(new Point(seam + sign * 28, y - 27))
                : "seam " + seam + " sign " + sign + " actual " + target.getAnchor();
            env.tick();
            assert env.getWorkArea().contains(target.getAnchor().x, target.getAnchor().y);
            motion.next();
            assert (target.getAnchor().x - seam) * sign > 50 : "lost momentum";
            assert target.getKnockbackPercent() == (throwing ? 60 : 50);
            if (!throwing && env.getWorkArea().getBottom() == actor.getEnvironment().getWorkArea().getBottom()) {
                Pet landing = new Pet();
                int floor = env.getWorkArea().getBottom();
                landing.setAnchorXY(seam - sign * 2, floor - 12);
                landing.getEnvironment().tick();
                landing.knockback.add(50);
                var original = landing.getBehavior();
                landing.setBehavior(new ForcedMotion(landing, null, null, 0, 0, 0, sign * 18, 12));
                landing.getBehavior().next();
                assert landing.getAnchor().equals(new Point(seam + sign * 16, floor)) : landing.getAnchor();
                assert landing.getBehavior() == original && landing.getKnockbackPercent() == 50;
            }
            System.out.println("PASS seam " + seam + " direction " + sign + " throw=" + throwing);
            return;
        }
        System.out.println("SKIP physical seam check: no adjacent displays");
    }

    public static void main(String[] args) throws Exception {
        var parser = DocumentBuilderFactory.newInstance();
        parser.setNamespaceAware(true);
        for (String file : List.of("actions", "behaviors")) {
            var root = parser.newDocumentBuilder().parse("img/koaibo/conf/" + file + ".xml").getDocumentElement();
            config.load(new Entry(root), "koaibo");
        }
        carry(1, "CarryMascot", false);
        carry(1, "ThrowMascot", true);
        carry(1, "ThrowMascot", false);
        carry(-1, "ThrowMascot", false);
        damage();
        Main.getInstance().getProperties().setProperty("Multiscreen", "false");
        for (int sign : new int[]{-1, 1}) {
            monitorCrossing(sign, false);
            monitorCrossing(sign, true);
        }
        hop(0, 15, -15, 5);
        hop(80, 24, -24, 80);
        hop(0, 5, 33, 80);
        Pet actor = new Pet(), target = new Pet();
        var screen = target.getEnvironment().getScreen();
        target.setAnchorXY(screen.getRight() - 1, 300);
        target.knockback.add(80);
        ForcedInteractions.knock(target, actor, new Knockback.Profile(50, -15, 80));
        target.getBehavior().next();
        assert target.getAnchor().y == screen.getTop() - 256 && target.getKnockbackPercent() == 0 : target.getAnchor();
        System.out.println("PASS pickup, gentle drop, interruption, throws, landing, nonlethal hits, scaling, save and reset");
    }
}
