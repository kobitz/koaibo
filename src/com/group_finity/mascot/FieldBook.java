package com.group_finity.mascot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Weather and terrain rules read from {@code img/moves/conf/field.txt}. See that file's header for the keys. */
public final class FieldBook
{
    public static final FieldBook EMPTY = new FieldBook(Map.of());
    public static final int CHIP_SECONDS = 6;

    public record Chip(int percent, List<String> exempt) { }

    /**
     * A terrain effect drawn from an image in img/moves. motion: grow (sprouts up from the floor), expand (spreads from
     * a point and fades), travel (runs along the floor), blink (opens and closes). anchor: floor or mascot.
     */
    public record Effect(String sprite, String motion, String anchor, double rate, double life, int minSize, int maxSize,
                         int alpha, int frames, int speed, int minRange, int maxRange, int sway) { }

    public record Field(String name, String key, boolean weather, int seconds, int color, String visual,
                        Map<String, Integer> boost, Map<String, Integer> defend, Chip chip, int heal,
                        List<String> block, String ball, String text,
                        int tint, int screen, int mascots, int fps, Effect effect) { }

    private final Map<String, Field> fields;

    private FieldBook(Map<String, Field> fields) { this.fields = fields; }

    public static String keyOf(String name) { return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", ""); }

    public static FieldBook parse(String text)
    {
        Map<String, Field> found = new LinkedHashMap<>();
        for (String line : text.split("\\R"))
        {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\|");
            if (parts.length < 2) continue;
            String name = parts[0].strip();
            String kind = parts[1].strip().toLowerCase(Locale.ROOT);
            if (name.isEmpty() || !(kind.equals("weather") || kind.equals("terrain"))) continue;
            int seconds = 30, color = 0x888888, heal = 0, tint = -1, screen = 0, mascots = 0, fps = 0;
            String visual = "none", description = "", ball = "";
            Map<String, Integer> boost = new LinkedHashMap<>(), defend = new LinkedHashMap<>();
            Chip chip = null;
            Map<String, String> fx = new LinkedHashMap<>();
            List<String> block = new ArrayList<>();
            for (int i = 2; i < parts.length; i++)
            {
                int colon = parts[i].indexOf(':');
                if (colon < 0) continue;
                String label = parts[i].substring(0, colon).strip().toLowerCase(Locale.ROOT);
                String value = parts[i].substring(colon + 1).strip();
                try
                {
                    switch (label)
                    {
                        case "seconds" -> seconds = Math.max(1, Math.min(600, Integer.parseInt(value)));
                        case "color" -> color = Integer.parseInt(value.replace("#", ""), 16) & 0xFFFFFF;
                        case "visual" -> visual = value.toLowerCase(Locale.ROOT);
                        case "tint" -> tint = Integer.parseInt(value.replace("#", ""), 16) & 0xFFFFFF;
                        case "screen" -> screen = Math.max(0, Math.min(100, Integer.parseInt(value)));
                        case "fps" -> fps = Math.max(0, Math.min(30, Integer.parseInt(value)));
                        case "mascots" -> mascots = Math.max(0, Math.min(100, Integer.parseInt(value)));
                        case "boost" -> percents(value, boost);
                        case "defend" -> percents(value, defend);
                        case "heal" -> heal = Math.max(0, Math.min(100, Integer.parseInt(value)));
                        case "ball" -> ball = BattleMath.normalizeType(value);
                        case "text" -> description = value;
                        case "block" ->
                        {
                            for (String status : value.toLowerCase(Locale.ROOT).split("[ ,]+")) if (!status.isEmpty()) block.add(status);
                        }
                        case "chip" ->
                        {
                            String[] words = value.split("[ ,]+");
                            List<String> exempt = new ArrayList<>();
                            for (int w = 1; w < words.length; w++) exempt.add(BattleMath.normalizeType(words[w]));
                            chip = new Chip(Math.max(1, Math.min(100, Integer.parseInt(words[0]))), exempt);
                        }
                        case "sprite", "motion", "anchor", "rate", "life", "size", "alpha", "frames", "speed", "range", "sway" -> fx.put(label, value);
                        default -> { }
                    }
                }
                catch (NumberFormatException ignored) { }
            }
            found.put(keyOf(name), new Field(name, keyOf(name), kind.equals("weather"), seconds, color, visual,
                Map.copyOf(boost), Map.copyOf(defend), chip, heal, List.copyOf(block), ball, description,
                tint < 0 ? color : tint, screen, mascots, fps, effect(fx)));
        }
        return new FieldBook(found);
    }

    private static double number(Map<String, String> fx, String key, double fallback)
    {
        try { return fx.containsKey(key) ? Double.parseDouble(fx.get(key).split("\\s+")[0]) : fallback; }
        catch (NumberFormatException invalid) { return fallback; }
    }

    private static int[] pair(Map<String, String> fx, String key, int a, int b)
    {
        try
        {
            if (!fx.containsKey(key)) return new int[] { a, b };
            String[] words = fx.get(key).split("[ ,]+");
            int first = Integer.parseInt(words[0]);
            int second = words.length > 1 ? Integer.parseInt(words[1]) : first;
            return new int[] { Math.min(first, second), Math.max(first, second) };
        }
        catch (NumberFormatException invalid) { return new int[] { a, b }; }
    }

    private static Effect effect(Map<String, String> fx)
    {
        String file = fx.get("sprite");
        if (file == null || file.isBlank() || file.equalsIgnoreCase("none")) return null;
        String motion = fx.getOrDefault("motion", "grow").toLowerCase(Locale.ROOT);
        if (!List.of("grow", "expand", "travel", "blink").contains(motion)) motion = "grow";
        String anchor = fx.getOrDefault("anchor", motion.equals("blink") ? "mascot" : "floor").toLowerCase(Locale.ROOT);
        if (!anchor.equals("mascot")) anchor = "floor";
        int[] size = pair(fx, "size", 30, 60), range = pair(fx, "range", 55, 145);
        return new Effect(file.strip(), motion, anchor, Math.max(0.05, Math.min(200, number(fx, "rate", 2))),
            Math.max(0.2, Math.min(60, number(fx, "life", 4))), Math.max(4, size[0]), Math.max(4, size[1]),
            (int) Math.max(0, Math.min(100, number(fx, "alpha", 100))), (int) Math.max(1, Math.min(32, number(fx, "frames", 1))),
            (int) Math.max(0, Math.min(2000, number(fx, "speed", 200))), range[0], range[1],
            (int) Math.max(0, Math.min(60, number(fx, "sway", 4))));
    }

    private static void percents(String value, Map<String, Integer> into)
    {
        for (String pair : value.split(","))
        {
            String[] words = pair.strip().split("\\s+");
            if (words.length == 2) into.put(BattleMath.normalizeType(words[0]), Math.max(0, Math.min(500, Integer.parseInt(words[1]))));
        }
    }

    public boolean has(String key) { return fields.containsKey(key); }
    public Field get(String key) { return fields.get(key); }
    public List<Field> all() { return List.copyOf(fields.values()); }
}
