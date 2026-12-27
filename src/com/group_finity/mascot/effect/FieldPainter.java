package com.group_finity.mascot.effect;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import com.group_finity.mascot.FieldBook;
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

    /** How high above the floor expanding sprites (mist) may appear. */
    public static final int MIST_BAND = 160;

    /**
     * Sway of a blade of grass at floor position {@code x}, -1 to 1. Neighbouring blades share a phase so gusts roll
     * along the floor as waves (two wavelengths and a slowly changing strength); {@code jitter} (0..1) gives each blade
     * a small personal difference.
     */
    public static double wave(double x, long millis, double jitter)
    {
        double t = millis / 1000.0;
        double gust = 0.65 + 0.35 * Math.sin(x / 640.0 - t * 0.9);
        double swell = Math.sin(x / 150.0 - t * 2.2) * 0.7 + Math.sin(x / 55.0 - t * 3.1 + 1.3) * 0.3;
        return Math.max(-1, Math.min(1, gust * swell + (jitter - 0.5) * 0.35));
    }

    /**
     * The height of the strip, measured up from the bottom of the area, that an effect can reach. Floor effects only
     * need this much window (a small window is much cheaper to composite); mascot effects use the whole area.
     */
    public static int stripHeight(FieldBook.Effect fx, int areaHeight)
    {
        int need = switch (fx.motion())
        {
            case "grow" -> fx.maxSize() + fx.sway() + 6;
            case "travel" -> fx.maxSize() + 6;
            case "expand" -> 10 + MIST_BAND + fx.maxSize() + 6;
            default -> areaHeight;
        };
        return Math.max(8, Math.min(areaHeight, need));
    }

    /**
     * A terrain effect: sprites from img/moves spawn, move and fade as {@code fx} says (see field.txt). Everything is
     * derived from {@code millis}, so the same moment always draws the same picture. {@code anchors} are mascot centres
     * in this area's coordinates, used by anchor: mascot. Returns whether anything was drawn.
     */
    public static boolean paintTerrainEffect(Graphics2D g, int width, int height, long millis, FieldBook.Effect fx,
                                          BufferedImage sprite, List<Point> anchors)
    {
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, width, height);
        g.setComposite(AlphaComposite.SrcOver);
        if (fx == null || sprite == null) return false;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        int frameWidth = Math.max(1, sprite.getWidth() / fx.frames());
        var before = g.getTransform();
        boolean drew = layoutTerrainEffect(width, height, millis, fx, sprite.getWidth(), sprite.getHeight(), anchors,
            (frame, x, y, scaleX, scaleY, shear, alpha, bottom) ->
            {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
                g.translate(x, y);
                if (shear != 0) g.shear(shear, 0);
                g.scale(scaleX, scaleY);
                // Keep the sprite sheet cacheable across particles instead of creating subimages.
                int dx = -frameWidth / 2, dy = bottom ? -sprite.getHeight() : -sprite.getHeight() / 2;
                int sx = frame * frameWidth;
                g.drawImage(sprite, dx, dy, dx + frameWidth, dy + sprite.getHeight(),
                    sx, 0, sx + frameWidth, sprite.getHeight(), null);
                g.setTransform(before);
            });
        g.setComposite(AlphaComposite.SrcOver);
        return drew;
    }

    /** One sprite to draw: translate to (x, y), shear, scale, then draw frame {@code frame} centred (bottom centre when {@code bottom}). */
    @FunctionalInterface
    public interface SpriteSink
    {
        void sprite(int frame, double x, double y, double scaleX, double scaleY, double shear, double alpha, boolean bottom);
    }

    /**
     * Works out every sprite of a terrain effect at {@code millis} and hands each to {@code out}. Pure arithmetic, no
     * drawing, so the CPU renderer and the GPU one show the same picture. Returns whether anything was emitted.
     */
    public static boolean layoutTerrainEffect(int width, int height, long millis, FieldBook.Effect fx,
                                              int spriteWidth, int spriteHeight, List<Point> anchors, SpriteSink out)
    {
        boolean drew = false;
        int slots = (int) Math.min(400, Math.ceil(fx.rate() * fx.life()));
        double periodMs = slots / fx.rate() * 1000.0, lifeMs = fx.life() * 1000.0;
        // Grass is a bed along the floor: rate is per 1000 px of width, so a wide monitor is as thick as a narrow one.
        if (fx.motion().equals("grow")) slots = (int) Math.min(900, Math.ceil(slots * Math.max(1.0, width / 1000.0)));
        int groups = fx.anchor().equals("mascot") ? Math.min(8, anchors == null ? 0 : anchors.size()) : 1;
        for (int group = 0; group < groups; group++)
            for (int slot = 0; slot < slots; slot++)
            {
                int id = group * 100 + slot;
                double t = millis + unit(id, 61) * periodMs * 7;
                double cycle = Math.floor(t / periodMs);
                double age = t - cycle * periodMs;
                if (age >= lifeMs) continue;
                double u = age / lifeMs;
                int n = (int) cycle;
                int roll = id * 131 + n;
                double size = fx.minSize() + (fx.maxSize() - fx.minSize()) * unit(roll, 62);
                double scale = size / spriteHeight;
                double fade = Math.min(1, Math.min(u / 0.12, (1 - u) / 0.35));
                double scaleX = 1, scaleY = 1, x, y;
                switch (fx.motion())
                {
                    case "grow" ->
                    {
                        double grow = Math.min(1, u / 0.25);
                        scaleY = scaleX = 1 - (1 - grow) * (1 - grow);
                        fade = u > 0.65 ? 1 - (u - 0.65) / 0.35 : 1;
                        x = unit(roll, 63) * width;
                        y = height;
                    }
                    case "expand" ->
                    {
                        scaleX = scaleY = 0.35 + 0.65 * Math.sqrt(u);
                        fade = Math.sin(Math.PI * u);
                        x = unit(roll, 63) * width;
                        y = height - 10 - unit(roll, 64) * Math.min(MIST_BAND, Math.max(0, height - 10 - fx.maxSize() / 2));
                    }
                    case "travel" ->
                    {
                        x = unit(roll, 63) * width + fx.speed() * u * fx.life();
                        y = height - 1 + 2 * scale;   // the sprite's baseline (2 px above its bottom edge) lies on the terrain line
                    }
                    default -> // blink
                    {
                        double open = Math.min(1, Math.min(u / 0.2, (1 - u) / 0.3));
                        scaleY = Math.max(0.05, open);
                        double angle = unit(roll, 65) * Math.PI * 2;
                        double distance = fx.minRange() + (fx.maxRange() - fx.minRange()) * unit(roll, 66);
                        Point anchor = anchors.get(group);
                        double arrival = Math.min(1, u / 0.25);
                        x = anchor.x + Math.cos(angle) * distance * arrival;
                        y = anchor.y + (Math.sin(angle) * distance * 0.8 - 10) * arrival;
                    }
                }
                if (fade <= 0.01) continue;
                int frame = fx.frames() == 1 ? 0 : fx.motion().equals("grow") ? Math.floorMod(roll, fx.frames())   // a plant keeps its shape
                    : (int) ((millis / 55 + roll) % fx.frames());
                boolean grow = fx.motion().equals("grow"), bottom = grow || fx.motion().equals("travel");
                out.sprite(frame, x, y, scale * scaleX, scale * scaleY,
                    grow ? wave(x, millis, unit(roll, 67)) * fx.sway() / Math.max(1, size) : 0,
                    Math.min(1, fade * fx.alpha() / 100.0), bottom);
                drew = true;
            }
        return drew;
    }
}
