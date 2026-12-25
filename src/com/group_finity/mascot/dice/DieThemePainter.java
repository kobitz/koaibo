package com.group_finity.mascot.dice;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.logging.Logger;
import javax.imageio.ImageIO;

/** Face textures and animated effects. Everything stays inside the die, so its collision outline never changes. */
final class DieThemePainter {
    private static final int TEXTURE = 128;
    private static final Path TEXTURES = Path.of("conf", "dice-textures");
    private static final Logger LOG = Logger.getLogger(DieThemePainter.class.getName());

    private record TextureKey(String texture, int base, int accent, int face) { }

    private static final Map<TextureKey, BufferedImage> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<TextureKey, BufferedImage> eldest) { return size() > 256; }
    };

    private DieThemePainter() { }

    /** A transparent pattern over the face colour, or null. Unknown names are PNG files in conf/dice-textures. */
    static synchronized BufferedImage texture(String name, Color base, Color accent, int face) {
        if (name.isEmpty() || name.equals("none")) return null;
        var key = new TextureKey(name, base.getRGB(), accent.getRGB(), face);
        if (!CACHE.containsKey(key)) CACHE.put(key, paint(name, accent, face));
        return CACHE.get(key);
    }

    private static BufferedImage paint(String name, Color accent, int face) {
        var image = new BufferedImage(TEXTURE, TEXTURE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        var random = new Random(31L * name.hashCode() + face);
        switch (name) {
            case "speckle" -> {
                for (int i = 0; i < 90; i++) {
                    g.setColor(alpha(accent, 90 + random.nextInt(150)));
                    double d = 2 + random.nextDouble() * 6;
                    g.fill(new Ellipse2D.Double(random.nextInt(TEXTURE), random.nextInt(TEXTURE), d, d));
                }
            }
            case "marble" -> {
                for (int i = 0; i < 7; i++) {
                    var vein = new Path2D.Double();
                    double y = random.nextInt(TEXTURE);
                    vein.moveTo(0, y);
                    for (int x = 32; x <= TEXTURE; x += 32) {
                        double next = y + random.nextInt(61) - 30;
                        vein.quadTo(x - 16, y + random.nextInt(41) - 20, x, next);
                        y = next;
                    }
                    g.setColor(alpha(accent, 50 + random.nextInt(100)));
                    g.setStroke(new BasicStroke(2 + random.nextInt(7)));
                    g.draw(vein);
                }
            }
            case "scales" -> {
                g.setStroke(new BasicStroke(5));
                for (int row = 0; row * 18 <= TEXTURE + 18; row++) {
                    for (int x = (row % 2) * 16 - 32; x < TEXTURE; x += 32) {
                        g.setColor(alpha(accent, 220));
                        g.drawArc(x, row * 18 - 30, 32, 36, 180, 180);
                    }
                }
            }
            case "nebula" -> {
                for (int i = 0; i < 6; i++) {
                    float x = random.nextInt(TEXTURE), y = random.nextInt(TEXTURE), radius = 30 + random.nextInt(40);
                    g.setPaint(new RadialGradientPaint(x, y, radius, new float[] {0, 1},
                        new Color[] {alpha(accent, 170), alpha(accent, 0)}));
                    g.fill(new Ellipse2D.Float(x - radius, y - radius, radius * 2, radius * 2));
                }
            }
            default -> {
                BufferedImage file = fromFile(name);
                if (file != null) g.drawImage(file, 0, 0, TEXTURE, TEXTURE, null);
                else { g.dispose(); return null; }
            }
        }
        g.dispose();
        return image;
    }

    private static BufferedImage fromFile(String name) {
        Path file = TEXTURES.resolve(name).normalize();
        if (!file.startsWith(TEXTURES) || file.toFile().length() > 4_000_000) {
            LOG.warning("Dice texture must be a PNG under 4 MB inside " + TEXTURES + ": " + name);
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) LOG.warning("Not an image: " + file);
            return image;
        } catch (IOException e) {
            LOG.warning("Could not read dice texture " + file + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * The effects that live on a face and turn with it. {@code local} is in face space: the origin is the face centre
     * and 1 is the distance to its farthest corner.
     */
    static void faceEffect(Graphics2D local, DiceTheme.Effect effect, Color glow, int face, double time) {
        var random = new Random(977L * face + effect.ordinal());
        double pulse = 0.5 + 0.5 * Math.sin(time * 3 + face * 1.7);
        switch (effect) {
            case COSMIC -> {
                for (int i = 0; i < 9; i++) {
                    double x = random.nextDouble() * 1.6 - 0.8, y = random.nextDouble() * 1.6 - 0.8;
                    double twinkle = 0.5 + 0.5 * Math.sin(time * (2 + random.nextDouble() * 4) + random.nextDouble() * 6);
                    double d = 0.05 + 0.09 * twinkle;
                    local.setColor(alpha(glow, (int) (60 + 195 * twinkle)));
                    local.fill(new Ellipse2D.Double(x - d / 2, y - d / 2, d, d));
                }
            }
            case DEMONIC -> {
                for (int i = 0; i < 3; i++) {
                    var crack = new Path2D.Double();
                    double angle = random.nextDouble() * 2 * Math.PI, x = 0, y = 0;
                    crack.moveTo(Math.cos(angle), Math.sin(angle));
                    for (int k = 3; k >= 1; k--) {
                        double a = angle + random.nextDouble() * 1.2 - 0.6;
                        x = Math.cos(a) * 0.27 * k + 0.05;
                        y = Math.sin(a) * 0.27 * k;
                        crack.lineTo(x, y);
                    }
                    local.setColor(alpha(glow, (int) (50 + 70 * pulse)));
                    local.setStroke(new BasicStroke(0.22f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    local.draw(crack);
                    local.setColor(alpha(glow, (int) (140 + 115 * pulse)));
                    local.setStroke(new BasicStroke(0.08f));
                    local.draw(crack);
                }
            }
            case MYSTIC -> {
                local.setColor(alpha(glow, (int) (80 + 150 * pulse)));
                local.setStroke(new BasicStroke(0.05f));
                local.draw(new Ellipse2D.Double(-0.5, -0.5, 1, 1));
                double turn = time * 0.7;
                for (int i = 0; i < 6; i++) {
                    double a = turn + i * Math.PI / 3, b = a + 2 * Math.PI / 3;
                    local.draw(new Line2D.Double(Math.cos(a) * 0.62, Math.sin(a) * 0.62,
                        Math.cos(a) * 0.5 + Math.cos(b) * 0.08, Math.sin(a) * 0.5 + Math.sin(b) * 0.08));
                }
            }
            default -> { }
        }
    }

    /** The effects centred on the whole die as seen on screen. The caller has clipped to its silhouette. */
    static void screenEffect(Graphics2D g, DiceTheme.Effect effect, Color glow, int size, double time) {
        float c = size / 2f;
        double pulse = 0.5 + 0.5 * Math.sin(time * 2.4);
        var old = g.getTransform();
        g.translate(c, c);
        if (effect == DiceTheme.Effect.BLACKHOLE) {
            g.setStroke(new BasicStroke(Math.max(1.5f, size / 14f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int arm = 0; arm < 4; arm++) {
                double previousX = 0, previousY = 0;
                for (int k = 0; k <= 14; k++) {
                    double t = k / 14.0, radius = c * (0.3 + 0.7 * t);
                    double a = arm * Math.PI / 2 + time * 2.2 + t * 3.6;
                    double x = Math.cos(a) * radius, y = Math.sin(a) * radius * 0.8;
                    g.setColor(alpha(glow, (int) (255 * (1 - 0.7 * t))));
                    if (k > 0) g.draw(new Line2D.Double(previousX, previousY, x, y));
                    previousX = x;
                    previousY = y;
                }
            }
            float core = c * 0.55f;
            g.setPaint(new RadialGradientPaint(0, 0, core, new float[] {0, 0.55f, 1},
                new Color[] {new Color(0, 0, 0, 255), new Color(0, 0, 0, 220), new Color(0, 0, 0, 0)}));
            g.fill(new Ellipse2D.Float(-core, -core, core * 2, core * 2));
            g.setStroke(new BasicStroke(Math.max(1f, size / 28f)));
            g.setColor(alpha(glow, (int) (170 + 85 * pulse)));
            g.draw(new Ellipse2D.Float(-core * 0.78f, -core * 0.78f, core * 1.56f, core * 1.56f));
        } else if (effect == DiceTheme.Effect.DIVINE) {
            g.setColor(alpha(glow, 140));
            g.rotate(time * 0.5);
            for (int i = 0; i < 8; i++) {
                var ray = new Path2D.Double();
                ray.moveTo(0, 0);
                ray.lineTo(size, -size * 0.1);
                ray.lineTo(size, size * 0.1);
                ray.closePath();
                g.fill(ray);
                g.rotate(Math.PI / 4);
            }
            float halo = c * 0.9f;
            g.setPaint(new RadialGradientPaint(0, 0, halo, new float[] {0, 1},
                new Color[] {alpha(Color.WHITE, (int) (90 + 130 * pulse)), alpha(glow, 0)}));
            g.fill(new Ellipse2D.Float(-halo, -halo, halo * 2, halo * 2));
        }
        g.setTransform(old);
    }

    static void drawTexture(Graphics2D local, BufferedImage texture, float opacity) {
        var composite = local.getComposite();
        local.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity));
        local.drawImage(texture, new AffineTransform(2.0 / TEXTURE, 0, 0, 2.0 / TEXTURE, -1, -1), null);
        local.setComposite(composite);
    }

    static Color alpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.max(0, Math.min(255, alpha)));
    }
}
