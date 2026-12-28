package com.group_finity.mascot.generic;

import java.awt.EventQueue;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import com.sun.jna.examples.WindowUtils;

/** GTK owns presentation and pointer input while the compositor accepts placement. */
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
            if (!Boolean.getBoolean("koaibo.wl") && window.isDisplayable()) {
                com.group_finity.mascot.effect.LinuxOverlay.nativePointer(window, active);
                WindowUtils.setWindowAlpha(window, active ? 0f : window.getAlpha());
            }
        });
    }

    private void pointer(String line) {
        String[] fields = line.split(" ");
        if (fields.length != 8) return;
        int kind = Integer.parseInt(fields[1]), button = Integer.parseInt(fields[2]);
        int state = Integer.parseInt(fields[3]);
        int x = Integer.parseInt(fields[4]), y = Integer.parseInt(fields[5]);
        int sx = Integer.parseInt(fields[6]), sy = Integer.parseInt(fields[7]);
        int modifiers = ((state & 1) != 0 ? 64 : 0) | ((state & 4) != 0 ? 128 : 0)
                | ((state & 8) != 0 ? 512 : 0) | ((state & 0x700) << 2);
        if (button > 0) {
            int mask = java.awt.event.InputEvent.getMaskForButton(button);
            modifiers = kind == 501 ? modifiers | mask : modifiers & ~mask;
        }
        var event = new java.awt.event.MouseEvent(window,
                kind == 503 && (state & 0x700) != 0 ? 506 : kind, System.currentTimeMillis(),
                modifiers, x, y, sx, sy, button == 0 ? 0 : 1, button == 3 && kind == 501, button);
        EventQueue.invokeLater(() -> {
            if (!active || !window.isShowing()) return;
            com.group_finity.mascot.environment.Environment.surfacePointer(event.getLocationOnScreen());
            window.dispatchEvent(event);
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
            var frames = new java.util.concurrent.Semaphore(0);
            Thread input = new Thread(() -> {
                try (ack) {
                    for (String line; (line = ack.readLine()) != null;) {
                        if (line.equals("1")) frames.release();
                        else if (line.startsWith("P ")) pointer(line);
                    }
                } catch (java.io.IOException closed) { /* renderer exited */ }
            }, "WaylandInput");
            input.setDaemon(true);
            input.start();
            Rectangle last = null;
            long sent = -1, heartbeat = 0;
            float opacity = -1;
            int[] rgb = new int[0];
            ByteBuffer bytes = ByteBuffer.allocate(0);
            while (window.isShowing() && (Boolean.getBoolean("koaibo.wl") || window.isAlwaysOnTop()) && child.isAlive()) {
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
                    // Negative widths encode the lower layer without expanding the frame header.
                    out.writeInt(window.above ? w : -w - 1);
                    out.writeInt(h);
                    int count = w * h;
                    if (rgb.length < count) {
                        rgb = new int[count];
                        bytes = ByteBuffer.allocate(count * 4).order(ByteOrder.LITTLE_ENDIAN);
                    }
                    frame.getRGB(0, 0, w, h, rgb, 0, w);
                    bytes.clear();
                    for (int i = 0; i < count; i++) {
                        int pixel = rgb[i];
                        int a = Math.round((pixel >>> 24) * alpha);
                        bytes.putInt(a << 24 | ((pixel >> 16 & 255) * a / 255) << 16
                                | ((pixel >> 8 & 255) * a / 255) << 8 | (pixel & 255) * a / 255);
                    }
                    out.write(bytes.array(), 0, count * 4);
                } else {
                    out.writeInt(window.above ? 0 : -1);
                    out.writeInt(0);
                }
                out.flush();
                if (!frames.tryAcquire(2500, java.util.concurrent.TimeUnit.MILLISECONDS)) break;
                if (last == null) {
                    visible(true);
                    if (Boolean.getBoolean("koaibo.wl")) System.out.println("Wayland mascot ready");
                }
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
            if (window.isShowing() && Boolean.getBoolean("koaibo.wl")) {
                try { Thread.sleep(3000); } catch (InterruptedException stop) { return; }
                if (window.isShowing()) start();
            }
        }
    }
}
