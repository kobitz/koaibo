package com.group_finity.mascot.generic;

import java.awt.EventQueue;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import com.sun.jna.examples.WindowUtils;

/** Native presentation only. The shaped Swing window retains pointer input. */
final class WaylandSurface {
    private final GenericTranslucentWindow window;
    private volatile long revision;
    private boolean running;
    volatile boolean active;

    static boolean enabled() {
        return com.sun.jna.Platform.isLinux() && "1".equals(System.getenv("KOAIBO_WAYLAND"))
                && System.getenv("WAYLAND_DISPLAY") != null;
    }

    WaylandSurface(GenericTranslucentWindow window) { this.window = window; }
    void changed() { revision++; }

    synchronized void start() {
        if (running) return;
        running = true;
        Thread worker = new Thread(this::render, "WaylandSurface");
        worker.setDaemon(true);
        worker.start();
    }

    private void visible(boolean nativeFrame) {
        EventQueue.invokeLater(() -> {
            active = nativeFrame && window.isShowing();
            if (window.isDisplayable()) WindowUtils.setWindowAlpha(window, active ? 0.01f : window.getAlpha());
        });
    }

    private void render() {
        Process child = null;
        try {
            var jar = Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
            child = new ProcessBuilder("/usr/bin/python3", "-I", jar.resolveSibling("surface.py").toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            var out = new DataOutputStream(child.getOutputStream());
            var ack = child.inputReader();
            Rectangle last = null;
            long sent = -1, heartbeat = 0;
            float opacity = -1;
            while (window.isShowing() && window.isAlwaysOnTop() && child.isAlive()) {
                Thread.sleep(16);
                long current = revision;
                var image = window.getImage();
                if (image == null) continue;
                Rectangle bounds = window.getBounds();
                float alpha = window.getAlpha();
                boolean dirty = sent != current || opacity != alpha;
                if (!dirty && bounds.equals(last) && System.nanoTime() < heartbeat) continue;
                out.writeInt(bounds.x);
                out.writeInt(bounds.y);
                if (dirty) {
                    BufferedImage frame = image.getManagedImage();
                    int w = frame.getWidth(), h = frame.getHeight();
                    if (w > 4096 || h > 4096) break;
                    out.writeInt(w);
                    out.writeInt(h);
                    int[] rgb = frame.getRGB(0, 0, w, h, null, 0, w);
                    var bytes = ByteBuffer.allocate(rgb.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                    for (int pixel : rgb) {
                        int a = Math.round((pixel >>> 24) * alpha);
                        bytes.putInt(a << 24 | ((pixel >> 16 & 255) * a / 255) << 16
                                | ((pixel >> 8 & 255) * a / 255) << 8 | (pixel & 255) * a / 255);
                    }
                    out.write(bytes.array());
                } else out.writeLong(0);
                out.flush();
                long deadline = System.nanoTime() + 2500000000L;
                while (!ack.ready() && child.isAlive() && System.nanoTime() < deadline) Thread.sleep(4);
                if (!ack.ready() || !"1".equals(ack.readLine())) break;
                if (last == null) visible(true);
                last = bounds;
                sent = current;
                opacity = alpha;
                heartbeat = System.nanoTime() + 500000000L;
            }
        } catch (Exception failure) {
            System.err.println("Wayland surface unavailable: " + failure.getMessage());
        } finally {
            if (child != null) child.destroyForcibly();
            visible(false);
            synchronized (this) { running = false; }
        }
    }
}
