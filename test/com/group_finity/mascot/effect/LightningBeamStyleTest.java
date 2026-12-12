package com.group_finity.mascot.effect;

import java.awt.Color;
import java.awt.image.BufferedImage;

public class LightningBeamStyleTest
{
    public static void main(String[] args)
    {
        double[][] a = LightningBeamStyle.bolt(300, 5, 26, 20), b = LightningBeamStyle.bolt(300, 5, 26, 20);
        assert java.util.Arrays.deepEquals(a, b);
        assert a[0][0] == 0 && a[0][1] == 0 && a[a.length - 1][0] == 300 && a[a.length - 1][1] == 0;
        for (double[] point : a) assert Math.abs(point[1]) <= 20;
        assert LightningBeamStyle.bolt(300, 5, 26, 20).length > 5 && !java.util.Arrays.deepEquals(a, LightningBeamStyle.bolt(300, 6, 26, 20));
        var profile = new BeamProfile(0, 4, 37, 26, 17, 5, "a", "b", "c", "NEUTRAL");
        for (int tick : new int[] { 3, 10, 25, 26, 30, 42, 44, 46, 47 })
        {
            var image = new BufferedImage(400, 200, BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            g.translate(10, 100);
            LightningBeamStyle.paint(g, 300, tick, new Color(0xF8D030), 0, profile, tick % 2 == 0);
            g.dispose();
            boolean drawn = false;
            for (int x = 0; x < 400 && !drawn; x++) for (int y = 0; y < 200; y++) if ((image.getRGB(x, y) >>> 24) != 0) { drawn = true; break; }
            assert drawn == (tick >= 4 && tick < 47) : tick;
        }
        var frame = new BeamEffect.Frame(0, 0, 0, 500, 1, 30, new Color(0xF8D030), profile, "LightningSky");
        assert frame.bounds().height >= 500 && "LightningSky".equals(frame.style());
        System.out.println("LightningBeamStyleTest fail=0");
    }
}
