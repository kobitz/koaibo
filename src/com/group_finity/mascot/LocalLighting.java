package com.group_finity.mascot;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import com.group_finity.mascot.effect.BeamEffect;

/** World-space light sources sampled once per tick. RGB values are before receiver tinting. */
final class LocalLighting
{
    static final String EMITTER_PREFIX = "EmitLight.imageset.";
    private static final int SPELL_RGB = 0x7CD2FF;

    record Emission(int range, int intensity)
    {
        static final int MIN_RANGE = 25;
        static final int MAX_RANGE = 300;
        static final int MAX_INTENSITY = 200;
        static final Emission DEFAULT = new Emission(100, 100);
        private static final String RANGE_KEY = "EmitLightRange";
        private static final String INTENSITY_KEY = "EmitLightIntensity";

        Emission
        {
            range = Math.max(MIN_RANGE, Math.min(MAX_RANGE, range));
            intensity = Math.max(0, Math.min(MAX_INTENSITY, intensity));
        }

        static Emission read(Properties properties)
        {
            return new Emission(percent(properties, RANGE_KEY, DEFAULT.range()),
                percent(properties, INTENSITY_KEY, DEFAULT.intensity()));
        }

        void save(Properties properties)
        {
            properties.setProperty(RANGE_KEY, Integer.toString(range));
            properties.setProperty(INTENSITY_KEY, Integer.toString(intensity));
        }

        private static int percent(Properties properties, String key, int fallback)
        {
            String text = properties.getProperty(key);
            if (text == null) return fallback;
            try { return Integer.parseInt(text.trim()); }
            catch (NumberFormatException ignored) { return fallback; }
        }
    }

    record Source(int owner, double x, double y, double endX, double endY,
                  double radius, double intensity, int rgb)
    {
        static Source point(int owner, double x, double y, double radius, double intensity, int rgb)
        {
            return new Source(owner, x, y, x, y, radius, intensity, rgb);
        }

        double weightAt(double px, double py)
        {
            double dx = endX - x, dy = endY - y;
            double lengthSquared = dx * dx + dy * dy;
            double t = lengthSquared == 0 ? 0
                : Math.max(0, Math.min(1, ((px - x) * dx + (py - y) * dy) / lengthSquared));
            double offsetX = px - (x + t * dx), offsetY = py - (y + t * dy);
            double distanceSquared = offsetX * offsetX + offsetY * offsetY;
            if (distanceSquared >= radius * radius) return 0;
            double falloff = 1 - Math.sqrt(distanceSquared) / radius;
            return intensity * falloff * falloff;
        }
    }

    private final List<Source> sources = new ArrayList<>();
    private Emission emission = Emission.DEFAULT;
    private volatile Emission emissionPreview;

    void setEmissionPreview(Emission preview)
    {
        emissionPreview = preview;
    }

    void beginTick(Properties properties)
    {
        sources.clear();
        Emission preview = emissionPreview;
        emission = preview == null ? Emission.read(properties) : preview;
    }

    void collect(List<Mascot> mascots, Main main)
    {
        if (main != null)
        {
            for (Mascot mascot : mascots)
            {
                if (!mascot.isDisposed() && main.getAmbientLightingFor(mascot))
                {
                    Properties properties = main.getProperties();
                    beginTick(properties);
                    if (emission.intensity() > 0)
                        for (Mascot source : mascots) source.collectLocalLights(this, properties);
                    return;
                }
            }
        }
        sources.clear();
    }

    void addSprite(int owner, double x, double y, double scale, int rgb)
    {
        sources.add(Source.point(owner, x, y, 180 * scale * (emission.range() / 100.0),
            emission.intensity() / 100.0, rgb));
    }

    void addBeam(BeamEffect.Frame frame)
    {
        int age = frame.tick() - BeamEffect.CHARGE_TICKS;
        if (age < 0 || age >= BeamEffect.TOTAL_TICKS - 1 - BeamEffect.CHARGE_TICKS) return;
        double scale = frame.scale();
        if (Math.hypot(frame.tx() - frame.x(), frame.ty() - frame.y()) < .5 * scale) return;
        double rangeScale = scale * (emission.range() / 100.0);
        double intensityScale = emission.intensity() / 100.0;
        Color visor = frame.visorColor();
        int rgb = visor == null ? SPELL_RGB : visor.getRGB() & 0xFFFFFF;
        double shaft = BeamEffect.shaftOpacity(visor != null, age);
        if (shaft > 0)
        {
            double radius = visor == null ? 54 : Math.max(54, frame.profile().thickness() * 2);
            sources.add(new Source(-1, frame.x(), frame.y(), frame.tx(), frame.ty(),
                radius * rangeScale, .65 * shaft * intensityScale, rgb));
        }

        double contact = BeamEffect.contactOpacity(visor != null, age);
        if (contact > 0)
        {
            double radius = visor == null ? 125 : frame.profile().impactRadius() + 88;
            sources.add(Source.point(-1, frame.tx(), frame.ty(), radius * rangeScale, 1.5 * contact * intensityScale, rgb));
        }
    }

    int sample(int receiver, double x, double y, int screen)
    {
        return blend(sources, receiver, x, y, screen);
    }

    /** Packed ARGB. Without screen data, alpha is the fraction covered by nearby lights. */
    static int blend(List<Source> sources, int receiver, double x, double y, int screen)
    {
        double total = 0, red = 0, green = 0, blue = 0;
        for (int i = 0; i < sources.size(); i++)
        {
            Source source = sources.get(i);
            if (source.owner() == receiver) continue;
            double weight = source.weightAt(x, y);
            if (weight == 0) continue;
            int rgb = source.rgb();
            total += weight;
            red += ((rgb >> 16) & 255) * weight;
            green += ((rgb >> 8) & 255) * weight;
            blue += (rgb & 255) * weight;
        }
        if (total == 0) return screen < 0 ? 0 : 0xFF000000 | screen;
        if (screen >= 0 && total < 1)
        {
            double rest = 1 - total;
            red += ((screen >> 16) & 255) * rest;
            green += ((screen >> 8) & 255) * rest;
            blue += (screen & 255) * rest;
            total = 1;
        }
        int alpha = (int) Math.round(Math.min(1, total) * 255);
        return (alpha << 24) | ((int) Math.round(red / total) << 16)
            | ((int) Math.round(green / total) << 8) | (int) Math.round(blue / total);
    }

    static int tint(int rgb, Color tint, float opacity)
    {
        int red = Math.round(((rgb >> 16) & 255) * (1 - opacity) + tint.getRed() * opacity);
        int green = Math.round(((rgb >> 8) & 255) * (1 - opacity) + tint.getGreen() * opacity);
        int blue = Math.round((rgb & 255) * (1 - opacity) + tint.getBlue() * opacity);
        return (red << 16) | (green << 8) | blue;
    }
}
