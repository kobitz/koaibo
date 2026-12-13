package com.group_finity.mascot.effect;

import com.group_finity.mascot.FieldBook;

public final class OverlayTimingTest
{
    public static void main(String[] args)
    {
        assert FieldOverlay.nextFrame(0, 1000, 100) == 1100;
        assert FieldOverlay.nextFrame(1100, 1110, 100) == 1200;
        assert FieldOverlay.nextFrame(1100, 1201, 100) == 1200; // tolerate one late tick
        assert FieldOverlay.nextFrame(1200, 3000, 100) == 3100;
        for (int fps : new int[]{1, 5, 10, 15, 20, 30})
        {
            long next = 0;
            int frames = 0;
            for (long now = 1; now <= 30_000_000_000L; now += 33_000_000L)
                if (now >= next)
                {
                    frames++;
                    next = FieldOverlay.nextFrame(next, now, 1_000_000_000L / fps);
                }
            assert Math.abs(frames - 30 * fps) <= 1 : fps + " fps produced " + frames;
        }
        var wash = FieldBook.parse("Haze | weather | screen: 5").get("haze");
        var rain = FieldBook.parse("Rain | weather | visual: rain").get("rain");
        assert GpuWeather.needsFrame(wash, null, false);
        assert !GpuWeather.needsFrame(wash, wash, true);
        assert GpuWeather.needsFrame(wash, rain, false);
        assert GpuWeather.needsFrame(rain, rain, true);
        assert !GpuWeather.needsFrame(rain, rain, false);
    }
}
