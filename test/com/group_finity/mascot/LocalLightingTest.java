package com.group_finity.mascot;

import java.awt.Color;
import java.util.List;
import java.util.Properties;

import com.group_finity.mascot.effect.BeamEffect;

public final class LocalLightingTest
{
    public static void main(String[] args)
    {
        final int blue = 0x0000FF;
        final int red = 0xFF0000;
        final int black = 0xFF000000;
        final LocalLighting lights = new LocalLighting();
        lights.addSprite(1, 0, 0, 1, blue);
        check(lights.sample(2, 0, 0, 0), 0xFF0000FF);
        check(lights.sample(2, 90, 0, 0), 0xFF000040);
        check(lights.sample(2, 90, 0, -1), 0x400000FF);
        check(lights.sample(2, 180, 0, 0), black);
        check(lights.sample(1, 0, 0, 0), black);
        check(lights.sample(1, 0, 0, -1), 0);

        var bluePoint = LocalLighting.Source.point(1, 0, 0, 100, 1, blue);
        var redPoint = LocalLighting.Source.point(2, 0, 0, 100, 1, red);
        check(LocalLighting.blend(List.of(bluePoint, redPoint), 3, 0, 0, 0), 0xFF800080);
        check(LocalLighting.blend(List.of(redPoint, bluePoint), 3, 0, 0, 0), 0xFF800080);
        check(LocalLighting.tint(blue, Color.RED, .5f), 0x800080);

        var spell = new LocalLighting();
        var charge = new BeamEffect.Frame(0, 0, 400, 0, 1, BeamEffect.CHARGE_TICKS - 1);
        spell.addBeam(charge);
        check(spell.sample(3, 400, 0, 0), black);
        spell.addBeam(new BeamEffect.Frame(0, 0, 400, 0, 1, BeamEffect.CHARGE_TICKS));
        check(spell.sample(3, 400, 0, 0), 0xFF7CD2FF);
        int shaft = spell.sample(3, 200, 0, 0);
        assert shaft != black && (shaft & 255) < 255;
        check(spell.sample(3, 200, 54, 0), black);
        check(spell.sample(3, -54, 0, 0), black);
        assert (spell.sample(3, 400, 70, 0) & 255) > 0;

        var visor = new LocalLighting();
        visor.addBeam(new BeamEffect.Frame(0, 0, 400, 0, 2, BeamEffect.END_TICKS, Color.RED));
        check(visor.sample(3, 400, 0, 0), 0xFFFF0000);
        check(visor.sample(3, 100, 0, 0), black);
        assert visor.sample(3, 400, 180, 0) != black;

        var faded = new LocalLighting();
        faded.addBeam(new BeamEffect.Frame(0, 0, 400, 0, 1, BeamEffect.END_TICKS));
        faded.addBeam(new BeamEffect.Frame(0, 0, 400, 0, 1, BeamEffect.TOTAL_TICKS - 1, Color.RED));
        faded.addBeam(new BeamEffect.Frame(0, 0, 0, 0, 1, BeamEffect.CHARGE_TICKS, Color.RED));
        check(faded.sample(3, 400, 0, 0), black);
        check(faded.sample(3, 0, 0, 0), black);
        checkEmissionSettings();
    }

    private static void checkEmissionSettings()
    {
        var properties = new Properties();
        assert LocalLighting.Emission.read(properties).equals(new LocalLighting.Emission(100, 100));
        properties.setProperty("EmitLightRange", "999");
        properties.setProperty("EmitLightIntensity", "invalid");
        assert LocalLighting.Emission.read(properties).equals(new LocalLighting.Emission(300, 100));

        var saved = new LocalLighting.Emission(200, 50);
        saved.save(properties);
        assert LocalLighting.Emission.read(properties).equals(saved);
        var lights = new LocalLighting();
        lights.beginTick(properties);
        lights.addSprite(1, 0, 0, 1, 0x0000FF);
        check(lights.sample(2, 0, 0, 0), 0xFF000080);
        check(lights.sample(2, 180, 0, 0), 0xFF000020);
        check(lights.sample(2, 360, 0, 0), 0xFF000000);

        var beam = new BeamEffect.Frame(0, 500, 600, 500, 1, BeamEffect.CHARGE_TICKS, Color.RED);
        lights.addBeam(beam);
        check(lights.sample(2, 200, 500, 0), 0xFF530000);
        check(lights.sample(2, 600, 625, 0), 0xFF300000);

        lights.setEmissionPreview(new LocalLighting.Emission(25, 0));
        lights.beginTick(properties);
        lights.addSprite(1, 0, 0, 1, 0x0000FF);
        lights.addBeam(beam);
        check(lights.sample(2, 0, 0, 0x112233), 0xFF112233);
        check(lights.sample(2, 600, 500, 0x112233), 0xFF112233);
        assert LocalLighting.Emission.read(properties).equals(saved);

        lights.setEmissionPreview(null);
        lights.beginTick(properties);
        lights.addSprite(1, 0, 0, 1, 0x0000FF);
        check(lights.sample(2, 180, 0, 0), 0xFF000020);
    }

    private static void check(int actual, int expected)
    {
        if (actual != expected)
            throw new AssertionError(String.format("Expected %08X, got %08X", expected, actual));
    }
}
