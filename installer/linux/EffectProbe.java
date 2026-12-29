package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import com.group_finity.mascot.FieldBook;

/** Run under Xvfb with the packaged JAR. Verify compositing, animation and target reuse. */
public class EffectProbe {
    static long checksum(BufferedImage image) {
        long result = 0;
        int painted = 0;
        for (int y = 0; y < image.getHeight(); y++)
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getRGB(x, y);
                if ((pixel >>> 24) != 0) painted++;
                result = result * 31 + pixel;
            }
        if (painted == 0 || painted == image.getWidth() * image.getHeight())
            throw new AssertionError("Missing effect or transparent background: " + painted);
        return result;
    }

    static void check() {
        var config = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
        var layer = new LinuxEffectLayer();
        var sprite = new BufferedImage(32, 16, BufferedImage.TYPE_INT_ARGB_PRE);
        var brush = sprite.createGraphics();
        brush.setColor(Color.GREEN);
        brush.fillRect(0, 0, 16, 16);
        brush.setColor(Color.BLUE);
        brush.fillRect(16, 0, 16, 16);
        brush.dispose();
        var fx = new FieldBook.Effect("fixture", "grow", "floor", 10, 3, 8, 32, 90, 2, 10, 0, 0, 4);
        for (String visual : List.of("rain", "snow", "sand", "sun", "terrain")) {
            long previous = 0;
            for (int i = 0; i < 3; i++) {
                int w = i == 2 ? 432 : 360, h = 200;
                long time = 1024 + i * 700;
                var buffer = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
                var screen = buffer.createGraphics();
                try {
                    boolean accelerated = layer.paint(screen, config, w, h, target -> {
                        if (visual.equals("terrain"))
                            FieldPainter.paintTerrainEffect(target, w, h, time, fx, sprite, List.of());
                        else FieldPainter.paintWeather(target, w, h, time, 0x88ccff, visual);
                    });
                    if (!accelerated) throw new AssertionError("No compatible surface: " + config);
                } finally { screen.dispose(); }
                long pixels = checksum(buffer);
                if (i == 1 && previous == pixels) throw new AssertionError("Static " + visual);
                previous = pixels;
            }
        }
        layer.release();
        System.out.println("PASS animated weather, terrain, alpha and resize on " + LinuxEffectLayer.status());
    }
    public static void main(String[] args) throws Exception {
        EventQueue.invokeAndWait(EffectProbe::check);
    }
}
