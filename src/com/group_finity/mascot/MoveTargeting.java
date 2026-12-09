package com.group_finity.mascot;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** An input shield owns both halves of the selection click, including clicks over mascot windows. */
final class MoveTargeting {
    private static final List<JWindow> SHIELDS = new ArrayList<>();
    private static volatile boolean active;
    private static Timer timeout;

    private MoveTargeting() {}

    static boolean isActive() { return active; }

    static void arm(Mascot mascot, String move) {
        cancel();
        Cursor cursor = reticle();
        MouseAdapter input = new MouseAdapter() {
            private Point target;
            private int button;

            @Override public void mousePressed(MouseEvent event) {
                if (button != 0) return;
                button = event.getButton();
                if (SwingUtilities.isLeftMouseButton(event)) target = event.getLocationOnScreen();
            }

            @Override public void mouseReleased(MouseEvent event) {
                if (button != event.getButton()) return;
                cancel();
                if (target != null) mascot.requestMove(move, target);
            }
        };
        active = true;
        try {
            for (var device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
                JWindow shield = new JWindow(device.getDefaultConfiguration());
                SHIELDS.add(shield);
                shield.setFocusableWindowState(false);
                shield.setAlwaysOnTop(true);
                shield.setBackground(new Color(0, 0, 0, 0));
                JPanel panel = new JPanel() {
                    @Override protected void paintComponent(Graphics graphics) {
                        // Windows treats fully transparent layered pixels as click-through.
                        graphics.setColor(new Color(0, 0, 0, 1));
                        graphics.fillRect(0, 0, getWidth(), getHeight());
                    }
                };
                panel.setOpaque(false);
                panel.setCursor(cursor);
                panel.addMouseListener(input);
                shield.setContentPane(panel);
                shield.setBounds(device.getDefaultConfiguration().getBounds());
                shield.setVisible(true);
            }
            timeout = new Timer(15000, e -> cancel());
            timeout.setRepeats(false);
            timeout.start();
        } catch (RuntimeException failure) {
            cancel();
            java.util.logging.Logger.getLogger(MoveTargeting.class.getName())
                .log(java.util.logging.Level.WARNING, "Could not show move targeting", failure);
        }
    }

    static void cancel() {
        active = false;
        if (timeout != null) {
            timeout.stop();
            timeout = null;
        }
        for (JWindow shield : SHIELDS) shield.dispose();
        SHIELDS.clear();
    }

    private static Cursor reticle() {
        Toolkit toolkit = Toolkit.getDefaultToolkit();
        var size = toolkit.getBestCursorSize(32, 32);
        if (size.width < 16 || size.height < 16) return Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR);
        var image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        int x = size.width / 2, y = size.height / 2;
        try {
            g.setColor(Color.BLACK);
            g.setStroke(new java.awt.BasicStroke(3));
            g.drawOval(x - 7, y - 7, 14, 14);
            g.drawLine(x - 12, y, x + 12, y);
            g.drawLine(x, y - 12, x, y + 12);
            g.setColor(Color.CYAN);
            g.setStroke(new java.awt.BasicStroke(1));
            g.drawOval(x - 7, y - 7, 14, 14);
            g.drawLine(x - 12, y, x + 12, y);
            g.drawLine(x, y - 12, x, y + 12);
        } finally { g.dispose(); }
        return toolkit.createCustomCursor(image, new Point(x, y), "Move target");
    }
}
