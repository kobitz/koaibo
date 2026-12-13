package com.group_finity.mascot.image;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Move orbs and burst rings are drawn once, in grey ({@code orb_base_0..2.png}, {@code ring_base_0..5.png} in img/moves), and coloured
 * when loaded: {@code orb_fire_1} is the grey orb tinted with Fire's colour from type-colors.txt, and {@code ring_x1a2b3c_4} is the
 * grey ring tinted #1A2B3C (what a move's {@code color=} option asks for). A real file with the same name wins, so hand-drawn art
 * (or a type's own orb) overrides the tint.
 */
public final class SpriteTint
{
    private static final Pattern NAME = Pattern.compile("(orb|ring)_([a-z0-9]+)_(\\d+)");
    private static final Map<String, Integer> COLORS = new ConcurrentHashMap<>();
    private static final Map<String, BufferedImage> CACHE = new ConcurrentHashMap<>();

    private SpriteTint() { }

    /** Type colours by lower case key (letters and digits only), as {@code #RRGGBB}. Replaces the previous set. */
    public static void setColors(Map<String, String> typeColors)
    {
        COLORS.clear();
        CACHE.clear();
        typeColors.forEach((type, hex) ->
        {
            String key = type.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (!key.isEmpty() && hex.matches("#[0-9A-Fa-f]{6}")) COLORS.put(key, Integer.parseInt(hex.substring(1), 16));
        });
    }

    /** The image for a file under img/moves: the file itself, else the tinted grey base; null when neither exists. */
    public static BufferedImage read(Path file) throws IOException
    {
        if (Files.isRegularFile(file)) return javax.imageio.ImageIO.read(file.toFile());
        String name = file.getFileName().toString();
        if (!name.endsWith(".png")) return null;
        return virtual(name.substring(0, name.length() - 4));
    }

    /** The tinted image for a stem such as {@code orb_fire_0}, or null when it isn't a tintable name or its base is missing. */
    public static BufferedImage virtual(String stem)
    {
        Matcher m = NAME.matcher(stem);
        if (!m.matches() || m.group(2).equals("base")) return null;
        Integer rgb = colorOf(m.group(2));
        if (rgb == null) return null;
        return CACHE.computeIfAbsent(stem + "#" + rgb, k ->
        {
            try
            {
                var base = Path.of("img", "moves", m.group(1) + "_base_" + m.group(3) + ".png");
                return Files.isRegularFile(base) ? tint(javax.imageio.ImageIO.read(base.toFile()), rgb) : null;
            }
            catch (IOException | RuntimeException failure) { return null; }
        });
    }

    private static Integer colorOf(String key)
    {
        if (key.matches("x[0-9a-f]{6}")) return Integer.parseInt(key.substring(1), 16);
        return COLORS.get(key);
    }

    /**
     * Maps brightness onto the colour: the typical lit pixel of the sprite becomes the colour itself, darker pixels shade towards black
     * and brighter ones (highlights) towards white. Transparency is kept.
     */
    public static BufferedImage tint(BufferedImage grey, int rgb)
    {
        int w = grey.getWidth(), h = grey.getHeight();
        int[] px = grey.getRGB(0, 0, w, h, null, 0, w);
        int[] lit = new int[px.length];
        int n = 0;
        for (int p : px) if ((p >>> 24) > 128) lit[n++] = luma(p);
        Arrays.sort(lit, 0, n);
        double ref = n == 0 ? 0.8 : Math.max(0.2, lit[n / 2] / 255.0);
        int tr = rgb >> 16 & 255, tg = rgb >> 8 & 255, tb = rgb & 255;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] result = new int[px.length];
        for (int i = 0; i < px.length; i++)
        {
            int a = px[i] >>> 24;
            if (a == 0) continue;
            double l = luma(px[i]) / 255.0;
            double r, g, b;
            if (l <= ref) { double k = l / ref; r = tr * k; g = tg * k; b = tb * k; }
            else { double k = Math.min(1, (l - ref) / Math.max(0.05, 1 - ref)); r = tr + (255 - tr) * k; g = tg + (255 - tg) * k; b = tb + (255 - tb) * k; }
            result[i] = a << 24 | (int) Math.round(r) << 16 | (int) Math.round(g) << 8 | (int) Math.round(b);
        }
        out.setRGB(0, 0, w, h, result, 0, w);
        return out;
    }

    private static int luma(int argb)
    {
        return (int) Math.round(0.299 * (argb >> 16 & 255) + 0.587 * (argb >> 8 & 255) + 0.114 * (argb & 255));
    }
}
