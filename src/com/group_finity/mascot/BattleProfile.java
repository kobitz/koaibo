package com.group_finity.mascot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A mascot's {@code img/<set>/conf/battleprofile.txt}: its species data and default build as
 * {@code Key = value} lines. A set key wins over roster.txt and the pack XML; a line starting with
 * {@code #} is ignored.
 */
public final class BattleProfile
{
    public static final String FILE = "battleprofile.txt";
    public static final BattleProfile EMPTY = new BattleProfile(Map.of());
    private static final Logger log = Logger.getLogger(BattleProfile.class.getName());
    private static final Map<String, BattleProfile> LOADED = new ConcurrentHashMap<>();

    private static final Pattern GENERATED_LEARNSET = Pattern.compile(
        "(?m)^# --- Learnset\\. Set it to limit or choose which moves this mascot can learn ---\\R"
            + "# Learnset = [^\\r\\n]*(?:\\R|$)");

    private final Map<String, String> values;

    private BattleProfile(Map<String, String> values) { this.values = values; }

    public static BattleProfile parse(String text)
    {
        Map<String, String> found = new HashMap<>();
        for (String line : text.split("\\R"))
        {
            line = line.replace("\uFEFF", "").strip();
            int equals = line.indexOf('=');
            if (line.startsWith("#") || equals < 0) continue;
            found.put(line.substring(0, equals).strip().toLowerCase(Locale.ROOT), line.substring(equals + 1).strip());
        }
        return new BattleProfile(Map.copyOf(found));
    }

    /** The value of a key, empty when set to nothing, or null when the profile does not set it. */
    public String get(String key) { return values.get(key.toLowerCase(Locale.ROOT)); }

    /** A comma-separated value, or null when the key is not set. */
    public List<String> list(String key)
    {
        String value = get(key);
        if (value == null) return null;
        List<String> found = new ArrayList<>();
        for (String part : value.split(",")) found.add(part.strip());
        return found;
    }

    public int number(String key, int fallback)
    {
        String value = get(key);
        if (value == null || value.isEmpty()) return fallback;
        try { return Integer.parseInt(value.replace("+", "")); }
        catch (NumberFormatException invalid) { return fallback; }
    }

    public static Path path(String imageSet) { return Path.of("img", imageSet, "conf", FILE); }

    /** The profile of an image set, read once. {@link #EMPTY} when it has none. */
    public static BattleProfile forSet(String imageSet)
    {
        if (imageSet == null || imageSet.isEmpty() || imageSet.equals("moves")) return EMPTY;
        return LOADED.computeIfAbsent(imageSet, set ->
        {
            try { return Files.isRegularFile(path(set)) ? parse(Files.readString(path(set), StandardCharsets.UTF_8)) : EMPTY; }
            catch (IOException | RuntimeException e)
            {
                log.log(Level.WARNING, "Could not read the battle profile of " + set, e);
                return EMPTY;
            }
        });
    }

    static void reload() { LOADED.clear(); }

    /**
     * Sets keys in the text of a profile, keeping every other line: the key's active line is replaced, else its
     * commented-out one, else the line is added at the end.
     */
    public static String update(String text, Map<String, String> changes)
    {
        for (var change : changes.entrySet())
        {
            String line = change.getKey() + " = " + change.getValue();
            Matcher match = null;
            for (String prefix : new String[] { "(?im)^[ \\t]*", "(?im)^[ \\t]*#[ \\t]*" })
            {
                match = Pattern.compile(prefix + Pattern.quote(change.getKey()) + "[ \\t]*=[^\\r\\n]*").matcher(text);
                if (match.find()) break;
                match = null;
            }
            if (match == null) text += (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + line + "\n";
            else text = text.substring(0, match.start()) + line + text.substring(match.end());
        }
        return text;
    }

    /** Removes the old generated example while preserving explicit learnsets and other comments. */
    static String removeGeneratedLearnset(String text)
    {
        return GENERATED_LEARNSET.matcher(text).replaceAll("");
    }

    /** Writes the file through a temporary one and forgets the cached copy. */
    static synchronized void write(String imageSet, String text)
    {
        try
        {
            Path file = path(imageSet);
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(FILE + ".tmp");
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            LOADED.remove(imageSet);
        }
        catch (IOException | RuntimeException e)
        {
            log.log(Level.WARNING, "Could not write the battle profile of " + imageSet, e);
        }
    }
}
