package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.image.VolatileImage;
import java.util.function.Consumer;

/** One translucent, device-compatible target per overlay. Accessed on the EDT. */
public final class LinuxEffectLayer {
    private VolatileImage target;
    private GraphicsConfiguration device;
    private long retryAfter;
    private static volatile String status = "Waiting for a field effect";
    public static String status() { return status; }

    void release() {
        if (target != null) target.flush();
        target = null;
        device = null;
    }

    boolean paint(Graphics2D screen, GraphicsConfiguration config, int w, int h,
                  Consumer<Graphics2D> draw) {
        if (w < 1 || h < 1 || config == null || System.nanoTime() < retryAfter) return false;
        try {
            if (target != null && (device != config || w != target.getWidth() || h != target.getHeight()))
                release();
            for (int attempt = 0; attempt < 2; attempt++) {
                if (target == null) {
                    target = config.createCompatibleVolatileImage(w, h, Transparency.TRANSLUCENT);
                    device = config;
                }
                if (target.validate(config) == VolatileImage.IMAGE_INCOMPATIBLE) {
                    release();
                    continue;
                }
                if (!target.getCapabilities().isAccelerated()) break;
                var graphics = target.createGraphics();
                try { draw.accept(graphics); }
                finally { graphics.dispose(); }
                if (target.contentsLost()) continue;
                screen.setComposite(AlphaComposite.Src);
                screen.drawImage(target, 0, 0, null);
                if (!target.contentsLost()) {
                    status = config.getClass().getSimpleName();
                    return true;
                }
            }
        } catch (AWTError | IllegalStateException | IllegalArgumentException unavailable) {
            // The next frame can still use the direct painter after display or device loss.
        }
        release();
        retryAfter = System.nanoTime() + 10_000_000_000L;
        status = "Direct Java2D fallback";
        return false;
    }
}
