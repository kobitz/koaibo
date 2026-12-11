package com.group_finity.mascot;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Status condition numbers, colours and icons from {@code img/moves/conf/status.txt}. Missing lines keep the built-in defaults. */
public final class StatusBook
{
    public record Rule(String name, int color, String icon, int damage, double interval, Map<String, Integer> stat, int fail, int thaw,
                       double seconds, int selfHit, int power)
    {
        public long nanos() { return (long) (seconds * 1_000_000_000L); }
        public long intervalNanos() { return (long) (interval * 1_000_000_000L); }
        public int statPercent(String stat) { return this.stat.getOrDefault(stat, 100); }
    }

    private final Map<String, Rule> rules;

    private StatusBook(Map<String, Rule> rules) { this.rules = rules; }

    private static Rule defaults(String name)
    {
        return switch (name)
        {
            case "burn" -> new Rule(name, 0xE8502A, "status_burn.png", 6, 6, Map.of("atk", 50), 0, 0, 0, 0, 0);
            case "paralysis" -> new Rule(name, 0xF8C820, "status_paralysis.png", 0, 6, Map.of("speed", 50), 25, 0, 0, 0, 0);
            case "poison" -> new Rule(name, 0x9B4FC0, "status_poison.png", 12, 6, Map.of(), 0, 0, 0, 0, 0);
            case "freeze" -> new Rule(name, 0x62C8E8, "status_freeze.png", 0, 6, Map.of(), 0, 20, 0, 0, 0);
            case "sleep" -> new Rule(name, 0x7C8FB8, "status_sleep.png", 0, 6, Map.of(), 0, 0, 4, 0, 0);
            case "confusion" -> new Rule(name, 0xB07CD8, "", 0, 6, Map.of(), 0, 0, 5, 33, 40);
            case "flinch" -> new Rule(name, 0xB07CD8, "", 0, 6, Map.of(), 0, 0, 1.5, 0, 0);
            case "protect" -> new Rule(name, 0x3F7FD0, "", 0, 6, Map.of(), 0, 0, 6, 0, 0);
            default -> new Rule(name, 0x888888, "", 0, 6, Map.of(), 0, 0, 0, 0, 0);
        };
    }

    public static StatusBook parse(String text)
    {
        Map<String, Rule> found = new LinkedHashMap<>();
        for (String name : new String[] { "burn", "paralysis", "poison", "freeze", "sleep", "confusion", "flinch", "protect" })
            found.put(name, defaults(name));
        for (String line : text.split("\\R"))
        {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\|");
            String name = parts[0].strip().toLowerCase(Locale.ROOT);
            if (!found.containsKey(name)) continue;
            Rule d = found.get(name);
            int color = d.color(), damage = d.damage(), fail = d.fail(), thaw = d.thaw(), selfHit = d.selfHit(), power = d.power();
            double interval = d.interval(), seconds = d.seconds();
            String icon = d.icon();
            Map<String, Integer> stat = d.stat();
            for (int i = 1; i < parts.length; i++)
            {
                int colon = parts[i].indexOf(':');
                if (colon < 0) continue;
                String label = parts[i].substring(0, colon).strip().toLowerCase(Locale.ROOT);
                String value = parts[i].substring(colon + 1).strip();
                try
                {
                    switch (label)
                    {
                        case "color" -> color = Integer.parseInt(value.replace("#", ""), 16) & 0xFFFFFF;
                        case "icon" -> icon = value;
                        case "damage" -> damage = Math.max(0, Math.min(100, Integer.parseInt(value)));
                        case "interval" -> interval = Math.max(0.5, Math.min(120, Double.parseDouble(value)));
                        case "fail" -> fail = Math.max(0, Math.min(100, Integer.parseInt(value)));
                        case "thaw" -> thaw = Math.max(0, Math.min(100, Integer.parseInt(value)));
                        case "seconds" -> seconds = Math.max(0, Math.min(600, Double.parseDouble(value)));
                        case "self-hit" -> selfHit = Math.max(0, Math.min(100, Integer.parseInt(value)));
                        case "power" -> power = Math.max(1, Math.min(250, Integer.parseInt(value)));
                        case "stat" ->
                        {
                            Map<String, Integer> scaled = new HashMap<>();
                            for (String pair : value.split(","))
                            {
                                String[] words = pair.strip().split("\\s+");
                                String key = words[0].toLowerCase(Locale.ROOT);
                                if (words.length == 2 && MoveEffect.STATS.contains(key))
                                    scaled.put(key, Math.max(1, Math.min(500, Integer.parseInt(words[1].replace("%", "")))));
                            }
                            stat = Map.copyOf(scaled);
                        }
                        default -> { }
                    }
                }
                catch (NumberFormatException ignored) { }
            }
            found.put(name, new Rule(name, color, icon, damage, interval, stat, fail, thaw, seconds, selfHit, power));
        }
        return new StatusBook(found);
    }

    public Rule get(String name) { return rules.getOrDefault(name.toLowerCase(Locale.ROOT), defaults(name.toLowerCase(Locale.ROOT))); }
}
