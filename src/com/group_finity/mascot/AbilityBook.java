package com.group_finity.mascot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What abilities do. Read from {@code img/moves/conf/abilities.txt}, one line per ability:
 * {@code Earth Eater | absorb: Ground 25% | text: Ground moves heal it instead.}
 * <p>{@code immune:} lists move types that do nothing. {@code absorb:} lists a type and a percent of maximum
 * HP healed when that type of move lands. An absorbed move also does no damage. An ability with no effect
 * listed can still be chosen and shown.
 */
public final class AbilityBook
{
    public static final AbilityBook EMPTY = new AbilityBook(Map.of());

    public record Ability(String name, Set<String> immune, Map<String, Integer> absorb, boolean preventsRecoil, boolean maxHits, String text) { }

    private final Map<String, Ability> abilities;

    private AbilityBook(Map<String, Ability> abilities) { this.abilities = abilities; }

    public static AbilityBook parse(String text)
    {
        Map<String, Ability> found = new LinkedHashMap<>();
        for (String line : text.split("\\R"))
        {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\|");
            String name = parts[0].strip();
            if (name.isEmpty()) continue;
            Set<String> immune = new HashSet<>();
            Map<String, Integer> absorb = new HashMap<>();
            boolean preventsRecoil = false;
            boolean maxHits = false;
            String description = "";
            for (int i = 1; i < parts.length; i++)
            {
                int colon = parts[i].indexOf(':');
                if (colon < 0) continue;
                String label = parts[i].substring(0, colon).strip().toLowerCase(Locale.ROOT);
                String value = parts[i].substring(colon + 1).strip();
                switch (label)
                {
                    case "immune" -> { for (String type : value.split("\\s+")) if (!type.isEmpty()) immune.add(TypeChart.key(type)); }
                    case "absorb" ->
                    {
                        String[] pair = value.split("\\s+");
                        if (pair.length >= 1 && !pair[0].isEmpty())
                            absorb.put(TypeChart.key(pair[0]), percent(pair.length > 1 ? pair[1] : "25"));
                    }
                    case "recoil" -> preventsRecoil = value.equalsIgnoreCase("immune");
                    case "hits" -> maxHits = value.equalsIgnoreCase("max");
                    case "text" -> description = value;
                    default -> { }
                }
            }
            found.put(name.toLowerCase(Locale.ROOT), new Ability(name, Set.copyOf(immune), Map.copyOf(absorb), preventsRecoil, maxHits, description));
        }
        return new AbilityBook(found);
    }

    private static int percent(String text)
    {
        try
        {
            return Math.max(1, Math.min(100, Integer.parseInt(text.replace("%", "").strip())));
        }
        catch (NumberFormatException bad)
        {
            return 25;
        }
    }

    public Ability find(String name)
    {
        return name == null ? null : abilities.get(name.strip().toLowerCase(Locale.ROOT));
    }

    /** The one-line description, or empty for an unknown ability. */
    public String text(String name)
    {
        var ability = find(name);
        return ability == null ? "" : ability.text();
    }

    public boolean preventsRecoil(String name)
    {
        var ability = find(name);
        return ability != null && ability.preventsRecoil();
    }

    public boolean maximizesHits(String name)
    {
        var ability = find(name);
        return ability != null && ability.maxHits();
    }

    /** Whether the ability stops a move of this type from doing damage. */
    public boolean blocks(String name, String moveType)
    {
        var ability = find(name);
        if (ability == null) return false;
        String type = TypeChart.key(BattleMath.normalizeType(moveType));
        return ability.immune().contains(type) || ability.absorb().containsKey(type);
    }

    /** Percent of maximum HP healed when this move type lands, or 0. */
    public int absorbPercent(String name, String moveType)
    {
        var ability = find(name);
        return ability == null ? 0 : ability.absorb().getOrDefault(TypeChart.key(BattleMath.normalizeType(moveType)), 0);
    }
}
