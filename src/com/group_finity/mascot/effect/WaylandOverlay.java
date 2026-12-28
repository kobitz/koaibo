package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.concurrent.FutureTask;
import javax.swing.*;

/** Logical Swing canvases backed by non-interactive native GTK surfaces. */
public final class WaylandOverlay {
    private final Window window;
    private volatile boolean shown;
    private volatile boolean acknowledged;
    private volatile Process process;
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
            if (process != null) process.destroyForcibly();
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
        try {
            var jar = Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
            process = new ProcessBuilder("/usr/bin/python3", "-I", jar.resolveSibling("surface.py").toString(),
                    "--overlay").redirectError(ProcessBuilder.Redirect.INHERIT).start();
            var out = new DataOutputStream(process.getOutputStream());
            var ack = process.inputReader();
            ByteBuffer bytes = null;
            while (shown && process.isAlive()) {
                var next = new FutureTask<Rectangle>(this::paint);
                EventQueue.invokeLater(next);
                Rectangle r = next.get();
                if (r == null) break;
                int[] pixels = ((DataBufferInt) frame.getRaster().getDataBuffer()).getData();
                if (bytes == null || bytes.capacity() != pixels.length * 4)
                    bytes = ByteBuffer.allocate(pixels.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                bytes.asIntBuffer().put(pixels);
                out.writeInt(r.x); out.writeInt(r.y);
                out.writeInt(r.width); out.writeInt(r.height);
                out.write(bytes.array());
                out.flush();
                if (!"1".equals(ack.readLine())) break;
                acknowledged = true;
                Thread.sleep(pixels.length > 1000000 ? 90 : 33);
            }
        } catch (Exception failure) {
            if (shown) System.err.println("Overlay unavailable: " + failure.getMessage());
        } finally {
            if (process != null) process.destroyForcibly();
            synchronized (this) {
                process = null;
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
