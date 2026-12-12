package com.group_finity.mascot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One secondary effect of a move: a status condition or a stat stage change, with a percent chance, aimed at
 * the target or at the user. Written as {@code [self.]kind[+N|-N]:chance} and joined with {@code /}, for example
 * {@code burn:10}, {@code spdef-1:20}, {@code self.atk+2:100} or {@code flinch:30/burn:10}. The chance defaults
 * to 100.
 */
public record MoveEffect(String kind, int delta, int chance, boolean self)
{
    public static final List<String> STATUSES = List.of("burn", "paralysis", "poison", "freeze", "sleep", "cure", "protect", "confusion", "flinch", "pass");
    /** {@code heal+N} restores N% of the subject's max HP. {@code drain+N} restores N% of the damage the move dealt. */
    public static final List<String> HEALS = List.of("heal", "drain");
    public static final List<String> STATS = List.of("atk", "def", "spatk", "spdef", "speed", "accuracy");
    private static final Pattern TOKEN = Pattern.compile("(self\\.)?([a-z]+)([+-]\\d{1,3})?(?::(\\d{1,3}))?");

    public boolean isDamageRule()
    {
        return kind.equals("hits") || kind.equals("multihit") || kind.equals("recoil") || kind.equals("contact") || isFieldRule();
    }

    /** Rules that change a move with the weather or terrain: {@code fpower<field>+N}, {@code facc<field>+N}, {@code fheal<field>+N}, {@code weatherball}, {@code terrainpulse}. */
    public boolean isFieldRule() { return fieldRulePrefix(kind) != null || kind.equals("weatherball") || kind.equals("terrainpulse"); }

    /** The prefix (fpower, facc, fheal) when the kind is one of those followed by a real field key, else null. */
    static String fieldRulePrefix(String kind)
    {
        for (String prefix : new String[] { "fpower", "facc", "fheal" })
            if (kind.startsWith(prefix) && BattleData.field().has(kind.substring(prefix.length()))) return prefix;
        return null;
    }

    /** The field key a field rule refers to. */
    public String fieldKey() { String prefix = fieldRulePrefix(kind); return prefix == null ? "" : kind.substring(prefix.length()); }

    /** True for the {@code contact} marker on moves that touch the target, which abilities like Static react to. */
    public boolean isContact() { return kind.equals("contact"); }

    public boolean isField() { return BattleData.field().has(kind); }

    public boolean isStat() { return STATS.contains(kind); }

    /** Valid effects in the text. Anything unreadable is left out, see {@link #valid(String)}. */
    public static List<MoveEffect> parse(String text)
    {
        List<MoveEffect> effects = new ArrayList<>();
        if (text == null) return effects;
        for (String part : text.split("/"))
        {
            MoveEffect effect = one(part.strip().toLowerCase(Locale.ROOT));
            if (effect != null) effects.add(effect);
        }
        return effects;
    }

    /** True when every token in the text is a readable effect. */
    public static boolean valid(String text)
    {
        if (text == null || text.isBlank()) return true;
        return parse(text).size() == text.split("/").length;
    }

    private static MoveEffect one(String token)
    {
        Matcher m = TOKEN.matcher(token);
        if (!m.matches()) return null;
        String kind = m.group(2);
        int chance = m.group(4) == null ? 100 : Integer.parseInt(m.group(4));
        if (chance < 1 || chance > 100) return null;
        if (m.group(3) == null && chance == 100 && BattleData.field().has(kind)) return new MoveEffect(kind, 0, 100, true);
        if (m.group(1) == null && chance == 100)
        {
            if ((kind.equals("weatherball") || kind.equals("terrainpulse")) && m.group(3) == null) return new MoveEffect(kind, 0, 100, false);
            String prefix = fieldRulePrefix(kind);
            if (prefix != null && m.group(3) != null)
            {
                int value = Integer.parseInt(m.group(3).replace("+", ""));
                boolean ok = switch (prefix) { case "fpower" -> value >= -90 && value <= 400 && value != 0; default -> value >= 1 && value <= 100; };
                return ok ? new MoveEffect(kind, value, 100, false) : null;
            }
        }
        if (chance == 100 && m.group(1) == null)
        {
            String value = m.group(3);
            if ((kind.equals("multihit") || kind.equals("contact")) && value == null) return new MoveEffect(kind, 0, 100, false);
            if (kind.equals("hits") && value != null && value.matches("[+]([2-9]|10)"))
                return new MoveEffect(kind, Integer.parseInt(value), 100, false);
            if (kind.equals("recoil") && value != null && value.matches("[+]([2-9]|10)"))
                return new MoveEffect(kind, Integer.parseInt(value), 100, true);
        }
        if (STATUSES.contains(kind)) return m.group(3) == null ? new MoveEffect(kind, 0, chance, m.group(1) != null) : null;
        if (STATS.contains(kind) && m.group(3) != null)
        {
            int delta = Integer.parseInt(m.group(3).replace("+", ""));
            return delta == 0 || Math.abs(delta) > 6 ? null : new MoveEffect(kind, delta, chance, m.group(1) != null);
        }
        if (HEALS.contains(kind) && m.group(3) != null && m.group(3).startsWith("+"))
        {
            int percent = Integer.parseInt(m.group(3).substring(1));
            return percent < 1 || percent > 100 ? null : new MoveEffect(kind, percent, chance, m.group(1) != null);
        }
        return null;
    }

    public static String statName(String kind)
    {
        return switch (kind)
        {
            case "atk" -> "Attack";
            case "def" -> "Defense";
            case "spatk" -> "Sp. Atk";
            case "spdef" -> "Sp. Def";
            case "speed" -> "Speed";
            case "accuracy" -> "Accuracy";
            default -> kind;
        };
    }

    /** Text for the Build window, for example "10% chance to burn the target". */
    public String describe()
    {
        if (kind.equals("contact")) return "Makes contact";
        if (kind.equals("multihit")) return "Hits 2–5 times";
        if (kind.equals("hits")) return "Hits " + delta + " times";
        if (kind.equals("recoil")) return "User takes 1/" + delta + " of damage dealt as recoil";
        if (kind.equals("weatherball")) return "Becomes the type of the current weather and doubles in power";
        if (kind.equals("terrainpulse")) return "Becomes the type of the current terrain and doubles in power";
        if (isFieldRule())
        {
            String name = BattleData.field().get(fieldKey()).name();
            return switch (fieldRulePrefix(kind))
            {
                case "fpower" -> "Power " + (delta > 0 ? "+" : "") + delta + "% in " + name;
                case "facc" -> "Accuracy becomes " + delta + "% in " + name;
                default -> "Restores " + delta + "% of the user's max HP in " + name;
            };
        }
        if (BattleData.field().has(kind)) return "Brings " + BattleData.field().get(kind).name() + " for " + BattleData.field().get(kind).seconds() + " seconds";
        String who = self ? "the user" : "the target";
        String chanceText = chance >= 100 ? "" : chance + "% chance to ";
        if (isStat())
        {
            String verb = delta > 0 ? (Math.abs(delta) > 1 ? "sharply raise" : "raise") : (Math.abs(delta) > 1 ? "sharply lower" : "lower");
            String text = chanceText + verb + " " + who + "'s " + statName(kind) + " by " + Math.abs(delta);
            return chance >= 100 ? Character.toUpperCase(text.charAt(0)) + text.substring(1) : capitalize(text);
        }
        if (HEALS.contains(kind))
            return capitalize(chanceText + "restore " + delta + (kind.equals("heal") ? "% of " + who + "'s max HP" : "% of the damage dealt as HP"));
        String text = switch (kind)
        {
            case "protect" -> "protect " + who + " from every move for 6 seconds";
            case "pass" -> "pass the user's stat changes and confusion to the target";
            case "cure" -> "cure " + who + " of burn, poison, paralysis, freeze and sleep";
            case "sleep" -> "put " + who + " to sleep";
            case "burn" -> "burn " + who;
            case "paralysis" -> "paralyze " + who;
            case "poison" -> "poison " + who;
            case "freeze" -> "freeze " + who;
            case "confusion" -> "confuse " + who;
            default -> "make " + who + " flinch";
        };
        return capitalize(chanceText + text);
    }

    private static String capitalize(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
