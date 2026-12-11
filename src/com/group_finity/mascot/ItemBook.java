package com.group_finity.mascot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Held items, read from {@code img/moves/conf/items.txt}: {@code Charcoal | boost: Fire 120% | text: ...}.
 * See the header of that file for every key. An item with no rule can still be chosen and shown.
 */
public final class ItemBook
{
    public static final ItemBook EMPTY = new ItemBook(Map.of());
    /** Seconds a used-up item takes to come back. */
    public static final int RESTORE_SECONDS = 60;
    public static final int REGEN_SECONDS = 6;
    /** A Choice item holder is locked to its last move for this long after casting it. */
    public static final int CHOICE_SECONDS = 30;

    /** When a single-use item fires: {@code hp} at or below a percent, any major {@code status}, or one named status. */
    public record When(String kind, int value, String status)
    {
        public boolean met(int hpPercent, String major)
        {
            return switch (kind)
            {
                case "hp" -> hpPercent <= value;
                case "status" -> !major.equals("none") && (status.isEmpty() || status.equals(major));
                default -> false;
            };
        }
    }

    public record Regen(int percent, Set<String> types) { }

    public record Item(String name, String text, Map<String, Integer> boost, int damagePercent, String damageKind, int superPercent,
                       Map<String, Integer> stat, int speedPercent, int selfDamage, Regen regen, int retaliate, boolean sash,
                       When when, List<MoveEffect> use, Set<String> fieldImmune, Map<String, Integer> fieldExtend, boolean choice, boolean noStatus)
    {
        /** True for an item that is used up. */
        public boolean consumable() { return sash || when != null; }
    }

    private final Map<String, Item> items;

    private ItemBook(Map<String, Item> items) { this.items = items; }

    public static ItemBook parse(String text)
    {
        Map<String, Item> found = new LinkedHashMap<>();
        for (String line : text.split("\\R"))
        {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\|");
            String name = parts[0].strip();
            if (name.isEmpty()) continue;
            Map<String, Integer> boost = new HashMap<>(), stat = new HashMap<>(), extend = new HashMap<>();
            Set<String> fieldImmune = new HashSet<>();
            List<MoveEffect> use = new ArrayList<>();
            int damage = 100, sup = 100, speed = 100, selfDamage = 0, retaliate = 0;
            String kind = "any", description = "";
            Regen regen = null;
            boolean sash = false, choice = false, noStatus = false;
            When when = null;
            for (int i = 1; i < parts.length; i++)
            {
                int colon = parts[i].indexOf(':');
                if (colon < 0) continue;
                String label = parts[i].substring(0, colon).strip().toLowerCase(Locale.ROOT);
                String value = parts[i].substring(colon + 1).strip();
                String[] words = value.split("\\s+");
                try
                {
                    switch (label)
                    {
                        case "text" -> description = value;
                        case "boost" -> pairs(value, boost, true);
                        case "stat" -> pairs(value, stat, false);
                        case "field-extend" -> pairs(value, extend, false);
                        case "damage" ->
                        {
                            damage = percent(words[0]);
                            if (words.length > 1 && (words[1].equalsIgnoreCase("special") || words[1].equalsIgnoreCase("physical")))
                                kind = words[1].toLowerCase(Locale.ROOT);
                        }
                        case "super" -> sup = percent(words[0]);
                        case "speed" -> speed = percent(words[0]);
                        case "self-damage" -> selfDamage = Math.max(0, Math.min(50, Integer.parseInt(words[0])));
                        case "retaliate" -> retaliate = Math.max(0, Math.min(50, Integer.parseInt(words[0])));
                        case "sash" -> sash = value.equalsIgnoreCase("yes");
                        case "no-status" -> noStatus = value.equalsIgnoreCase("yes");
                        case "choice" -> choice = value.equalsIgnoreCase("yes");
                        case "field-immune" -> { for (String key : words) if (!key.isEmpty()) fieldImmune.add(FieldBook.keyOf(key)); }
                        case "regen" ->
                        {
                            Set<String> types = new HashSet<>();
                            for (int w = 1; w < words.length; w++) types.add(TypeChart.key(words[w]));
                            regen = new Regen(Math.max(1, Math.min(50, Integer.parseInt(words[0]))), Set.copyOf(types));
                        }
                        case "use-when" ->
                        {
                            String v = value.toLowerCase(Locale.ROOT).replace(" ", "");
                            if (v.matches("hp<=\\d{1,3}")) when = new When("hp", Integer.parseInt(v.substring(4)), "");
                            else if (v.equals("status")) when = new When("status", 0, "");
                            else if (v.matches("status:[a-z]+")) when = new When("status", 0, v.substring(7));
                        }
                        case "use" -> use.addAll(MoveEffect.parse(value));
                        default -> { }
                    }
                }
                catch (RuntimeException ignored) { }
            }
            found.put(name.toLowerCase(Locale.ROOT), new Item(name, description, Map.copyOf(boost), damage, kind, sup, Map.copyOf(stat), speed,
                selfDamage, regen, retaliate, sash, when, List.copyOf(use), Set.copyOf(fieldImmune), Map.copyOf(extend), choice, noStatus));
        }
        return new ItemBook(found);
    }

    private static int percent(String text) { return Math.max(1, Math.min(500, Integer.parseInt(text.replace("%", "").strip()))); }

    private static void pairs(String value, Map<String, Integer> into, boolean typeKey)
    {
        for (String pair : value.split(","))
        {
            String[] words = pair.strip().split("\\s+");
            if (words.length != 2) continue;
            into.put(typeKey ? TypeChart.key(BattleMath.normalizeType(words[0])) : statOrField(words[0]), percent(words[1]));
        }
    }

    /** Stat names (atk, def...) keep their form; field names reduce to letters only. */
    private static String statOrField(String word)
    {
        String lower = word.toLowerCase(Locale.ROOT);
        return MoveEffect.STATS.contains(lower) ? lower : FieldBook.keyOf(word);
    }

    public Item find(String name) { return name == null ? null : items.get(name.strip().toLowerCase(Locale.ROOT)); }
    public List<String> names() { return items.values().stream().map(Item::name).toList(); }
    public String text(String name) { Item item = find(name); return item == null ? "" : item.text(); }

    /** Damage scale for the holder's move of this kind that is {@code superEffective} or not. */
    public double damageScale(String name, String moveType, boolean special, boolean superEffective)
    {
        Item item = find(name);
        if (item == null) return 1;
        double scale = item.boost().getOrDefault(TypeChart.key(BattleMath.normalizeType(moveType)), 100) / 100.0;
        if (item.damageKind().equals("any") || (item.damageKind().equals("special") == special)) scale *= item.damagePercent() / 100.0;
        if (superEffective) scale *= item.superPercent() / 100.0;
        return scale;
    }

    public double speedScale(String name) { Item item = find(name); return item == null ? 1 : item.speedPercent() / 100.0; }
}
