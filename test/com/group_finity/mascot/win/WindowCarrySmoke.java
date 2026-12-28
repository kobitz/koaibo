package com.group_finity.mascot.win;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.action.*;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.animation.Pose;
import com.group_finity.mascot.hotspot.Hotspot;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.script.Variable;
import com.group_finity.mascot.script.VariableMap;
import com.group_finity.mascot.win.jna.RECT;
import com.group_finity.mascot.win.jna.User32;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import java.awt.Frame;
import java.awt.Point;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * Native Windows check in a disposable checkout after ant jar. Run in a separate JVM:
 * java -ea -cp "target/koaibo.jar;conf" test/com/group_finity/mascot/win/WindowCarrySmoke.java
 * Only the hidden test frame is ever presented to the window selector.
 */
public final class WindowCarrySmoke {
    private static final ResourceBundle SCHEMA = ResourceBundle.getBundle("schema", Locale.ROOT);
    private static Pointer handle;

    private static Rectangle bounds() {
        RECT r = new RECT();
        if (User32.INSTANCE.GetWindowRect(handle, r) == 0) throw new AssertionError("Missing test frame");
        return new Rectangle(r.left, r.top, r.Width(), r.Height());
    }

    // Publish on demand so the same stale scan spans multiple real MoveWindow calls.
    private static void scan(String state) throws Exception {
        publish(state, handle, bounds(), Map.of());
    }

    private static void publish(String state, Pointer target, Rectangle r, Map<Rectangle, String> videos) throws Exception {
        var field = WindowsEnvironment.class.getDeclaredField("snapshot");
        field.setAccessible(true);
        var constructor = field.getType().getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var states = Class.forName(WindowsEnvironment.class.getName() + "$IEResult").getEnumConstants();
        Object viability = java.util.Arrays.stream(states).filter(s -> s.toString().equals(state)).findFirst().orElseThrow();
        field.set(null, constructor.newInstance(List.of(target), List.of(r), List.of(viability),
            List.of(0), List.of(r), videos));
    }

    private static List<Animation> animation(int dx) throws Exception {
        Pose pose = new Pose((Path)null, dx, 0, 100) {
            @Override public void applyImage(Mascot mascot) { /* No sprite renderer needed. */ }
        };
        return List.of(new Animation(Variable.parse("true"), new Pose[]{pose}, new Hotspot[0], false));
    }

    private static final class Pet extends Mascot {
        int ticks;
        Pet() { super("koaibo"); }
        @Override public int getTime() { return ticks; }
    }

    private static Pet pickup(Frame frame, int sign) throws Exception {
        frame.setBounds(300, 180, 220, 135);
        Pet pet = new Pet();
        Rectangle r = bounds();
        pet.setLookRight(sign > 0);
        pet.setAnchor(new Point(sign > 0 ? r.x : r.x + r.width, r.y + r.height + 64));
        scan("IE");
        pet.getEnvironment().tick();
        return pet;
    }

    private static void sequence(Frame frame, int sign, boolean jump) throws Exception {
        Pet pet = pickup(frame, sign);
        var env = pet.getEnvironment();
        var fall = new VariableMap();
        fall.put("IeOffsetY", -64);
        var walk = new VariableMap();
        walk.put("IeOffsetY", -64);
        walk.put("TargetX", pet.getAnchor().x + sign * 24);
        walk.put("BorderType", "Floor");
        var toss = new VariableMap();
        toss.put("BorderType", "Floor");
        Action action;
        if (jump) {
            var params = new VariableMap();
            params.put("IeOffsetY", -64);
            params.put("TargetX", pet.getAnchor().x + sign * 120);
            params.put("TargetY", pet.getAnchor().y - 55);
            action = new JumpWithIE(SCHEMA, animation(0), params);
        } else {
            action = new Sequence(SCHEMA, new VariableMap(),
                new FallWithIE(SCHEMA, animation(0), fall),
                new WalkWithIE(SCHEMA, animation(-4), walk),
                new ThrowIE(SCHEMA, animation(0), toss));
        }
        action.init(pet);
        int walks = 0, throwsSeen = 0;
        while (pet.ticks < 180 && action.hasNext()) {
            Action current = action instanceof Sequence s ? s.getCurrentChildAction() : action;
            Rectangle before = bounds();
            action.next();
            Rectangle now = bounds();
            if (current instanceof WalkWithIE) {
                assert now.x - before.x == sign * 4 : "walk";
                walks++;
            }
            if (current instanceof ThrowIE) {
                assert now.x - before.x == sign * 32 : "throw";
                if (++throwsSeen == 4) break;
            }
            pet.ticks++;
            // UserBehavior checks hasNext again before the next environment refresh.
            if (!action.hasNext()) break;
            if (pet.ticks % 4 == 0) scan("IE");
            env.tick();
            assert env.getActiveIE().toRectangle().equals(now)
                : current.getClass() + " tick " + pet.ticks + " actual " + now + " grip " + env.getActiveIE().toRectangle();
        }
        if (jump) {
            assert pet.ticks > 1 && !action.hasNext() && bounds().x == 300 + sign * 120 : "jump";
        } else {
            assert walks == 6 && throwsSeen == 4 : "incomplete carry";
        }
    }

    private static void interrupt(Frame frame, String change) throws Exception {
        var env = pickup(frame, 1).getEnvironment();
        env.lockActiveIE();
        env.moveActiveIE(new Point(310, 190));
        switch (change) {
            case "move" -> frame.setLocation(350, 230);
            case "resize" -> frame.setSize(240, 155);
            case "minimize" -> scan("NOT_IE");
        }
        Rectangle external = bounds();
        env.tick();
        env.moveActiveIE(new Point(320, 200));
        assert bounds().equals(external) && !env.getActiveIE().isVisible() : change;
        env.unlockActiveIE();
        scan("IE");
        env.tick();
        assert env.getActiveIE().isVisible() && env.getActiveIE().toRectangle().equals(external);
    }

    private static void syntheticTargets(Frame frame) throws Exception {
        var config = new com.group_finity.mascot.config.Configuration();
        var parser = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        parser.setNamespaceAware(true);
        for (String file : List.of("actions", "behaviors")) {
            var root = parser.newDocumentBuilder().parse("img/koaibo/conf/" + file + ".xml").getDocumentElement();
            config.load(new com.group_finity.mascot.config.Entry(root), "koaibo");
        }
        Pet pet = pickup(frame, 1);
        var env = pet.getEnvironment();
        String name = "WalkAndThrowIEFromRight";
        assert config.canStartBehavior(name, pet);
        Rectangle original = bounds();
        for (String edge : List.of("top", "bottom", "left", "right")) {
            boolean horizontal = edge.equals("top") || edge.equals("bottom");
            Rectangle strip = new Rectangle(200, 150, horizontal ? 220 : 2, horizontal ? 2 : 135);
            publish("IE", Pointer.createConstant(-1L), strip, Map.of(strip, "video_" + edge));
            pet.setAnchor(new Point(strip.x, strip.y + strip.height + 64));
            env.tick();
            assert env.getActiveIE().isVisible() && env.hasSyntheticTarget();
            assert env.getAllIE().size() == 1;
            assert !config.canStartBehavior(name, pet);
            assert config.canStartBehavior("JumpOnIELeftWall", pet);
            var sequence = config.buildAction(name, new java.util.HashMap<>());
            sequence.init(pet);
            assert !sequence.hasNext() : "must skip the approach jump";
            var params = new VariableMap();
            params.put("TargetX", 400);
            params.put("TargetY", 400);
            for (Action action : List.of(new FallWithIE(SCHEMA, animation(0), params),
                    new WalkWithIE(SCHEMA, animation(-4), params), new JumpWithIE(SCHEMA, animation(0), params),
                    new ThrowIE(SCHEMA, animation(0), params))) {
                action.init(pet);
                assert !action.hasNext() : action.getClass();
            }
        }
        scan("NOT_IE");
        CollisionRegistry.publish(9999, new Rectangle(200, 150, 100, 100));
        try {
            pet.setAnchor(new Point(250, 150));
            env.tick();
            assert env.getActiveIE().isMascotSurface() && env.hasSyntheticTarget();
            assert env.getFloor().isOn(pet.getAnchor()) : "mascot platform lost";
            assert !config.canStartBehavior(name, pet);
        } finally {
            CollisionRegistry.remove(9999);
        }
        scan("IE");
        env.tick();
        assert config.canStartBehavior(name, pet) && bounds().equals(original);
        System.out.println("PASS video edges and mascot platforms excluded from carry sequences and direct actions");
    }

    public static void main(String[] args) throws Exception {
        if (!WindowCarrySmoke.class.desiredAssertionStatus()) throw new IllegalStateException("Run with -ea");
        Main.getInstance().getProperties().setProperty("Throwing", "true");
        Frame frame = new Frame();
        try {
            frame.setUndecorated(true);
            frame.addNotify();
            handle = Native.getComponentPointer(frame);
            syntheticTargets(frame);
            for (int sign : new int[]{1, -1}) {
                sequence(frame, sign, false);
                sequence(frame, sign, true);
            }
            for (String change : List.of("move", "resize", "minimize")) interrupt(frame, change);
            System.out.println("PASS native carry, jump and throw in both directions, move, resize and simulated minimize");
        } finally {
            frame.dispose();
        }
    }
}
