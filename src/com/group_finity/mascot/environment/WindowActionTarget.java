package com.group_finity.mascot.environment;

import com.group_finity.mascot.assistant.AgentLayout;
import com.group_finity.mascot.assistant.CaptionButtons;
import com.group_finity.mascot.assistant.WindowControl;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Locale;
import java.util.concurrent.Executors;

/** The window and operation selected for one XML behavior invocation. */
public final class WindowActionTarget
{
    public enum Operation
    {
        MINIMIZE("MinimizeWindow"), MAXIMIZE("MaximizeWindow"), RESTORE("RestoreWindow"),
        CLOSE("CloseWindow"), MONITOR("MoveWindowToMonitor"),
        LEFT("SnapWindowLeft"), RIGHT("SnapWindowRight"), TOP("SnapWindowTop"),
        BOTTOM("SnapWindowBottom"), CENTER("CenterWindow");

        public final String behavior;
        Operation(String behavior) { this.behavior = behavior; }

        public static boolean isBehavior(String name)
        {
            for (Operation value : values())
                if (value.behavior.equalsIgnoreCase(name)) return true;
            return false;
        }

        public static Operation parse(String name)
        {
            for (Operation value : values())
                if (value.name().equalsIgnoreCase(name)) return value;
            return null;
        }
    }

    private static final java.util.concurrent.Executor WORKER = Executors.newSingleThreadExecutor(task ->
    {
        Thread thread = new Thread(task, "MascotWindowAction");
        thread.setDaemon(true);
        return thread;
    });

    private final WindowControl windows;
    private final long handle;
    private final long identity;
    private final Operation operation;
    private final String monitor;
    private final Point approach;
    private final double scale;

    private WindowActionTarget(WindowControl windows, WindowControl.Info window, long identity,
                               Operation operation, String monitor, double scale)
    {
        this.windows = windows;
        this.handle = window.handle;
        this.identity = identity;
        this.operation = operation;
        this.monitor = monitor;
        this.scale = scale;
        this.approach = point(window, operation, scale);
    }

    public static WindowActionTarget create(WindowControl windows, WindowControl.Info window,
                                            Operation operation, String monitor)
    {
        if (windows == null || window == null || window.minimized || operation == null) return null;
        long identity = windows.identity(window.handle);
        if (identity == 0) return null;
        double scale = 1;
        if (!com.group_finity.mascot.DesktopSession.isWayland() && !java.awt.GraphicsEnvironment.isHeadless()) for (var display : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
        {
            if (display.getDefaultConfiguration().getBounds().contains(window.bounds.getCenterX(), window.bounds.getCenterY()))
            {
                scale = display.getDefaultConfiguration().getDefaultTransform().getScaleX();
                break;
            }
        }
        return new WindowActionTarget(windows, window, identity, operation, monitor, scale);
    }

    public Operation operation() { return operation; }
    public Point approach() { return new Point(approach); }

    static Point point(WindowControl.Info window, Operation operation, double scale)
    {
        CaptionButtons.Button button = switch (operation)
        {
            case MINIMIZE -> CaptionButtons.Button.MINIMIZE;
            case MAXIMIZE, RESTORE -> CaptionButtons.Button.MAXIMIZE;
            case CLOSE -> CaptionButtons.Button.CLOSE;
            default -> null;
        };
        if (button != null) return CaptionButtons.center(window.bounds, button, scale, window.maximized);
        return new Point((int) window.bounds.getCenterX(), window.bounds.y + (int) Math.round(12 * scale));
    }

    /** Apply only if the mascot reached the original target and it is still there. */
    public void submit(Point anchor, java.util.function.BooleanSupplier allowed)
    {
        int tolerance = Math.max(8, (int) Math.round(12 * scale));
        if (approach.distance(anchor) > tolerance) return;
        Point arrival = new Point(anchor);
        WORKER.execute(() ->
        {
            if (!allowed.getAsBoolean() || windows.identity(handle) != identity) return;
            WindowControl.Info current = windows.current(handle);
            if (current == null || current.minimized || point(current, operation, scale).distance(arrival) > tolerance) return;
            if (operation == Operation.CLOSE) windows.close(current);
            else if (operation == Operation.MONITOR) moveToMonitor(current);
            else if (operation != Operation.MAXIMIZE || !current.maximized)
            {
                if (operation != Operation.RESTORE || current.maximized)
                    windows.apply(current, WindowControl.Op.valueOf(operation.name()));
            }
        });
    }

    private void moveToMonitor(WindowControl.Info current)
    {
        var monitors = windows.monitors();
        int from = AgentLayout.monitorIndex(monitors, current.bounds);
        int to = AgentLayout.pickMonitor(monitors, current.bounds, monitor.toLowerCase(Locale.ROOT));
        if (to < 0 || from == to) return;
        windows.moveBetweenMonitors(current, monitors.get(from), monitors.get(to));
    }
}
