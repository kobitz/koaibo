package com.group_finity.mascot.effect;

import com.group_finity.mascot.invent.*;
import java.awt.*;
import javax.swing.*;

public final class OverlayProbe {
    private static void checkProp(boolean nativeWayland) throws Exception {
        var overlay = new PropOverlay();
        var prop = new Toolbag().props().get("magnifying_glass");
        var held = new HeldProp(prop, "still", "");
        var feet = new Point(320, 240);
        Window[] found = new Window[1];
        overlay.show(held, feet, 1, false);
        EventQueue.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JWindow && w.isVisible()) found[0] = w;
            }
            if (found[0] == null || !found[0].getBounds().equals(PropOverlay.place(prop, feet, 1, false, "still", 0)))
                throw new AssertionError("Prop not visible at the grip");
        });
        Window window = found[0];
        if (nativeWayland) {
            for (int i = 0; i < 100 && !WaylandOverlay.acknowledged(window); i++) Thread.sleep(50);
            if (!WaylandOverlay.acknowledged(window)) throw new AssertionError("No native prop frame");
        }
        feet.translate(100, 30);
        overlay.show(held, feet, 1, true);
        EventQueue.invokeAndWait(() -> {
            if (!window.getBounds().equals(PropOverlay.place(prop, feet, 1, true, "still", 0)))
                throw new AssertionError("Prop failed to follow or mirror");
        });
        overlay.hide();
        EventQueue.invokeAndWait(() -> {
            if (window.isVisible()) throw new AssertionError("Prop remained visible");
        });
        System.out.println("PASS held prop placement, flip and dismissal");
    }

    public static void main(String[] args) throws Exception {
        boolean nativeWayland = Boolean.getBoolean("koaibo.wl");
        if (nativeWayland && System.getenv("DISPLAY") != null) throw new AssertionError("X display present");
        checkProp(nativeWayland);
        if (!nativeWayland) {
            System.exit(0);
            return;
        }
        Window[] windows = new Window[2];
        EventQueue.invokeAndWait(() -> {
            windows[0] = WaylandOverlay.create();
            var field = WaylandOverlay.field();
            field.setUndecorated(true);
            windows[1] = field;
            for (Window window : windows) {
                window.setType(Window.Type.UTILITY);
                window.setBackground(new Color(0,0,0,0));
                window.setAlwaysOnTop(true);
                ((RootPaneContainer) window).setContentPane(new JLabel("Koaibo"));
                window.setBounds(10, 30, 140, 36);
                window.addNotify();
                if (!LinuxOverlay.clickThrough(window)) throw new AssertionError("overlay input");
                window.setVisible(true);
            }
        });
        for (Window window : windows) {
            for (int i = 0; i < 100 && !WaylandOverlay.acknowledged(window); i++) Thread.sleep(50);
            if (!WaylandOverlay.acknowledged(window)) throw new AssertionError("No overlay frame");
        }
        Thread.sleep(300);
        long workers = ProcessHandle.current().children()
                .filter(p -> p.info().commandLine().orElse("").contains("surface.py")).count();
        if (workers != 1) throw new AssertionError("Expected one renderer, got " + workers);
        for (Window window : windows) {
            EventQueue.invokeAndWait(window::dispose);
        }
        System.out.println("PASS native overlay frames");
        System.exit(0);
    }
}
