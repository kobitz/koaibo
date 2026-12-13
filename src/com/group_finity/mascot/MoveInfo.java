package com.group_finity.mascot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a move does, read from the attributes of its action in XML, for the Build window. Damaging moves
 * are Physical unless they set {@code ForceCategory}, {@code BeamHitCategory} or {@code ScanCategory} to
 * Special. A move that does no damage is Status. Secondary effects come from {@code ForceEffects}/{@code BeamHitEffects} (real, see {@link MoveEffect}),
 * from {@code MoveEffects}, a semicolon list of display text, and from a non-damage {@code ForceEffect}.
 * {@code MoveEffects} is a label only; it does not make anything happen.
 */
public record MoveInfo(String name, String type, String category, int power, int accuracy, List<String> effects)
{
    public static MoveInfo from(String name, Map<String, String> params)
    {
        int power = number(first(params, "ForcePower", "BeamHitPower", "ScanPower"), 0);
        int accuracy = number(first(params, "ForceAccuracy", "BeamHitAccuracy", "ScanAccuracy"), 100);
        String effect = first(params, "ForceEffect", "BeamMoveHitEffect", "BeamHitEffect");
        String special = first(params, "ForceCategory", "BeamHitCategory", "ScanCategory");
        boolean damaging = !"Status".equalsIgnoreCase(special)
            && (power > 0 || "Damage".equalsIgnoreCase(effect) || params.containsKey("ForceDamage"));
        String category = !damaging ? "Status" : "Special".equalsIgnoreCase(special) ? "Special" : "Physical";
        String type = first(params, "ForceType", "BeamHitType", "ScanType");
        if (type.isEmpty() && (damaging || "Status".equalsIgnoreCase(special))) type = BattleMath.DEFAULT_TYPE;
        List<String> effects = new ArrayList<>();
        String listed = params.getOrDefault("MoveEffects", "");
        for (String part : listed.split(";"))
            if (!part.isBlank()) effects.add(part.strip());
        for (MoveEffect secondary : MoveEffect.parse(first(params, "ForceEffects", "BeamHitEffects")))
            effects.add(secondary.describe());
        if ("Area".equalsIgnoreCase(params.get("ForceTarget"))) {
            String center = Boolean.parseBoolean(params.get("MoveCenterSelf")) ? "the caster" : "impact";
            effects.add("Hits mascots within " + number(params.getOrDefault("ForceRange", ""), 120) + " px of " + center);
        }
        if ("true".equalsIgnoreCase(params.get("ForceSubstitute")))
            effects.add("Spend 25% of max HP on a decoy that takes incoming hits, then retreat from the aim point");
        String described = describe(effect);
        if (!described.isEmpty() && listed.isBlank()) effects.add(described);
        return new MoveInfo(name, type, category, power, Math.max(0, Math.min(100, accuracy)), List.copyOf(effects));
    }

    private static String describe(String effect)
    {
        return switch (effect.toLowerCase(Locale.ROOT))
        {
            case "hop" -> "Knocks the target into a hop";
            case "stumble" -> "Makes the target stumble";
            case "carry" -> "Carries the target";
            case "behavior" -> "Forces the target into a behavior";
            case "dismiss" -> "Removes the target";
            default -> "";
        };
    }

    private static String first(Map<String, String> params, String... keys)
    {
        for (String key : keys)
        {
            String value = params.get(key);
            if (value != null && !value.isBlank()) return value.strip();
        }
        return "";
    }

    private static int number(String text, int fallback)
    {
        try
        {
            return text.isEmpty() ? fallback : Integer.parseInt(text);
        }
        catch (NumberFormatException scripted)
        {
            return fallback;
        }
    }

    /** One line for the Build window: Fire, Special, Power 40, Accuracy 100%. */
    public String summary()
    {
        StringBuilder text = new StringBuilder(name).append("  —  ");
        text.append(type.isEmpty() ? "No type" : type).append(" · ").append(category);
        if (!category.equals("Status")) text.append(" · ").append(power > 0 ? "Power " + power : "Flat damage");
        return text.append(" · Accuracy ").append(accuracy).append('%').toString();
    }

    /** The secondary effects, or None. */
    public String effectText()
    {
        return effects.isEmpty() ? "None" : String.join("; ", effects);
    }
}
