package com.group_finity.mascot.config;

import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/** Matches title fragments for windows mascots can use. Native viability checks are separate. */
public record WindowInteractionRules(Mode mode, List<String> allowed, List<String> ignored) {
    public static final String MODE_PROPERTY = "WindowInteractionMode";

    public enum Mode {
        ALL("All windows except ignored"),
        LISTED("Only listed windows"),
        NONE("No windows");

        private final String label;

        Mode(String label) { this.label = label; }

        @Override public String toString() { return label; }
    }

    public static WindowInteractionRules read(Properties settings) {
        List<String> allowed = fragments(settings.getProperty("InteractiveWindows", ""));
        List<String> ignored = fragments(settings.getProperty("InteractiveWindowsBlacklist", ""));
        String savedMode = settings.getProperty(MODE_PROPERTY, "");
        for (Mode mode : Mode.values())
            if (mode.name().equalsIgnoreCase(savedMode)) return new WindowInteractionRules(mode, allowed, ignored);

        // Older installs infer the mode from their lists. Two empty lists disable interaction.
        Mode legacy = !allowed.isEmpty() ? Mode.LISTED : ignored.isEmpty() ? Mode.NONE : Mode.ALL;
        return new WindowInteractionRules(legacy, allowed, ignored);
    }

    private static List<String> fragments(String raw) {
        return Arrays.stream(raw.split("/")).filter(part -> !part.isBlank()).toList();
    }

    public boolean accepts(String title) {
        if (mode == Mode.NONE || title.isEmpty() || title.equals("Program Manager")) return false;
        for (String fragment : ignored) if (title.contains(fragment)) return false;
        if (mode == Mode.ALL) return true;
        for (String fragment : allowed) if (title.contains(fragment)) return true;
        return false;
    }
}
