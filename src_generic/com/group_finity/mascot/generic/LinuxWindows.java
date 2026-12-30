package com.group_finity.mascot.generic;

import java.awt.Rectangle;
import com.group_finity.mascot.assistant.WindowControl;
import com.group_finity.mascot.assistant.AgentLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** One background reader for all mascots. Freeze its latest frame at the tick boundary. */
public final class LinuxWindows {
    record Frame(long id, Rectangle bounds, long owner, int flags, String app) {
        WindowControl.Info info() {
            return new WindowControl.Info(id, app, new Rectangle(bounds), (flags & 1) != 0, (flags & 2) != 0);
        }
    }
    record Snapshot(String workspace, List<Frame> frames, List<Rectangle> covers, List<Frame> all,
                    java.awt.Point pointer, List<Display> displays) {
        Frame find(long id) {
            for (Frame frame : all) if (frame.id == id) return frame;
            return null;
        }
    }
    private static final Snapshot EMPTY = new Snapshot("", List.of(), List.of(), List.of(), null, List.of());
    private static volatile Snapshot latest = EMPTY;
    private static volatile long received;
    static volatile Snapshot current = EMPTY;
    public static final WindowControl CONTROL = new WindowControl() {
        public List<Info> list() { return current.all.stream().map(Frame::info).toList(); }
        public Info current(long id) {
            Frame f = current.find(id);
            return f == null ? null : f.info();
        }
        public Info focusedWindow() {
            for (Frame frame : current.all) if ((frame.flags & 4) != 0) return frame.info();
            return null;
        }
        public long identity(long id) {
            Frame f = current.find(id);
            return f == null ? 0 : f.owner;
        }
        public List<Rectangle> monitors() {
            var layout = current.displays;
            if (!layout.isEmpty()) return layout.stream().map(d -> new Rectangle(d.work))
                    .sorted(java.util.Comparator.comparingInt(r -> r.x)).toList();
            var result = new ArrayList<Rectangle>();
            for (var device : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
                var config = device.getDefaultConfiguration();
                var r = config.getBounds();
                var in = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(config);
                result.add(new Rectangle(r.x + in.left, r.y + in.top,
                        r.width - in.left - in.right, r.height - in.top - in.bottom));
            }
            result.sort(java.util.Comparator.comparingInt(r -> r.x));
            return result;
        }
        private boolean send(Info info, String op, Rectangle bounds) {
            Snapshot snapshot = current;
            Frame frame = snapshot.find(info.handle);
            return frame != null && frame.app.equals(info.title) && queue(snapshot, info.handle, op, bounds);
        }
        public boolean moveTo(Info info, int x, int y) {
            return send(info, "MOVE", new Rectangle(x, y, 0, 0));
        }
        public boolean close(Info info) {
            Frame original = current.find(info.handle);
            if (original == null || original.id == 0 || !original.app.equals(info.title)) return false;
            // Wayland confirmation belongs to the compositor, so a bus caller cannot skip it.
            if (info.handle > 0 || current.workspace.startsWith("k")) {
                var allowed = new java.util.concurrent.atomic.AtomicBoolean();
                Runnable confirm = () -> allowed.set(javax.swing.JOptionPane.showConfirmDialog(null,
                        "Ask " + info.title + " to close this window?", "Koaibo window action",
                        javax.swing.JOptionPane.OK_CANCEL_OPTION) == javax.swing.JOptionPane.OK_OPTION);
                try {
                    if (javax.swing.SwingUtilities.isEventDispatchThread()) confirm.run();
                    else javax.swing.SwingUtilities.invokeAndWait(confirm);
                } catch (Exception cancelled) { return false; }
                if (!allowed.get()) return false;
            }
            Snapshot now = current;
            Frame target = now.find(info.handle);
            return target != null && target.owner == original.owner && target.app.equals(original.app)
                    && queue(now, info.handle, "CLOSE", new Rectangle());
        }
        public boolean place(Info info, Rectangle r) { return send(info, "PLACE", r); }
        public boolean apply(Info info, Op op) {
            return switch (op) {
                case LEFT, RIGHT, TOP, BOTTOM, CENTER ->
                    place(info, AgentLayout.target(AgentLayout.screenFor(monitors(), info.bounds, info.bounds), op));
                default -> send(info, op.name(), new Rectangle());
            };
        }
    };

    public record Display(Rectangle screen, Rectangle work) {
        public java.awt.Insets insets() {
            return new java.awt.Insets(work.y - screen.y, work.x - screen.x,
                    screen.y + screen.height - work.y - work.height,
                    screen.x + screen.width - work.x - work.width);
        }
    }

    /** The compositor is authoritative for logical coordinates on fractional-scale outputs. */
    public record Layout(List<Display> displays, java.util.Map<String, Rectangle> bounds, Rectangle union) {}
    private static volatile Layout layout = new Layout(List.of(), java.util.Map.of(), new Rectangle());
    public static Layout layout() { return layout; }

    public static Rectangle monitorAt(int x, int y, boolean usable) {
        Layout snapshot = layout;
        for (Display display : snapshot.displays)
            if (display.screen.contains(x, y)) return new Rectangle(usable ? display.work : display.screen);
        return null;
    }

    static void updateLayout(List<Display> displays) {
        if (layout.displays.equals(displays)) return;
        var bounds = new java.util.LinkedHashMap<String, Rectangle>();
        Rectangle union = null;
        for (Display display : displays) {
            Rectangle r = display.screen;
            bounds.put("wl:" + r.x + ":" + r.y, r);
            union = union == null ? new Rectangle(r) : union.union(r);
        }
        layout = new Layout(List.copyOf(displays), java.util.Map.copyOf(bounds),
                union == null ? new Rectangle() : union);
    }
    private static volatile List<Display> screens = List.of();
    private static long nextScan;

    // Never call the AWT display server on the simulation thread.
    private static void refreshScreens() {
        long now = System.nanoTime();
        if (now < nextScan) return;
        nextScan = now + 1_000_000_000L;
        var updated = new ArrayList<Display>();
        for (var device : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            var config = device.getDefaultConfiguration();
            var bounds = config.getBounds();
            var in = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(config);
            var work = new Rectangle(bounds.x + in.left, bounds.y + in.top,
                    bounds.width - in.left - in.right, bounds.height - in.top - in.bottom);
            updated.add(new Display(bounds, work.isEmpty() ? bounds : work));
        }
        screens = List.copyOf(updated);
    }

    static Rectangle workArea(java.awt.Point anchor, Snapshot snapshot) {
        return nearest(anchor, snapshot, snapshot.displays.isEmpty() ? screens : snapshot.displays);
    }

    static Rectangle nearest(java.awt.Point p, Snapshot snapshot, List<Display> displays) {
        Display best = null;
        double shortest = Double.POSITIVE_INFINITY;
        for (Display display : displays) {
            Rectangle r = display.screen;
            double dx = Math.max(0, Math.max(r.x - p.x, p.x - r.getMaxX() + 1));
            double dy = Math.max(0, Math.max(r.y - p.y, p.y - r.getMaxY() + 1));
            double distance = dx * dx + dy * dy;
            if (distance < shortest) { shortest = distance; best = display; }
        }
        if (best == null) return null;
        for (Frame frame : snapshot.frames)
            if ((frame.flags & 8) != 0 && frame.bounds.contains(best.screen)) return best.screen;
        return best.work;
    }

    private static boolean started;
    private static volatile String rules;

    static synchronized void refreshRules() {
        rules = null;
    }

    private static String encode(List<String> fragments) {
        return java.util.Base64.getEncoder().encodeToString(
                String.join("/", fragments).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static synchronized String windowRules() {
        if (rules == null) {
            var settings = com.group_finity.mascot.Main.getInstance().getProperties();
            var filters = com.group_finity.mascot.config.WindowInteractionRules.read(settings);
            rules = filters.mode().name() + ":" + encode(filters.allowed()) + ":" + encode(filters.ignored());
        }
        return rules;
    }
    // Coalesce movement, never overwrite discrete operations such as restore.
    private static final java.util.Map<Long,String> moves = new java.util.LinkedHashMap<>();
    private static final List<String> actions = new ArrayList<>();

    private static synchronized boolean queue(Snapshot snapshot, long id, String op, Rectangle bounds) {
        Frame frame = snapshot.find(id);
        if (snapshot == EMPTY || snapshot != current || (frame == null && id != 0)) return false;
        String message = snapshot.workspace + "," + id + "," + (frame == null ? 0 : frame.owner)
                + "," + op + "," + bounds.x + "," + bounds.y + "," + bounds.width + "," + bounds.height;
        if ("MOVE".equals(op)) moves.put(id, message);
        else {
            if (actions.size() >= 64) return false;
            moves.remove(id);
            actions.add(message);
        }
        return true;
    }

    static boolean move(long id, java.awt.Point point) {
        Snapshot snapshot = current;
        Frame frame = snapshot.find(id);
        if (frame == null || (frame.flags & 11) != 0) return false;
        int width = frame.bounds.width;
        if (!snapshot.displays.isEmpty()) {
            Rectangle area = workArea(new java.awt.Point(point.x + width / 2, point.y), snapshot);
            point.x = Math.max(area.x - width + 48, Math.min(area.x + area.width - 48, point.x));
            point.y = Math.max(area.y, Math.min(area.y + area.height - 32, point.y));
        }
        return queue(snapshot, id, "MOVE", new Rectangle(point.x, point.y, 0, 0));
    }
    static void minimize(long id) { queue(current, id, "MINIMIZE", new Rectangle()); }
    static void restore() { queue(current, 0, "UNDO", new Rectangle()); }

    private static synchronized String drain() {
        actions.addAll(moves.values());
        String result = String.join(";", actions);
        moves.clear();
        actions.clear();
        return result;
    }

    private static void respond(java.io.BufferedWriter out) throws IOException {
        out.write(windowRules());
        out.write('|');
        out.write(drain());
        out.newLine();
        out.flush();
    }

    private LinuxWindows() {}

    public static void beginTick(boolean wayland) {
        if (!started) {
            started = true;
            Thread worker = new Thread(() -> scan(wayland), "LinuxWindowScanner");
            worker.setDaemon(true);
            worker.start();
        }
        current = System.nanoTime() - received < 1_000_000_000L ? latest : EMPTY;
        if (wayland) updateLayout(current.displays);
    }

    private static volatile boolean pressed;
    private static boolean wasPressed;

    // A click on the desktop or another app never reaches XWayland, so Swing menus stay open.
    private static void dismissMenus(java.awt.Point pointer) {
        boolean down = pressed, clicked = down && !wasPressed;
        wasPressed = down;
        if (!clicked || pointer == null) return;
        javax.swing.SwingUtilities.invokeLater(() -> {
            var menus = javax.swing.MenuSelectionManager.defaultManager();
            if (menus.getSelectedPath().length == 0) return;
            for (var window : java.awt.Window.getWindows())
                if (window.isShowing() && window.getBounds().contains(pointer)) return;
            menus.clearSelectedPath();
        });
    }

    static Snapshot parse(String line) {
        int separator = line.indexOf('|');
        String workspace = separator < 0 ? "test" : line.substring(0, separator);
        java.awt.Point pointer = null;
        List<Display> displays = new ArrayList<>();
        int at = workspace.indexOf('@');
        if (at >= 0) {
            String[] rows = workspace.substring(at + 1).split(";");
            workspace = workspace.substring(0, at);
            for (int i = 0; i < rows.length; i++) {
                int[] v = java.util.Arrays.stream(rows[i].split(",")).mapToInt(Integer::parseInt).toArray();
                if (i == 0 && (v.length == 2 || v.length == 3)) {
                    pointer = new java.awt.Point(v[0], v[1]);
                    pressed = v.length == 3 && v[2] != 0;
                }
                if (i > 0 && v.length == 8 && v[2] > 0 && v[3] > 0) {
                    Rectangle screen = new Rectangle(v[0], v[1], v[2], v[3]);
                    Rectangle work = screen.intersection(new Rectangle(v[4], v[5], v[6], v[7]));
                    displays.add(new Display(screen, work.isEmpty() ? screen : work));
                }
            }
        }
        line = line.substring(separator + 1);
        List<Frame> all = new ArrayList<>();
        List<Frame> frames = new ArrayList<>();
        List<Rectangle> covers = new ArrayList<>();
        if (!line.isEmpty()) for (String row : line.split(";")) {
            String[] fields = row.split(",");
            if (fields.length != 5 && fields.length != 8) throw new IllegalArgumentException("Invalid frame");
            Rectangle bounds = new Rectangle(Integer.parseInt(fields[1]), Integer.parseInt(fields[2]),
                    Integer.parseInt(fields[3]), Integer.parseInt(fields[4]));
            if (bounds.width < 2 || bounds.height < 2) continue;
            long id = Long.parseLong(fields[0]);
            Frame frame = fields.length == 5 ? new Frame(id, bounds, id, 0, "Window")
                    : new Frame(id, bounds, Long.parseLong(fields[5]), Integer.parseInt(fields[6]),
                        new String(java.util.Base64.getDecoder().decode(fields[7]), java.nio.charset.StandardCharsets.UTF_8));
            all.add(frame);
            if ((frame.flags & 1) != 0) continue;
            frames.add(frame);
            covers.add(bounds);
        }
        return new Snapshot(workspace, List.copyOf(frames), List.copyOf(covers), List.copyOf(all), pointer, List.copyOf(displays));
    }

    private static void scan(boolean wayland) {
        try {
            Path jar = Path.of(LinuxWindows.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path script = jar.resolveSibling("windows.py");
            if (!Files.isRegularFile(script) || !Files.isExecutable(Path.of("/usr/bin/python3"))) return;
            while (true) {
                Process child = new ProcessBuilder("/usr/bin/python3", "-I", script.toString(),
                        wayland ? "wayland" : "x11").redirectError(ProcessBuilder.Redirect.INHERIT).start();
                try (var input = child.inputReader(); var output = child.outputWriter()) {
                    respond(output);
                    String line;
                    while ((line = input.readLine()) != null) {
                        refreshScreens();
                        latest = parse(line);
                        if (wayland && latest.pointer != null)
                            com.group_finity.mascot.environment.Environment.desktopPointer(latest.pointer);
                        dismissMenus(latest.pointer);
                        received = System.nanoTime();
                        respond(output);
                    }
                } catch (IOException | IllegalArgumentException malformed) {
                    System.err.println("Restarting desktop scanner: " + malformed.getMessage());
                } finally {
                    latest = EMPTY;
                    child.destroy();
                }
                if (!child.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) child.destroyForcibly();
                drain();
                Thread.sleep(3000);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | java.net.URISyntaxException | IllegalArgumentException failure) {
            System.err.println("Linux window detection unavailable: " + failure.getMessage());
        }
    }
}
