package com.group_finity.mascot.environment;

import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Logger;

import com.sun.jna.Platform;

/** Samples the monitors currently used by Ambient Lighting off the mascot thread. */
public final class ScreenLight
{
    private static final Logger log = Logger.getLogger(ScreenLight.class.getName());
    private static final long MIN_PAUSE_MS = 40, REQUEST_MS = 250, IDLE_MS = 5000;
    public static final String CAPTURE_KEY = "AmbientLightingCapture";
    public static final String CAPTURE_GPU = "GPU", CAPTURE_CPU = "CPU";
    private static final boolean GPU_SUPPORTED = Platform.isWindows() && !Boolean.getBoolean("koaibo.screenlight.cpu");
    private static final int GRID_X = 32, GRID_Y = 18;

    private static final class Monitor
    {
        final GraphicsDevice device;
        final Rectangle bounds;
        final double scaleX, scaleY;
        volatile long requestedAt;
        volatile int rgb = -1;
        volatile boolean attached = true;
        volatile boolean gpuReady;
        volatile long retryGpuAt;
        long gpuStartedAt;
        Rectangle physicalBounds;
        long retryCpuAt;
        Thread gpuWorker;

        void startGpu(long now)
        {
            if (now < retryGpuAt || (gpuWorker != null && gpuWorker.isAlive())) return;
            gpuStartedAt = now;
            gpuWorker = new Thread(this::captureGpu, "DesktopLight-" + bounds.x + "-" + bounds.y);
            gpuWorker.setDaemon(true);
            gpuWorker.start();
        }

        private void captureGpu()
        {
            try (WindowsDesktopLight capture = WindowsDesktopLight.open(bounds, scaleX, scaleY))
            {
                while (gpuEnabled && attached && recentlyRequested(System.currentTimeMillis(), requestedAt))
                {
                    long start = System.nanoTime();
                    int color = capture.capture();
                    if (color >= 0 && attached)
                    {
                        gpuReady = true;
                        publish(this, color, true);
                        // Bound work even on a high-refresh display.
                        long remaining = frameNanos() - (System.nanoTime() - start);
                        if (remaining > 0) LockSupport.parkNanos(remaining);
                    }
                }
            }
            catch (RuntimeException | LinkageError e)
            {
                retryGpuAt = System.currentTimeMillis() + 10_000;
                log.fine("[ScreenLight] GPU capture unavailable: " + e);
            }
            finally { gpuReady = false; }
        }

        Monitor(GraphicsDevice device, Rectangle bounds)
        {
            this.device = device;
            this.bounds = bounds;
            java.awt.geom.AffineTransform transform = device == null ? new java.awt.geom.AffineTransform()
                : device.getDefaultConfiguration().getDefaultTransform();
            scaleX = transform.getScaleX();
            scaleY = transform.getScaleY();
        }
    }

    /** Longest wait between captures: 1 / AmbientLightingFps (settings.properties, 10 to 120, default 60). */
    private static long frameNanos()
    {
        int fps = 60;
        var main = com.group_finity.mascot.Main.getInstance();
        if (main != null)
        {
            try { fps = Integer.parseInt(main.getProperties().getProperty("AmbientLightingFps", "60").strip()); }
            catch (NumberFormatException ignored) { }
        }
        return 1_000_000_000L / Math.max(10, Math.min(120, fps));
    }

    private record Request(int x, int y, long time) { }

    private static volatile Monitor[] monitors = new Monitor[0];
    private static volatile Request pending;
    private static volatile long lastAskMs;
    private static volatile Thread thread;
    private static volatile boolean gpuEnabled = GPU_SUPPORTED;

    public static void setCaptureMode(String mode)
    {
        boolean enabled = GPU_SUPPORTED && !CAPTURE_CPU.equalsIgnoreCase(mode);
        if (gpuEnabled == enabled) return;
        gpuEnabled = enabled;
        Thread scanner = thread;
        if (scanner != null) LockSupport.unpark(scanner);
    }
    private static final AtomicLong revision = new AtomicLong();
    private static volatile Thread renderThread;

    public static long revision() { return revision.get(); }

    /** The manager owns both normal and light-only renders. */
    public static void setRenderThread(Thread owner) { renderThread = owner; }

    private static void publish(Monitor monitor, int color, boolean gpu)
    {
        synchronized (monitor)
        {
            if (!monitor.attached || (gpu ? !gpuEnabled : gpuEnabled && monitor.gpuReady) || monitor.rgb == color) return;
            monitor.rgb = color;
        }
        revision.incrementAndGet();
        Thread owner = renderThread;
        if (owner != null) LockSupport.unpark(owner);
    }

    private static void detachMonitors()
    {
        for (Monitor monitor : monitors) monitor.attached = false;
        monitors = new Monitor[0];
    }

    private ScreenLight() { }

    /** Average RGB (0xRRGGBB) of the monitor containing the point, or -1 when unknown. */
    public static int rgbAt(int x, int y)
    {
        long now = System.currentTimeMillis();
        lastAskMs = now;
        int rgb = -1;
        boolean found = false;
        for (Monitor monitor : monitors)
        {
            if (!monitor.bounds.contains(x, y)) continue;
            if (recentlyRequested(now, monitor.requestedAt)) rgb = monitor.rgb;
            else monitor.rgb = -1;
            monitor.requestedAt = now;
            found = true;
            break;
        }
        if (!found) pending = new Request(x, y, now);
        ensureStarted();
        return rgb;
    }

    /** Read a published color without renewing this monitor's capture demand. */
    public static int peekRgbAt(int x, int y)
    {
        for (Monitor monitor : monitors)
            if (monitor.bounds.contains(x, y)) return monitor.rgb;
        return -1;
    }

    private static synchronized void ensureStarted()
    {
        if (thread != null && thread.isAlive()) return;
        thread = new Thread(ScreenLight::loop, "ScreenLight");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    private static void loop()
    {
        Map<GraphicsDevice, Robot> robots = new IdentityHashMap<>();
        try (WindowsGdiLight gdi = Platform.isWindows() ? new WindowsGdiLight(GRID_X, GRID_Y) : null)
        {
            while (!Thread.currentThread().isInterrupted() && System.currentTimeMillis() - lastAskMs < IDLE_MS)
            {
                long start = System.nanoTime();
                boolean failed = false;
                try { scan(robots, gdi); }
                catch (Exception | LinkageError e)
                {
                    robots.clear();
                    detachMonitors();
                    log.fine("[ScreenLight] scan failed: " + e);
                    failed = true;
                }
                long captureMs = (System.nanoTime() - start + 999_999L) / 1_000_000L;
                LockSupport.parkNanos((failed ? 250 : samplePauseMs(captureMs)) * 1_000_000L);
            }
        }
        finally { detachMonitors(); }
    }

    /** Back off as readback gets more expensive, targeting at most one third of elapsed time. */
    static long samplePauseMs(long captureMs)
    {
        return Math.max(MIN_PAUSE_MS, Math.min(2000L, Math.max(0L, captureMs) * 2L));
    }

    private static boolean recentlyRequested(long now, long requestedAt)
    {
        return now - requestedAt < REQUEST_MS;
    }

    private static void scan(Map<GraphicsDevice, Robot> robots, WindowsGdiLight gdi) throws Exception
    {
        GraphicsDevice[] devices = GraphicsEnvironment.isHeadless() ? new GraphicsDevice[0]
            : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        Monitor[] previous = monitors;
        var layout = com.group_finity.mascot.generic.LinuxWindows.layout().displays();
        Monitor[] current = new Monitor[layout.isEmpty() ? devices.length : layout.size()];
        long now = System.currentTimeMillis();
        Request request = pending;
        for (int i = 0; i < current.length; i++)
        {
            GraphicsDevice device = layout.isEmpty() ? devices[i] : null;
            Rectangle bounds = device == null ? layout.get(i).screen() : device.getDefaultConfiguration().getBounds();
            Monitor monitor = null;
            for (Monitor old : previous)
                if (old.device == device && old.bounds.equals(bounds)) { monitor = old; break; }
            if (monitor == null)
            {
                monitor = new Monitor(device, bounds);
                if (request != null && bounds.contains(request.x(), request.y()))
                    monitor.requestedAt = request.time();
            }
            current[i] = monitor;
        }
        for (Monitor old : previous)
            if (!Arrays.asList(current).contains(old)) old.attached = false;
        monitors = current;

        robots.keySet().retainAll(Arrays.asList(devices));
        for (Monitor monitor : current)
        {
            if (!recentlyRequested(now, monitor.requestedAt)) continue;
            if (gpuEnabled)
            {
                monitor.startGpu(now);
                if (monitor.gpuReady || (now - monitor.gpuStartedAt < 120 && monitor.gpuWorker.isAlive()))
                    continue;
            }
            if (gdi != null)
            {
                if (now < monitor.retryCpuAt) continue;
                try
                {
                    if (monitor.physicalBounds == null)
                        monitor.physicalBounds = WindowsGdiLight.physicalBounds(
                            monitor.bounds, monitor.scaleX, monitor.scaleY);
                    publish(monitor, gdi.capture(monitor.physicalBounds), false);
                }
                catch (RuntimeException | LinkageError e)
                {
                    gdi.close();
                    monitor.physicalBounds = null;
                    monitor.retryCpuAt = now + 1000;
                    log.fine("[ScreenLight] Windows color sampling unavailable: " + e);
                }
                continue;
            }
            if (now < monitor.retryCpuAt) continue;
            Robot robot = robots.get(monitor.device);
            if (robot == null && !com.group_finity.mascot.DesktopSession.isWayland())
            {
                robot = new Robot(monitor.device);
                robots.put(monitor.device, robot);
            }
            try {
                var frame = com.group_finity.mascot.DesktopSession.capture(robot, monitor.bounds);
                publish(monitor, average(frame), false);
            } catch (SecurityException denied) {
                monitor.rgb = -1;
                if (monitor.retryCpuAt == 0) log.warning(denied.getMessage());
                monitor.retryCpuAt = now + 1000;
            }
        }
    }

    private static int average(BufferedImage image)
    {
        int red = 0, green = 0, blue = 0;
        try
        {
            int width = image.getWidth(), height = image.getHeight();
            for (int y = 0; y < GRID_Y; y++)
                for (int x = 0; x < GRID_X; x++)
                {
                    int pixel = image.getRGB((2 * x + 1) * width / (2 * GRID_X),
                                             (2 * y + 1) * height / (2 * GRID_Y));
                    red += (pixel >> 16) & 255;
                    green += (pixel >> 8) & 255;
                    blue += pixel & 255;
                }
        }
        finally { image.flush(); }
        int count = GRID_X * GRID_Y;
        return ((red / count) << 16) | ((green / count) << 8) | (blue / count);
    }
}
