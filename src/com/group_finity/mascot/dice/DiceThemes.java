package com.group_finity.mascot.dice;

import java.awt.Color;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The built-in dice themes plus the user's own from {@code conf/dice-themes.properties} (re-read when it changes), and
 * the rule for which theme a die wears. Settings keys:
 * <pre>
 * DiceTheme                          every die
 * DiceTheme.roll.max | .roll.N       every die, after rolling its highest number | N
 * DiceTheme.set.SET                  one die image set
 * DiceTheme.set.SET.roll.N           that set, after rolling N
 * </pre>
 */
public final class DiceThemes {
    public static final Path FILE = Path.of("conf", "dice-themes.properties");
    /** Selects the die's ordinary colour, overriding a theme it would otherwise inherit. */
    public static final String CLASSIC = "classic";
    private static final long RECHECK_MS = 1000;
    private static final Logger LOG = Logger.getLogger(DiceThemes.class.getName());

    private static Map<String, DiceTheme> themes;
    private static long checkedAt, modified;

    private DiceThemes() { }

    /** All themes in menu order: built-ins first, then the user's. */
    public static synchronized Map<String, DiceTheme> all() {
        long now = System.currentTimeMillis();
        if (themes != null && now - checkedAt < RECHECK_MS) return themes;
        checkedAt = now;
        long stamp = FILE.toFile().lastModified();
        if (themes != null && stamp == modified) return themes;
        modified = stamp;
        var user = new Properties();
        if (stamp != 0) {
            try (Reader in = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                user.load(in);
            } catch (IOException | IllegalArgumentException e) {
                LOG.log(Level.WARNING, "Could not read " + FILE, e);
            }
        }
        themes = load(user);
        return themes;
    }

    /** Built-ins overlaid with {@code id.key=value} lines. A user line replaces only that one value. */
    static Map<String, DiceTheme> load(Properties user) {
        var merged = new LinkedHashMap<String, Properties>();
        builtIn(merged, "ruby", "name=Ruby", "color=#B3203A", "edge=#4A0712", "texture=marble", "accent=#F0607A");
        builtIn(merged, "sapphire", "name=Sapphire", "color=#2350B8", "edge=#0A1A48", "texture=marble", "accent=#6FA8FF");
        builtIn(merged, "emerald", "name=Emerald", "color=#177A52", "edge=#063324", "texture=marble", "accent=#5FD6A0");
        builtIn(merged, "obsidian", "name=Obsidian", "color=#23222B", "edge=#8C8A99", "texture=speckle", "accent=#6A6880");
        builtIn(merged, "ivory", "name=Ivory", "color=#E8E0C8", "edge=#8A7A58", "number=#2A2418");
        builtIn(merged, "dragon", "name=Dragon", "color=#8E2A1C", "accent=#3A0C08", "edge=#D9A441",
            "number=#FFD97A", "texture=scales");
        builtIn(merged, "cosmic", "name=Cosmic", "color=#1B1650", "accent=#8B3FBF", "edge=#7C6CF0",
            "glow=#FFFFFF", "texture=nebula", "effect=cosmic");
        builtIn(merged, "blackhole", "name=Black Hole", "color=#141018", "accent=#3B1D55", "edge=#FF9A3C",
            "glow=#FF9A3C", "effect=blackhole");
        builtIn(merged, "demonic", "name=Demonic", "color=#2A0A0A", "accent=#140404", "edge=#B81C10",
            "number=#FFD0C0", "glow=#FF3B1E", "texture=speckle", "effect=demonic");
        builtIn(merged, "divine", "name=Divine", "color=#EFE6C4", "accent=#FFFFFF", "edge=#D4A017",
            "number=#5A3D00", "outline=#FFF8E0", "glow=#FFD95A", "texture=marble", "effect=divine");
        builtIn(merged, "mystic", "name=Mystic", "color=#2D1B5E", "accent=#135E66", "edge=#4FE0C8",
            "glow=#6FFFE0", "texture=marble", "effect=mystic");

        for (String key : new TreeSet<>(user.stringPropertyNames())) {
            int dot = key.lastIndexOf('.');
            if (dot <= 0) continue;
            String id = key.substring(0, dot).trim().toLowerCase(Locale.ROOT);
            if (id.equals(CLASSIC)) continue;
            merged.computeIfAbsent(id, k -> new Properties())
                .setProperty(key.substring(dot + 1).trim(), user.getProperty(key).trim());
        }
        var result = new LinkedHashMap<String, DiceTheme>();
        merged.forEach((id, p) -> result.put(id, parse(id, p)));
        return java.util.Collections.unmodifiableMap(result);
    }

    private static void builtIn(Map<String, Properties> into, String id, String... lines) {
        var p = new Properties();
        for (String line : lines) {
            int eq = line.indexOf('=');
            p.setProperty(line.substring(0, eq), line.substring(eq + 1));
        }
        into.put(id, p);
    }

    private static DiceTheme parse(String id, Properties p) {
        double width = 1;
        try { width = Double.parseDouble(p.getProperty("edgeWidth", "1")); }
        catch (NumberFormatException e) { LOG.warning("Dice theme " + id + ": edgeWidth is not a number"); }
        if (!(width >= 0)) width = 1;
        var effect = DiceTheme.Effect.NONE;
        try { effect = DiceTheme.Effect.valueOf(p.getProperty("effect", "none").toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { LOG.warning("Dice theme " + id + ": unknown effect"); }
        return new DiceTheme(id, p.getProperty("name", id), color(id, p, "color"), color(id, p, "accent"),
            color(id, p, "edge"), Math.min(3, width), color(id, p, "number"), color(id, p, "outline"),
            color(id, p, "glow"), p.getProperty("texture", "none"), effect);
    }

    private static Color color(String id, Properties p, String key) {
        String hex = p.getProperty(key, "");
        if (hex.isEmpty()) return null;
        if (hex.matches("#?[0-9A-Fa-f]{6}"))
            return new Color(Integer.parseInt(hex.substring(hex.length() - 6), 16));
        LOG.warning("Dice theme " + id + ": " + key + " must look like #RRGGBB");
        return null;
    }

    /** The settings key for every die ({@code imageSet} null) or one set, optionally for one roll ("max" or N). */
    public static String key(String imageSet, String roll) {
        String key = imageSet == null ? "DiceTheme" : "DiceTheme.set." + imageSet;
        return roll == null ? key : key + ".roll." + roll;
    }

    /**
     * The theme id to wear, or null for the ordinary look. {@code rolled} is 0 while the die is moving.
     * A choice for the number rolled beats the everyday choice; this die's set beats "every die".
     */
    public static String select(Properties settings, String imageSet, int sides, int rolled) {
        String id = null;
        if (rolled > 0) {
            id = first(settings, key(imageSet, Integer.toString(rolled)), key(null, Integer.toString(rolled)),
                rolled == sides ? key(null, "max") : null);
        }
        if (id == null) id = first(settings, key(imageSet, null), key(null, null));
        return id;
    }

    private static String first(Properties settings, String... keys) {
        for (String key : keys) {
            String value = key == null ? null : settings.getProperty(key);
            if (value != null && !value.isBlank()) return value.trim();
        }
        return null;
    }
}
