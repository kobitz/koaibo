package com.group_finity.mascot.generic;

import java.awt.Point;
import com.group_finity.mascot.assistant.WindowControl;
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

    private static void until(java.util.function.BooleanSupplier condition, String label) throws Exception {
        for (int i = 0; i < 80; i++) {
            LinuxWindows.beginTick(false);
            if (condition.getAsBoolean()) return;
            Thread.sleep(50);
        }
        throw new AssertionError(label + " " + LinuxWindows.current);
    }

    public static void main(String[] args) throws Exception {
        var left = new java.awt.Rectangle(-800, 0, 800, 600);
        var right = new java.awt.Rectangle(0, 0, 800, 600);
        var displays = java.util.List.of(new LinuxWindows.Display(left, left),
                new LinuxWindows.Display(right, new java.awt.Rectangle(0, 30, 800, 570)));
        var nativeScreen = LinuxWindows.parse("k4@-777,60;-800,0,800,600,-800,24,800,576;0,0,800,600,0,0,800,580|");
        if (!nativeScreen.pointer().equals(new Point(-777,60)) || !nativeScreen.workspace().equals("k4")
                || LinuxWindows.workArea(new Point(-1, 300), nativeScreen).y != 24
                || LinuxWindows.workArea(new Point(10, 300), nativeScreen).height != 580)
            throw new AssertionError("native monitor layout");
        var mixed = LinuxWindows.parse("g0@-100,100;-1536,0,1536,864,-1536,24,1536,840;0,0,1920,1080,0,0,1920,1040|");
        LinuxWindows.updateLayout(mixed.displays());
        var env = new GenericEnvironment();
        env.tick();
        if (!env.getScreen().toRectangle().equals(new java.awt.Rectangle(-1536, 0, 3456, 1080))
                || env.getScreens().size() != 2 || LinuxWindows.monitorAt(-100, 100, true).y != 24
                || LinuxWindows.monitorAt(0, 100, true).height != 1040)
            throw new AssertionError("mixed scale logical bounds");
        LinuxWindows.updateLayout(mixed.displays().subList(1, 2));
        env.tick();
        if (env.getScreens().size() != 1 || env.getScreen().getLeft() != 0)
            throw new AssertionError("removed monitor retained");
        LinuxWindows.updateLayout(java.util.List.of());
        var normal = LinuxWindows.parse("x0|");
        var full = LinuxWindows.parse("x0|9,0,0,800,600,1,8,VGVzdA==");
        if (LinuxWindows.nearest(new Point(-1, 50), normal, displays).x != -800
                || LinuxWindows.nearest(new Point(0, 50), normal, displays).y != 30
                || LinuxWindows.nearest(new Point(0, 50), full, displays).y != 0)
            throw new AssertionError("monitor work areas");
        java.awt.EventQueue.invokeAndWait(() -> {
            var window = new javax.swing.JWindow();
            window.setBackground(new java.awt.Color(0, 0, 0, 0));
            window.setBounds(20, 20, 64, 64);
            window.addNotify();
            try {
                if (!com.group_finity.mascot.effect.LinuxOverlay.clickThrough(window))
                    throw new AssertionError("Overlay input region before mapping");
                window.setVisible(true);
                if (!com.group_finity.mascot.effect.LinuxOverlay.clickThrough(window))
                    throw new AssertionError("Overlay input region after mapping");
                System.out.println("PASS transparent overlay with empty native input region");
            } finally {
                window.dispose();
            }
        });
        var settings = com.group_finity.mascot.Main.getInstance().getProperties();
        settings.setProperty("WindowInteractionMode", "LISTED");
        settings.setProperty("InteractiveWindows", "KoaiboFixture");
        GenericEnvironment environment = new GenericEnvironment();
        LinuxWindows.current = LinuxWindows.parse("9,50,50,100,100;8,0,100,300,200");
        environment.tickForMascot(new Point(200, 100), false);
        Area behind = environment.getContactAreas().get(1);
        if (environment.getActiveIE() != behind || behind.getTopBorder().isOn(new Point(80,100)))
            throw new AssertionError("Covered edge was available for contact");
        environment.lockActiveIE();
        environment.moveActiveIE(new Point(45, 150));
        environment.tickForMascot(new Point(200, 100), false);
        if (behind.getLeft() != 45) throw new AssertionError("no prediction");
        Thread.sleep(300);
        environment.tickForMascot(new Point(200, 100), false);
        if (behind.getLeft() != 0) throw new AssertionError("stale move");
        environment.unlockActiveIE();
        Process client = new ProcessBuilder("xmessage", "-title", "KoaiboFixture", "-geometry",
                "300x150+100+200", "Window detection fixture").start();
        Area initial;
        try {
            initial = await(environment, 50);
            Point edge = new Point(initial.getLeft() + 30, initial.getTop());
            if (environment.getActiveIE(edge, false) != initial) throw new AssertionError("Landing");
            environment.tickForMascot(edge, false);
            environment.lockActiveIE();
            environment.moveActiveIE(new Point(500, 200));
            environment.unlockActiveIE();
            if (await(environment, 450) != initial)
                throw new AssertionError("Moved window lost identity");
            WindowControl controls = WindowControl.get();
            var info = controls.list().get(0);
            long id = info.handle;
            environment.tickForMascot(new Point(initial.getLeft() + 30, initial.getTop()), false);
            environment.minimizeActiveIE();
            until(() -> controls.current(id) != null && controls.current(id).minimized, "minimize");
            environment.restoreIE();
            until(() -> controls.current(id) != null && !controls.current(id).minimized, "restore");
            controls.apply(info, WindowControl.Op.MAXIMIZE);
            until(() -> controls.current(id).maximized, "maximize");
            controls.apply(info, WindowControl.Op.RESTORE);
            until(() -> !controls.current(id).maximized, "unmaximize");
            controls.apply(info, WindowControl.Op.RIGHT);
            until(() -> controls.current(id).bounds.x >= 600, "snap");
            controls.apply(info, WindowControl.Op.FOCUS);
            until(() -> controls.focusedWindow() != null, "focus");
            if (new ProcessBuilder("xdotool", "set_desktop", "1").start().waitFor() != 0)
                throw new AssertionError("desktop switch");
            until(() -> controls.current(id) == null && LinuxWindows.current.workspace().equals("x1"), "workspace");
            if (controls.apply(info, WindowControl.Op.MINIMIZE)) throw new AssertionError("stale window");
            new ProcessBuilder("xdotool", "set_desktop", "0").start().waitFor();
            until(() -> controls.current(id) != null && !controls.current(id).minimized, "return");
            System.out.println("PASS X11 window actions and workspace isolation");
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
