package com.group_finity.mascot.effect;

import java.awt.*;
import javax.swing.*;

public final class OverlayProbe {
    public static void main(String[] args) throws Exception {
        if (System.getenv("DISPLAY") != null) throw new AssertionError("X display present");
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
            EventQueue.invokeAndWait(window::dispose);
        }
        System.out.println("PASS native overlay frames");
        System.exit(0);
    }
}
