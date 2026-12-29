package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.FutureTask;
import javax.swing.*;

/** Logical Swing canvases backed by non-interactive native GTK surfaces. */
public final class WaylandOverlay {
    private final Window window;
    private volatile boolean shown;
    private volatile boolean acknowledged;
    private Thread worker;
    private BufferedImage frame;

    private WaylandOverlay(Window window) { this.window = window; }

    public static JWindow create() {
        return Boolean.getBoolean("koaibo.wl") ? new Badge() : new JWindow();
    }

    public static JDialog field() {
        return Boolean.getBoolean("koaibo.wl") ? new Field() : new JDialog((Window) null);
    }

    static boolean acknowledged(Window window) {
        return (window instanceof Badge b && b.output.acknowledged)
                || (window instanceof Field f && f.output.acknowledged);
    }

    static boolean supports(Window window) { return window instanceof Badge || window instanceof Field; }

    private static final class Badge extends JWindow {
        private final WaylandOverlay output = new WaylandOverlay(this);
        @Override public void addNotify() {}
        @Override public void setVisible(boolean show) { output.show(show); }
        @Override public boolean isVisible() { return output != null && output.shown; }
        @Override public void dispose() { output.show(false); super.dispose(); }
    }

    private static final class Field extends JDialog {
        private final WaylandOverlay output = new WaylandOverlay(this);
        Field() { super((Window) null); }
        @Override public void addNotify() {}
        @Override public void setVisible(boolean show) { output.show(show); }
        @Override public boolean isVisible() { return output != null && output.shown; }
        @Override public void dispose() { output.show(false); super.dispose(); }
    }

    private synchronized void show(boolean show) {
        shown = show;
        if (!show) {
            return;
        }
        if (worker != null) return;
        worker = new Thread(this::stream, "WaylandOverlay");
        worker.setDaemon(true);
        worker.start();
    }

    private Rectangle paint() {
        Rectangle r = window.getBounds();
        if (!shown || r.width < 1 || r.height < 1 || r.width > 8192 || r.height > 8192
                || (long) r.width * r.height > 16777216) return null;
        if (frame == null || frame.getWidth() != r.width || frame.getHeight() != r.height)
            frame = new BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_ARGB_PRE);
        var canvas = ((RootPaneContainer) window).getContentPane();
        canvas.setSize(r.width, r.height);
        var graphics = frame.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Clear);
            graphics.fillRect(0, 0, r.width, r.height);
            graphics.setComposite(AlphaComposite.SrcOver);
            canvas.paint(graphics);
        } finally { graphics.dispose(); }
        return r;
    }

    private void stream() {
        try (var channel = new SurfaceConnection(null)) {
            ByteBuffer bytes = null;
            int[] previous = null;
            Rectangle last = null;
            long heartbeat = 0;
            while (shown && channel.alive()) {
                var next = new FutureTask<Rectangle>(this::paint);
                EventQueue.invokeLater(next);
                Rectangle r = next.get(4, java.util.concurrent.TimeUnit.SECONDS);
                if (r == null) break;
                int[] pixels = ((DataBufferInt) frame.getRaster().getDataBuffer()).getData();
                boolean changed = last == null || last.width != r.width || last.height != r.height
                        || !java.util.Arrays.equals(previous, pixels);
                if (changed) {
                    if (bytes == null || bytes.capacity() != pixels.length * 4) {
                        bytes = ByteBuffer.allocate(pixels.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                        previous = new int[pixels.length];
                    }
                    System.arraycopy(pixels, 0, previous, 0, pixels.length);
                    bytes.asIntBuffer().put(previous);
                    channel.frame(r.x, r.y, r.width, r.height, bytes.array());
                } else if (!r.equals(last) || System.nanoTime() >= heartbeat) {
                    channel.frame(r.x, r.y, 0, 0, null);
                } else {
                    Thread.sleep(pixels.length > 1000000 ? 90 : 33);
                    continue;
                }
                last = r;
                heartbeat = System.nanoTime() + 500000000L;
                acknowledged = true;
                Thread.sleep(pixels.length > 1000000 ? 90 : 33);
            }
        } catch (Exception failure) {
            if (shown) System.err.println("Overlay unavailable: " + failure.getMessage());
        } finally {
            synchronized (this) {
                worker = null;
                frame = null;
                if (shown) EventQueue.invokeLater(() -> {
                    var retry = new Timer(2000, e -> { if (shown) show(true); });
                    retry.setRepeats(false);
                    retry.start();
                });
            }
        }
    }
}
