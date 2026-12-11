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
 * {@code ; item Leftovers} gives a default held item. A mascot's {@link BattleProfile} wins over both.
 */
public final class BattleRoster
{
    public static final BattleRoster EMPTY = new BattleRoster(Map.of());

    public record Entry(String type, String secondaryType, List<String> abilities, String item) { }

    private final Map<String, Entry> entries;

    private BattleRoster(Map<String, Entry> entries) { this.entries = entries; }

    public static BattleRoster parse(String text)
    {
        Map<String, Entry> found = new HashMap<>();
        for (String line : text.split("\\R"))
        {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int equals = line.indexOf('=');
            if (equals < 0) continue;
            String[] sections = line.substring(equals + 1).split(";");
            String[] types = sections[0].split("/");
            String type = types[0].strip();
            if (type.isEmpty()) continue;
            String secondary = types.length > 1 ? types[1].strip() : "";
            List<String> abilities = new ArrayList<>();
            String item = "";
            for (int i = 1; i < sections.length; i++)
            {
                String part = sections[i].strip();
                if (part.toLowerCase(Locale.ROOT).startsWith("item")) item = part.substring("item".length()).strip();
                if (part.toLowerCase(Locale.ROOT).startsWith("ability"))
                    for (String name : part.substring("ability".length()).split(","))
                        if (!name.isBlank()) abilities.add(name.strip());
            }
            Entry entry = new Entry(type, secondary, List.copyOf(abilities), item);
            for (String name : line.substring(0, equals).split(","))
                if (!key(name).isEmpty()) found.put(key(name), entry);
        }
        return new BattleRoster(found);
    }

    public Entry find(String imageSet)
    {
        return imageSet == null ? null : entries.get(key(imageSet));
    }

    static String key(String name)
    {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
