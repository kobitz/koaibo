package com.group_finity.mascot.editor;

import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

enum TransportIcon implements Icon {
    BACK, PLAY, PAUSE, NEXT, HALF_SPEED, ZOOM_OUT, ZOOM_IN, DROPDOWN, CLOSE, UNDO, REDO, MORE, SETTINGS;

    static void set(AbstractButton button, TransportIcon icon, String label, String tooltip) {
        button.setIcon(icon);
        button.setToolTipText(tooltip);
        button.getAccessibleContext().setAccessibleName(label);
    }

    @Override public int getIconWidth() { return 18; }
    @Override public int getIconHeight() { return 16; }

    @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.translate(x, y);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(component.isEnabled()
                    ? component.getForeground() : UIManager.getColor("Label.disabledForeground"));
            g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (this) {
                case BACK -> {
                    g.fillRect(3, 3, 2, 10);
                    g.fillPolygon(new int[]{14, 6, 14}, new int[]{3, 8, 13}, 3);
                }
                case PLAY -> g.fillPolygon(new int[]{6, 14, 6}, new int[]{3, 8, 13}, 3);
                case PAUSE -> {
                    g.fillRect(5, 3, 3, 10);
                    g.fillRect(10, 3, 3, 10);
                }
                case NEXT -> {
                    g.fillPolygon(new int[]{4, 12, 4}, new int[]{3, 8, 13}, 3);
                    g.fillRect(13, 3, 2, 10);
                }
                case ZOOM_OUT -> g.drawLine(4, 8, 14, 8);
                case ZOOM_IN -> {
                    g.drawLine(4, 8, 14, 8);
                    g.drawLine(9, 3, 9, 13);
                }
                case DROPDOWN -> g.drawPolyline(new int[]{5, 9, 13}, new int[]{6, 10, 6}, 3);
                case CLOSE -> {
                    g.drawLine(6, 5, 12, 11);
                    g.drawLine(12, 5, 6, 11);
                }
                case UNDO, REDO -> {
                    if (this == REDO) {
                        g.translate(18, 0);
                        g.scale(-1, 1);
                    }
                    g.drawPolyline(new int[]{7, 3, 7}, new int[]{3, 7, 11}, 3);
                    Path2D curve = new Path2D.Double();
                    curve.moveTo(3, 7);
                    curve.lineTo(11, 7);
                    curve.curveTo(16, 7, 16, 13, 11, 13);
                    g.draw(curve);
                }
                case MORE -> {
                    for (int center : new int[]{4, 9, 14})
                        g.fillOval(center - 1, 7, 2, 2);
                }
                case SETTINGS -> {
                    Path2D teeth = new Path2D.Double();
                    for (int point = 0; point < 24; point++) {
                        double angle = Math.PI * point / 12;
                        double radius = point % 4 < 2 ? 6.5 : 5;
                        double xPoint = 9 + radius * Math.cos(angle);
                        double yPoint = 8 + radius * Math.sin(angle);
                        if (point == 0)
                            teeth.moveTo(xPoint, yPoint);
                        else
                            teeth.lineTo(xPoint, yPoint);
                    }
                    teeth.closePath();
                    g.draw(teeth);
                    g.drawOval(7, 6, 4, 4);
                }
                case HALF_SPEED -> {
                    g.drawLine(4, 4, 4, 12);
                    g.drawPolygon(new int[]{7, 14, 7}, new int[]{4, 8, 12}, 3);
                }
            }
        } finally {
            g.dispose();
        }
    }
}
