package com.group_finity.mascot.effect;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;

/** Pure drawing for weather and terrain overlays, so tests can render them without a window. */
public final class FieldPainter
{
    private FieldPainter() { }

    private static double unit(int index, int salt)
    {
        long h = (index * 0x9E3779B97F4A7C15L) ^ (salt * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xFFFFFFL) / (double) 0x1000000;
    }

    /** Tint for the taskbar strip. Pulses gently. {@code millis} is any increasing clock. */
    public static void paintTerrain(Graphics2D g, int width, int height, long millis, int rgb)
    {
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, width, height);
        g.setComposite(AlphaComposite.SrcOver);
        double pulse = 0.5 + 0.5 * Math.sin(millis / 600.0);
        // A thin strip is the stand-in for a hidden taskbar, so it is stronger than the tint over a real one.
        int alpha = height <= 8 ? (int) (170 + 60 * pulse) : (int) (70 + 40 * pulse);
        g.setColor(new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, alpha));
        g.fillRect(0, 0, width, height);
    }

    /** Weather particles over the whole screen. visual: rain, sun, sand, snow. */
    public static void paintWeather(Graphics2D g, int width, int height, long millis, int rgb, String visual)
    {
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, width, height);
        g.setComposite(AlphaComposite.SrcOver);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int r = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, b = rgb & 255;
        double t = millis / 1000.0;
        switch (visual)
        {
            case "rain" ->
            {
                g.setStroke(new BasicStroke(1.5f));
                g.setColor(new Color(r, gr, b, 150));
                for (int i = 0; i < 260; i++)
                {
                    double speed = 700 + 500 * unit(i, 1);
                    double x = (unit(i, 2) * (width + 200) + t * 120) % (width + 200) - 100;
                    double y = (unit(i, 3) * height + t * speed) % height;
                    g.drawLine((int) x, (int) y, (int) (x - 5), (int) (y + 18));
                }
            }
            case "snow" ->
            {
                g.setColor(new Color(r, gr, b, 200));
                for (int i = 0; i < 160; i++)
                {
                    double speed = 50 + 80 * unit(i, 1);
                    double x = (unit(i, 2) * width + 25 * Math.sin(t + i)) % width;
                    double y = (unit(i, 3) * height + t * speed) % height;
                    int size = 3 + (int) (4 * unit(i, 4));
                    g.fillOval((int) x, (int) y, size, size);
                }
            }
            case "sand" ->
            {
                g.setColor(new Color(r, gr, b, 90));
                g.fillRect(0, 0, width, height);
                g.setColor(new Color(r - 30 < 0 ? 0 : r - 30, gr - 40 < 0 ? 0 : gr - 40, b, 170));
                for (int i = 0; i < 320; i++)
                {
                    double x = (unit(i, 2) * width + t * (400 + 300 * unit(i, 1))) % width;
                    double y = unit(i, 3) * height + 10 * Math.sin(t * 3 + i);
                    g.fillRect((int) x, (int) y, 4, 2);
                }
            }
            case "sun" ->
            {
                double pulse = 0.85 + 0.15 * Math.sin(t);
                float radius = (float) (Math.min(width, height) * 0.55 * pulse);
                g.setPaint(new RadialGradientPaint(width * 0.88f, height * 0.08f, radius,
                    new float[] { 0f, 1f }, new Color[] { new Color(r, gr, b, 150), new Color(r, gr, b, 0) }));
                g.fillRect(0, 0, width, height);
            }
            default -> { }
        }
    }
}
