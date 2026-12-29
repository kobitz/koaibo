package com.group_finity.mascot;

import com.sun.jna.Platform;

final class DesktopSession {
    private DesktopSession() { }

    static boolean isWayland() {
        if (!Platform.isLinux()) return false;
        String type = System.getenv("XDG_SESSION_TYPE");
        String display = System.getenv("WAYLAND_DISPLAY");
        return "wayland".equalsIgnoreCase(type)
            || (display != null && !display.isBlank() && !"x11".equalsIgnoreCase(type));
    }
}
