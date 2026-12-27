package com.group_finity.mascot.generic;

import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** One background reader for all mascots. Freeze its latest frame at the tick boundary. */
public final class LinuxWindows {
    record Frame(long id, Rectangle bounds) {}
    record Snapshot(List<Frame> frames, List<Rectangle> covers) {}
    private static final Snapshot EMPTY = new Snapshot(List.of(), List.of());
    private static volatile Snapshot latest = EMPTY;
    private static volatile long received;
    static volatile Snapshot current = EMPTY;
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
    private static final java.util.concurrent.ConcurrentMap<Long, java.awt.Point> moves =
            new java.util.concurrent.ConcurrentHashMap<>();

    static void move(long id, java.awt.Point point) {
        moves.put(id, new java.awt.Point(point));
    }

    private static void respond(java.io.BufferedWriter out) throws IOException {
        out.write(windowRules());
        out.write('|');
        for (var entry : moves.entrySet()) {
            var point = entry.getValue();
            if (moves.remove(entry.getKey(), point)) {
                out.write(entry.getKey() + "," + point.x + "," + point.y + ";");
            }
        }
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
    }

    static Snapshot parse(String line) {
        if (line.isEmpty()) return EMPTY;
        List<Frame> frames = new ArrayList<>();
        List<Rectangle> covers = new ArrayList<>();
        for (String row : line.split(";")) {
            String[] fields = row.split(",");
            if (fields.length != 5) throw new IllegalArgumentException("Invalid frame");
            Rectangle bounds = new Rectangle(Integer.parseInt(fields[1]), Integer.parseInt(fields[2]),
                    Integer.parseInt(fields[3]), Integer.parseInt(fields[4]));
            if (bounds.width < 2 || bounds.height < 2) continue;
            frames.add(new Frame(Long.parseLong(fields[0]), bounds));
            covers.add(bounds);
        }
        return new Snapshot(List.copyOf(frames), List.copyOf(covers));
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
                        latest = parse(line);
                        received = System.nanoTime();
                        respond(output);
                    }
                } finally {
                    latest = EMPTY;
                    child.destroy();
                }
                if (child.waitFor() != 0) return;
                Thread.sleep(3000);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | java.net.URISyntaxException | IllegalArgumentException failure) {
            System.err.println("Linux window detection unavailable: " + failure.getMessage());
        }
    }
}
