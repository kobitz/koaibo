package com.group_finity.mascot.generic;

import com.group_finity.mascot.assistant.SystemControl;
import java.util.concurrent.TimeUnit;

/** Invoked by the assistant worker, never the animation thread. */
public final class LinuxSystemControl implements SystemControl {
    private static final String SINK = "@DEFAULT_SINK@";
    private static boolean run(String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try { return p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0; }
            finally { if (p.isAlive()) p.destroyForcibly(); }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.io.IOException unavailable) { return false; }
    }

    private boolean adjust(int delta) {
        try {
            ProcessBuilder command = new ProcessBuilder("/usr/bin/pactl", "get-sink-volume", SINK);
            command.environment().put("LC_ALL", "C");
            Process p = command.redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try {
                if (!p.waitFor(2, TimeUnit.SECONDS) || p.exitValue() != 0) return false;
                String value = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                var percent = java.util.regex.Pattern.compile("(\\d+)%").matcher(value);
                return percent.find() && volume(Integer.parseInt(percent.group(1)) + delta);
            } finally { if (p.isAlive()) p.destroyForcibly(); }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.io.IOException unavailable) { return false; }
    }

    public boolean press(Key key) {
        return switch (key) {
            case MUTE -> run("/usr/bin/pactl", "set-sink-mute", SINK, "toggle");
            case VOLUME_UP, VOLUME_DOWN -> adjust(key == Key.VOLUME_UP ? 2 : -2);
            case PLAY_PAUSE -> run("/usr/bin/playerctl", "play-pause");
            case NEXT -> run("/usr/bin/playerctl", "next");
            case PREVIOUS -> run("/usr/bin/playerctl", "previous");
        };
    }

    public boolean absoluteVolume() { return true; }
    public boolean volume(int percent) {
        return run("/usr/bin/pactl", "set-sink-volume", SINK, Math.max(0, Math.min(100, percent)) + "%");
    }
}
