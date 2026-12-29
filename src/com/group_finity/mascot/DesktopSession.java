package com.group_finity.mascot;

import com.sun.jna.Platform;

public final class DesktopSession {
    private DesktopSession() { }

    private static volatile boolean sharingDeclined;

    private static Process portal;
    private static java.io.DataInputStream frames;
    private static java.io.PrintWriter requests;
    private static final java.util.concurrent.ScheduledThreadPoolExecutor timer = timer();

    private static java.util.concurrent.ScheduledThreadPoolExecutor timer() {
        var service = new java.util.concurrent.ScheduledThreadPoolExecutor(1, task -> {
            var thread = new Thread(task, "ScreenShareTimeout");
            thread.setDaemon(true);
            return thread;
        });
        service.setRemoveOnCancelPolicy(true);
        return service;
    }

    private static java.util.concurrent.ScheduledFuture<?> idle;
    private static long requestNumber;

    public static java.awt.Rectangle primaryBounds() {
        var bounds = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
        for (var display : com.group_finity.mascot.generic.LinuxWindows.layout().displays())
            if (display.screen().getLocation().equals(bounds.getLocation())) return new java.awt.Rectangle(display.screen());
        return bounds;
    }

    private static java.awt.image.BufferedImage sharedFrame(java.awt.Rectangle bounds) {
        long request = ++requestNumber;
        if (idle != null) idle.cancel(false);
        boolean first = portal == null;
        try {
            if (first) {
                var jar = java.nio.file.Path.of(DesktopSession.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                portal = new ProcessBuilder("/usr/bin/python3", "-I", jar.resolveSibling("capture.py").toString())
                        .redirectError(ProcessBuilder.Redirect.INHERIT).start();
                frames = new java.io.DataInputStream(new java.io.BufferedInputStream(portal.getInputStream()));
                requests = new java.io.PrintWriter(portal.getOutputStream(), true);
            }
            Process session = portal;
            var deadline = timer.schedule(() -> session.destroyForcibly(), first ? 90 : 8,
                    java.util.concurrent.TimeUnit.SECONDS);
            try {
                int count = com.group_finity.mascot.generic.LinuxWindows.layout().displays().size();
                if (count == 0) count = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices().length;
                requests.println(bounds.x + " " + bounds.y + " " + bounds.width + " " + bounds.height + " " + count);
                int length = frames.readInt();
                if (length == 0) throw new SecurityException("No current frame for this display. Check the shared monitors.");
                if (length < 0 || length > 8388608) throw new java.io.IOException("Invalid frame size");
                byte[] data = new byte[length];
                frames.readFully(data);
                var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
                if (image == null) throw new java.io.IOException("Unreadable frame");
                return image;
            } finally {
                deadline.cancel(false);
                idle = timer.schedule(() -> {
                    synchronized (DesktopSession.class) {
                        if (portal == session && request == requestNumber) {
                            session.destroy();
                            portal = null;
                        }
                    }
                }, 15, java.util.concurrent.TimeUnit.SECONDS);
            }
        } catch (SecurityException unshared) {
            throw unshared;
        } catch (Exception unavailable) {
            if (portal != null) portal.destroyForcibly();
            portal = null;
            sharingDeclined = true;
            throw new SecurityException("Wayland sharing stopped or unavailable. Retry in lighting settings.", unavailable);
        }
    }

    /** Serialize Wayland authorization for lighting and assistant capture. */
    public static java.awt.image.BufferedImage capture(java.awt.Robot robot, java.awt.Rectangle bounds) {
        if (!isWayland()) return robot.createScreenCapture(bounds);
        synchronized (DesktopSession.class) {
            if (sharingDeclined)
                throw new SecurityException("Screen sharing was declined. Retry from the lighting settings.");
            return sharedFrame(bounds);
        }
    }

    public static void retrySharing() {
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            synchronized (DesktopSession.class) {
                if (portal != null) portal.destroyForcibly();
                portal = null;
                sharingDeclined = false;
            }
        });
    }

    public static boolean isWayland() {
        if (!Platform.isLinux()) return false;
        String type = System.getenv("XDG_SESSION_TYPE");
        String display = System.getenv("WAYLAND_DISPLAY");
        return "wayland".equalsIgnoreCase(type)
            || (display != null && !display.isBlank() && !"x11".equalsIgnoreCase(type));
    }
}
