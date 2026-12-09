package com.group_finity.mascot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which types hit which. Read from {@code img/moves/conf/types.txt}, one line per attacking type:
 * {@code Fire | super: Grass Ice | resisted: Fire Water | immune: }. A pair not listed is neutral.
 */
public final class TypeChart
{
    public static final TypeChart EMPTY = new TypeChart(Map.of(), Map.of(), Map.of(), Set.of());

    private final Map<String, Set<String>> superEffective, resisted, immune;
    private final Set<String> names;

    private TypeChart(Map<String, Set<String>> superEffective, Map<String, Set<String>> resisted,
                      Map<String, Set<String>> immune, Set<String> names)
    {
        this.superEffective = superEffective;
        this.resisted = resisted;
        this.immune = immune;
        this.names = names;
    }

    public static TypeChart parse(String text)
    {
        Map<String, Set<String>> sup = new HashMap<>(), res = new HashMap<>(), imm = new HashMap<>();
        Set<String> names = new LinkedHashSet<>();
        for (String line : text.split("\\R"))
        {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\|");
            String attacker = parts[0].strip();
            if (attacker.isEmpty()) continue;
            String key = key(attacker);
            names.add(attacker);
            sup.put(key, new HashSet<>());
            res.put(key, new HashSet<>());
            imm.put(key, new HashSet<>());
            for (int i = 1; i < parts.length; i++)
            {
                int colon = parts[i].indexOf(':');
                if (colon < 0) continue;
                String label = parts[i].substring(0, colon).strip().toLowerCase(Locale.ROOT);
                Map<String, Set<String>> target = label.equals("super") ? sup : label.equals("resisted") ? res
                    : label.equals("immune") ? imm : null;
                if (target == null) continue;
                for (String word : parts[i].substring(colon + 1).trim().split("\\s+"))
                    if (!word.isEmpty()) target.get(key).add(key(word));
            }
        }
        return new TypeChart(sup, res, imm, names);
    }

    /** Type names in the order the file lists them. */
    public Set<String> names() { return names; }

    public boolean isEmpty() { return names.isEmpty(); }

    /** 0 for immune, 0.5 resisted, 2 super effective, otherwise 1. */
    public double effectiveness(String attackType, String defenseType)
    {
        String attack = key(BattleMath.normalizeType(attackType)), defense = key(BattleMath.normalizeType(defenseType));
        if (immune.getOrDefault(attack, Set.of()).contains(defense)) return 0;
        if (superEffective.getOrDefault(attack, Set.of()).contains(defense)) return 2;
        if (resisted.getOrDefault(attack, Set.of()).contains(defense)) return 0.5;
        return 1;
    }

    static String key(String name) { return name.strip().toLowerCase(Locale.ROOT); }
}
