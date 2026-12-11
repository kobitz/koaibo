package com.group_finity.mascot.effect;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.List;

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

    /** The terrain line. Pulses gently. {@code millis} is any increasing clock. */
    public static void paintTerrain(Graphics2D g, int width, int height, long millis, int rgb)
    {
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, width, height);
        g.setComposite(AlphaComposite.SrcOver);
        double pulse = 0.5 + 0.5 * Math.sin(millis / 600.0);
        // A thin line needs to be nearly solid to read; anything larger stays a light tint.
        int alpha = Math.min(width, height) <= 8 ? (int) (170 + 60 * pulse) : (int) (70 + 40 * pulse);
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

    /** A faint wash of the field's tint over the whole area. {@code percent} 0-100 (100 is fully opaque). */
    public static void paintWash(Graphics2D g, int width, int height, int rgb, int percent)
    {
        if (percent <= 0) return;
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, Math.min(255, percent * 255 / 100)));
        g.fillRect(0, 0, width, height);
    }

    /** Where in its cycle a repeating random event is: {@code [cycle number, progress 0..1]}. */
    private static double[] cycle(int slot, long millis, double periodMs, int salt)
    {
        double t = millis + unit(slot, salt) * periodMs * 7;
        double cycle = Math.floor(t / periodMs);
        return new double[] { cycle, (t - cycle * periodMs) / periodMs };
    }

    private static Color rgba(int rgb, int alpha)
    {
        return new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, Math.max(0, Math.min(255, alpha)));
    }

    private static int mix(int rgb, int other, double amount)
    {
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8)
        {
            int a = (rgb >> shift) & 255, b = (other >> shift) & 255;
            out |= ((int) Math.round(a + (b - a) * amount) & 255) << shift;
        }
        return out;
    }

    /**
     * Terrain effects drawn on the desktop floor (the bottom edge of the area). visual: grass, mist, spark, psychic.
     * {@code anchors} are mascot centres in this area's coordinates; psychic glyphs gather around them.
     */
    public static void paintTerrainEffect(Graphics2D g, int width, int height, long millis, int rgb, String visual,
                                          List<Point> anchors)
    {
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, width, height);
        g.setComposite(AlphaComposite.SrcOver);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        switch (visual)
        {
            case "grass" -> paintGrass(g, width, height, millis, rgb);
            case "mist" -> paintMist(g, width, height, millis, rgb);
            case "spark" -> paintSparks(g, width, height, millis, rgb);
            case "psychic" -> paintGlyphs(g, millis, rgb, anchors);
            default -> { }
        }
    }

    /** Tufts of grass sprout along the floor, sway, then fade. */
    private static void paintGrass(Graphics2D g, int width, int height, long millis, int rgb)
    {
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int slot = 0; slot < 22; slot++)
        {
            double[] c = cycle(slot, millis, 3500 + 2500 * unit(slot, 11), 12);
            int n = (int) c[0];
            double u = c[1];
            double grow = Math.min(1, u / 0.25);
            grow = 1 - (1 - grow) * (1 - grow);
            double fade = u > 0.65 ? 1 - (u - 0.65) / 0.35 : 1;
            double x = unit(slot * 97 + n, 13) * width;
            int blades = 3 + (int) (unit(slot * 97 + n, 14) * 4);
            for (int b = 0; b < blades; b++)
            {
                double bx = x + (b - blades / 2.0) * 5 + (unit(slot * 31 + n, b + 20) - 0.5) * 4;
                double tall = (16 + 26 * unit(slot * 31 + n, b + 40)) * grow;
                double sway = Math.sin(millis / 450.0 + slot + b) * 4 * grow + (b - blades / 2.0) * 3;
                int shade = mix(rgb, unit(slot, b + 3) < 0.5 ? 0xFFFFFF : 0x000000, 0.12 + 0.2 * unit(slot * 31 + n, b + 60));
                g.setColor(rgba(shade, (int) (230 * fade)));
                Path2D.Double blade = new Path2D.Double();
                blade.moveTo(bx, height);
                blade.quadTo(bx + sway * 0.3, height - tall * 0.55, bx + sway, height - tall);
                g.draw(blade);
            }
        }
    }

    /** Patches of mist spawn, spread, and thin out above the floor. */
    private static void paintMist(Graphics2D g, int width, int height, long millis, int rgb)
    {
        for (int slot = 0; slot < 7; slot++)
        {
            double[] c = cycle(slot, millis, 6000 + 3000 * unit(slot, 21), 22);
            int n = (int) c[0];
            double u = c[1];
            double x = unit(slot * 53 + n, 23) * width;
            double y = height - 10 - unit(slot * 53 + n, 24) * Math.min(160, height * 0.25);
            double radius = (50 + 150 * unit(slot * 53 + n, 25)) * (0.35 + 0.65 * Math.sqrt(u));
            double alpha = Math.sin(Math.PI * u);
            float[] stops = { 0f, 0.6f, 1f };
            Color[] colours = { rgba(mix(rgb, 0xFFFFFF, 0.35), (int) (95 * alpha)), rgba(rgb, (int) (45 * alpha)), rgba(rgb, 0) };
            g.setPaint(new java.awt.RadialGradientPaint((float) x, (float) y, (float) radius, stops, colours));
            java.awt.geom.AffineTransform before = g.getTransform();
            g.translate(x, y);
            g.scale(1.0, 0.45);               // low, spread-out banks of mist rather than round puffs
            g.translate(-x, -y);
            g.fillOval((int) (x - radius), (int) (y - radius), (int) (radius * 2), (int) (radius * 2));
            g.setTransform(before);
        }
    }

    /** Jagged arcs of electricity run along the floor. */
    private static void paintSparks(Graphics2D g, int width, int height, long millis, int rgb)
    {
        for (int slot = 0; slot < 9; slot++)
        {
            double[] c = cycle(slot, millis, 1400 + 1800 * unit(slot, 31), 32);
            int n = (int) c[0];
            double u = c[1];
            if (u > 0.4) continue;               // a quick burst, then quiet until the next one
            double k = u / 0.4;
            double length = 90 + 160 * unit(slot * 41 + n, 33);
            double x0 = unit(slot * 41 + n, 34) * (width + length) - length + k * length * 0.9;
            double fade = 1 - k;
            int steps = 14;
            long frame = millis / 55;           // the bolt re-rolls its kinks a few times a second
            Path2D.Double bolt = new Path2D.Double();
            for (int i = 0; i <= steps; i++)
            {
                double px = x0 + length * i / steps;
                double py = height - 3 - unit(slot * 977 + (int) frame * 13 + i, 35) * 14 * (i == 0 || i == steps ? 0.2 : 1);
                if (i == 0) bolt.moveTo(px, py); else bolt.lineTo(px, py);
            }
            g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(rgba(rgb, (int) (60 * fade)));
            g.draw(bolt);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(rgba(mix(rgb, 0xFFFFFF, 0.7), (int) (240 * fade)));
            g.draw(bolt);
            // A few stray sparks jump off the arc.
            g.setColor(rgba(rgb, (int) (220 * fade)));
            for (int i = 0; i < 3; i++)
            {
                double px = x0 + length * unit(slot * 7 + n, 36 + i);
                double py = height - 6 - 22 * k * (0.4 + unit(slot * 7 + n, 40 + i));
                g.fillRect((int) px, (int) py, 2, 2);
            }
        }
    }

    /** Glowing eyes (the psychic symbol) open and close around mascots. */
    private static void paintGlyphs(Graphics2D g, long millis, int rgb, List<Point> anchors)
    {
        if (anchors == null) return;
        for (int a = 0; a < Math.min(anchors.size(), 8); a++)
        {
            Point anchor = anchors.get(a);
            for (int slot = 0; slot < 3; slot++)
            {
                int id = a * 3 + slot;
                double[] c = cycle(id, millis, 2600 + 1800 * unit(id, 51), 52);
                int n = (int) c[0];
                double u = c[1];
                double angle = unit(id * 19 + n, 53) * Math.PI * 2;
                double distance = 55 + 90 * unit(id * 19 + n, 54);
                double x = anchor.x + Math.cos(angle) * distance;
                double y = anchor.y + Math.sin(angle) * distance * 0.8 - 10;
                double size = 14 + 14 * unit(id * 19 + n, 55);
                double open = Math.min(1, Math.min(u / 0.2, (1 - u) / 0.3));   // opens, stays, closes
                double alpha = Math.min(1, Math.min(u / 0.15, (1 - u) / 0.35));
                drawEye(g, x, y, size, open, alpha, rgb);
            }
        }
    }

    /** The eye: an almond outline, a ring for the iris and a pupil. Glows by stroking wide and faint first. */
    static void drawEye(Graphics2D g, double x, double y, double size, double open, double alpha, int rgb)
    {
        if (alpha <= 0.02) return;
        double w = size * 1.6, h = size * 0.75 * Math.max(0.05, open);
        Path2D.Double almond = new Path2D.Double();
        almond.moveTo(x - w, y);
        almond.quadTo(x, y - h * 2, x + w, y);
        almond.quadTo(x, y + h * 2, x - w, y);
        almond.closePath();
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(rgba(rgb, (int) (55 * alpha)));
        g.draw(almond);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(rgba(mix(rgb, 0xFFFFFF, 0.25), (int) (235 * alpha)));
        g.draw(almond);
        double iris = size * 0.55 * Math.max(0.2, open);
        g.draw(new java.awt.geom.Ellipse2D.Double(x - iris, y - iris, iris * 2, iris * 2));
        double pupil = iris * 0.45;
        g.setColor(rgba(rgb, (int) (240 * alpha)));
        g.fill(new java.awt.geom.Ellipse2D.Double(x - pupil, y - pupil, pupil * 2, pupil * 2));
    }
}
