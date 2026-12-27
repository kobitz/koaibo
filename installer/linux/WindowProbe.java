package com.group_finity.mascot.generic;

import java.awt.Point;
import com.group_finity.mascot.environment.Area;

/** Run against an extracted Linux package under Xvfb/Openbox. */
public final class WindowProbe {
    private static Area await(GenericEnvironment environment, int minimumX) throws Exception {
        for (int i = 0; i < 100; i++) {
            LinuxWindows.beginTick(false);
            environment.tickForMascot(new Point(), false);
            for (Area area : environment.getContactAreas()) {
                if (area.getLeft() >= minimumX && area.getRight() - area.getLeft() >= 300) return area;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Missing desktop surface at x >= " + minimumX);
    }

    public static void main(String[] args) throws Exception {
        GenericEnvironment environment = new GenericEnvironment();
        LinuxWindows.current = LinuxWindows.parse("9,50,50,100,100;8,0,100,300,200");
        environment.tickForMascot(new Point(200, 100), false);
        Area behind = environment.getContactAreas().get(1);
        if (environment.getActiveIE() != behind || behind.getTopBorder().isOn(new Point(80,100)))
            throw new AssertionError("Covered edge was available for contact");
        Process client = new ProcessBuilder("xmessage", "-title", "KoaiboFixture", "-geometry",
                "300x150+100+200", "Window detection fixture").start();
        Area initial;
        try {
            initial = await(environment, 50);
            Point edge = new Point(initial.getLeft() + 30, initial.getTop());
            if (environment.getActiveIE(edge, false) != initial) throw new AssertionError("Landing");
            Process move = new ProcessBuilder("xdotool", "search", "--name", "^KoaiboFixture$",
                    "windowmove", "500", "200").start();
            if (move.waitFor() != 0 || await(environment, 450) != initial)
                throw new AssertionError("Moved window lost identity");
        } finally {
            client.destroy();
            client.waitFor();
        }
        for (int i = 0; i < 15 && initial.isVisible(); i++) {
            Thread.sleep(50);
            LinuxWindows.beginTick(false);
            environment.tickForMascot(new Point(), false);
        }
        if (initial.isVisible()) throw new AssertionError("Closed window retained");
        System.out.println("PASS Linux window contact, occlusion, movement and removal");
        System.exit(0);
    }
}
