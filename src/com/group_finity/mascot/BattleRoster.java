package com.group_finity.mascot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Types and abilities for mascots, by image set name. Read from {@code img/moves/conf/roster.txt}:
 * {@code Paimon = Fairy / Flying} or {@code Mossfly, Mossflies = Bug / Grass ; ability Levitate}.
 * Several names may share a line, and names match ignoring case, spaces and punctuation. A pack's own
 * {@code Type}, {@code SecondaryType} and {@code Ability} in its XML take priority over this file.
 * {@code ; item Leftovers} gives a default held item, and {@code ; stats 55/55/50/45/65/55} the base stats in the order
 * HP, Attack, Defense, Special Attack, Special Defense, Speed. A mascot's {@link BattleProfile} wins over both.
 * {@code ; moves Tackle, Ember} lists the moves the mascot can learn (a pack's own {@code Moveset} or the profile's
 * {@code Learnset} wins), and {@code ; build Ember, Scratch} the moves it starts with.
 * A name also covers every image set that starts with it and continues after a separator or capital letter, so
 * {@code Eevee} covers {@code Eevee_Male_Shiny} and {@code EeveeFemale}; a longer, more specific name wins.
 */
public final class BattleRoster
{
    public static final BattleRoster EMPTY = new BattleRoster(Map.of());

    /** {@code stats} is empty or holds HP, Attack, Defense, Special Attack, Special Defense, Speed. */
    public record Entry(String type, String secondaryType, List<String> abilities, String item, List<Integer> stats,
                        List<String> moves, List<String> build)
    {
        public Entry(String type, String secondaryType, List<String> abilities, String item, List<Integer> stats)
        {
            this(type, secondaryType, abilities, item, stats, List.of(), List.of());
        }

        public Entry(String type, String secondaryType, List<String> abilities, String item)
        {
            this(type, secondaryType, abilities, item, List.of());
        }

        /** One base stat by name (HP, Attack, Defense, SpecialAttack, SpecialDefense, Speed), or -1 when the roster has none. */
        public int stat(String name)
        {
            int index = switch (name) { case "HP" -> 0; case "Attack" -> 1; case "Defense" -> 2;
                case "SpecialAttack" -> 3; case "SpecialDefense" -> 4; case "Speed" -> 5; default -> -1; };
            return index < 0 || stats.size() != 6 ? -1 : stats.get(index);
        }
    }

    /** Points a mascot can spend on its stats in the Build window, and the most one stat can take (lines {@code @points} and {@code @max} in roster.txt). */
    public static final int DEFAULT_POINTS = 63, DEFAULT_MAX_PER_STAT = 31;

    private final Map<String, Entry> entries;
    private final int points, maxPerStat;

    private BattleRoster(Map<String, Entry> entries) { this(entries, DEFAULT_POINTS, DEFAULT_MAX_PER_STAT); }

    private BattleRoster(Map<String, Entry> entries, int points, int maxPerStat)
    {
        this.entries = entries;
        this.points = points;
        this.maxPerStat = maxPerStat;
    }

    /** Stat points each mascot gets to spend. */
    public int trainingPoints() { return points; }

    /** The most points one stat can take. */
    public int trainingMax() { return maxPerStat; }

    public static BattleRoster parse(String text)
    {
        Map<String, Entry> found = new HashMap<>();
        int points = DEFAULT_POINTS, maxPerStat = DEFAULT_MAX_PER_STAT;
        for (String line : text.split("\\R"))
        {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("@"))
            {
                String[] words = line.substring(1).strip().split("\\s+");
                try
                {
                    if (words.length == 2 && words[0].equalsIgnoreCase("points")) points = Math.max(0, Math.min(1000, Integer.parseInt(words[1])));
                    if (words.length == 2 && words[0].equalsIgnoreCase("max")) maxPerStat = Math.max(0, Math.min(1000, Integer.parseInt(words[1])));
                }
                catch (NumberFormatException ignored) { }
                continue;
            }
            int equals = line.indexOf('=');
            if (equals < 0) continue;
            String[] sections = line.substring(equals + 1).split(";");
            String[] types = sections[0].split("/");
            String type = types[0].strip();
            if (type.isEmpty()) continue;
            String secondary = types.length > 1 ? types[1].strip() : "";
            List<String> abilities = new ArrayList<>();
            String item = "";
            List<Integer> stats = List.of();
            List<String> moves = new ArrayList<>(), build = new ArrayList<>();
            for (int i = 1; i < sections.length; i++)
            {
                String part = sections[i].strip();
                if (part.toLowerCase(Locale.ROOT).startsWith("item")) item = part.substring("item".length()).strip();
                if (part.toLowerCase(Locale.ROOT).startsWith("moves"))
                    for (String name : part.substring("moves".length()).split(","))
                        if (!name.isBlank()) moves.add(name.strip());
                if (part.toLowerCase(Locale.ROOT).startsWith("build"))
                    for (String name : part.substring("build".length()).split(","))
                        if (!name.isBlank()) build.add(name.strip());
                if (part.toLowerCase(Locale.ROOT).startsWith("stats"))
                {
                    List<Integer> numbers = new ArrayList<>();
                    try
                    {
                        for (String number : part.substring("stats".length()).split("[/,\\s]+"))
                            if (!number.isBlank()) numbers.add(Integer.parseInt(number.strip()));
                    }
                    catch (NumberFormatException e) { numbers.clear(); }
                    stats = numbers.size() == 6 && numbers.stream().allMatch(n -> n >= 1) ? List.copyOf(numbers) : List.of();
                }
                if (part.toLowerCase(Locale.ROOT).startsWith("ability"))
                    for (String name : part.substring("ability".length()).split(","))
                        if (!name.isBlank()) abilities.add(name.strip());
            }
            Entry entry = new Entry(type, secondary, List.copyOf(abilities), item, stats, List.copyOf(moves), List.copyOf(build));
            for (String name : line.substring(0, equals).split(","))
                if (!key(name).isEmpty()) found.put(key(name), entry);
        }
        return new BattleRoster(found, points, maxPerStat);
    }

    public Entry find(String imageSet)
    {
        if (imageSet == null) return null;
        Entry exact = entries.get(key(imageSet));
        if (exact != null) return exact;
        // Less specific names: the longest listed name that ends at a separator or a capital letter.
        for (int end = imageSet.length() - 1; end > 0; end--)
        {
            char before = imageSet.charAt(end - 1), at = imageSet.charAt(end);
            boolean boundary = !Character.isLetterOrDigit(at) || (Character.isUpperCase(at) && Character.isLowerCase(before));
            if (!boundary) continue;
            Entry found = entries.get(key(imageSet.substring(0, end)));
            if (found != null) return found;
        }
        return null;
    }

    static String key(String name)
    {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
