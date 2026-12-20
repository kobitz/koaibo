package com.group_finity.mascot.editor;

import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

enum TransportIcon implements Icon {
    BACK, PLAY, PAUSE, NEXT, HALF_SPEED, ZOOM_OUT, ZOOM_IN;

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
