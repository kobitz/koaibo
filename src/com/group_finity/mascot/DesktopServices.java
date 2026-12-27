package com.group_finity.mascot;

import com.group_finity.mascot.assistant.SystemControl;
import com.group_finity.mascot.assistant.WindowControl;
import com.group_finity.mascot.generic.LinuxWindows;
import com.sun.jna.Platform;

/** Select the desktop once. All mascots consume the same scanner generation per tick. */
public interface DesktopServices {
    DesktopServices CURRENT = select();
    default void beginTick() {}
    default WindowControl windows() { return null; }
    default SystemControl system() { return null; }
    default boolean portalInput() { return false; }

    private static DesktopServices select() {
        if (Platform.isLinux()) return new Linux(DesktopSession.isWayland());
        if (Platform.isWindows()) return new Windows();
        return new DesktopServices() {};
    }

    record Linux(boolean portalInput) implements DesktopServices {
        public void beginTick() { LinuxWindows.beginTick(portalInput); }
        public WindowControl windows() { return LinuxWindows.CONTROL; }
        public SystemControl system() { return new com.group_finity.mascot.generic.LinuxSystemControl(); }
    }

    final class Windows implements DesktopServices {
        public void beginTick() { com.group_finity.mascot.win.WindowsEnvironment.ensureScanner(); }
        public WindowControl windows() { return WindowControl.windowsBackend(); }
        public SystemControl system() { return SystemControl.windowsBackend(); }
    }
}
