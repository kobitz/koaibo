package com.group_finity.mascot;

import com.sun.jna.Platform;

public final class DesktopSession {
    private DesktopSession() { }

    private static volatile boolean sharingDeclined;

    /** Serialize Wayland authorization for lighting and assistant capture. */
    public static java.awt.image.BufferedImage capture(java.awt.Robot robot, java.awt.Rectangle bounds) {
        if (!isWayland()) return robot.createScreenCapture(bounds);
        synchronized (DesktopSession.class) {
            if (Runtime.version().feature() < 21)
                throw new SecurityException("Wayland screen sharing requires OpenJDK 21 or newer.");
            if (sharingDeclined)
                throw new SecurityException("Screen sharing was declined. Retry from the lighting settings.");
            try {
                return robot.createScreenCapture(bounds);
            } catch (SecurityException declined) {
                sharingDeclined = true;
                throw declined;
            }
        }
    }

    public static void retrySharing() {
        sharingDeclined = false;
    }

    public static boolean isWayland() {
        if (!Platform.isLinux()) return false;
        String type = System.getenv("XDG_SESSION_TYPE");
        String display = System.getenv("WAYLAND_DISPLAY");
        return "wayland".equalsIgnoreCase(type)
            || (display != null && !display.isBlank() && !"x11".equalsIgnoreCase(type));
    }
}
