package com.group_finity.mascot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pokemon-style damage maths. Pure functions so every rule is testable without a running mascot.
 * Level is fixed at 50. Type names are free text from pack XML, and a type outside the chart is neutral.
 */
public final class BattleMath
{
    public static final int DEFAULT_STAT = 50;
    public static final String DEFAULT_TYPE = "Normal";
    static final double STAB = 1.5;
    static final double MIN_ROLL = 0.85;

    public record Stats(int attack, int defense, String type, int specialAttack, int specialDefense, int speed, String secondaryType, String ability)
    {
        public Stats
        {
            attack = clampStat(attack);
            defense = clampStat(defense);
            type = normalizeType(type);
            specialAttack = clampStat(specialAttack);
            specialDefense = clampStat(specialDefense);
            speed = clampStat(speed);
            secondaryType = secondaryType == null ? "" : secondaryType.trim();
            if (secondaryType.equalsIgnoreCase(type)) secondaryType = "";
            ability = ability == null ? "" : ability.trim();
        }

        public Stats(int attack, int defense, String type)
        {
            this(attack, defense, type, attack, defense, DEFAULT_STAT, "", "");
        }

        Stats withAbility(String selected)
        {
            return new Stats(attack, defense, type, specialAttack, specialDefense, speed, secondaryType, selected);
        }

        boolean earthEater() { return ability.equalsIgnoreCase("Earth Eater"); }

        public static final Stats DEFAULT = new Stats(DEFAULT_STAT, DEFAULT_STAT, DEFAULT_TYPE);
    }

    /** One attack. Power 0 means a flat hit that ignores stats and types. Accuracy is a percentage. */
    public record Move(int power, String type, int accuracy, boolean special)
    {
        public Move
        {
            power = Math.max(0, Math.min(250, power));
            type = normalizeType(type);
            accuracy = Math.max(0, Math.min(100, accuracy));
        }

        public Move(int power, String type, int accuracy) { this(power, type, accuracy, false); }

        public boolean flat() { return power == 0; }
    }

    private static final Map<String, Set<String>> SUPER = new HashMap<>();
    private static final Map<String, Set<String>> RESIST = new HashMap<>();
    private static final Map<String, Set<String>> IMMUNE = new HashMap<>();

    static
    {
        chart("Normal", "", "Rock Steel", "Ghost");
        chart("Fire", "Grass Ice Bug Steel", "Fire Water Rock Dragon", "");
        chart("Water", "Fire Ground Rock", "Water Grass Dragon", "");
        chart("Electric", "Water Flying", "Electric Grass Dragon", "Ground");
        chart("Grass", "Water Ground Rock", "Fire Grass Poison Flying Bug Dragon Steel", "");
        chart("Ice", "Grass Ground Flying Dragon", "Fire Water Ice Steel", "");
        chart("Fighting", "Normal Ice Rock Dark Steel", "Poison Flying Psychic Bug Fairy", "Ghost");
        chart("Poison", "Grass Fairy", "Poison Ground Rock Ghost", "Steel");
        chart("Ground", "Fire Electric Poison Rock Steel", "Grass Bug", "Flying");
        chart("Flying", "Grass Fighting Bug", "Electric Rock Steel", "");
        chart("Psychic", "Fighting Poison", "Psychic Steel", "Dark");
        chart("Bug", "Grass Psychic Dark", "Fire Fighting Poison Flying Ghost Steel Fairy", "");
        chart("Rock", "Fire Ice Flying Bug", "Fighting Ground Steel", "");
        chart("Ghost", "Psychic Ghost", "Dark", "Normal");
        chart("Dragon", "Dragon", "Steel", "Fairy");
        chart("Dark", "Psychic Ghost", "Fighting Dark Fairy", "");
        chart("Steel", "Ice Rock Fairy", "Fire Water Electric Steel", "");
        chart("Fairy", "Fighting Dragon Dark", "Fire Poison Steel", "");
    }

    private BattleMath() { }

    private static void chart(String attacker, String superEffective, String resisted, String immune)
    {
        String key = attacker.toLowerCase(Locale.ROOT);
        SUPER.put(key, words(superEffective));
        RESIST.put(key, words(resisted));
        IMMUNE.put(key, words(immune));
    }

    private static Set<String> words(String list)
    {
        Set<String> set = new HashSet<>();
        for (String word : list.split(" "))
            if (!word.isEmpty()) set.add(word.toLowerCase(Locale.ROOT));
        return set;
    }

    public static int clampStat(int stat)
    {
        return Math.max(1, Math.min(9999, stat));
    }

    public static String normalizeType(String type)
    {
        return type == null || type.isBlank() ? DEFAULT_TYPE : type.trim();
    }

    /** 0 for immune, 0.5 resisted, 2 super effective, otherwise 1. */
    public static double effectiveness(String attackType, String defenseType)
    {
        String attack = normalizeType(attackType).toLowerCase(Locale.ROOT);
        String defense = normalizeType(defenseType).toLowerCase(Locale.ROOT);
        if (IMMUNE.getOrDefault(attack, Set.of()).contains(defense)) return 0;
        if (SUPER.getOrDefault(attack, Set.of()).contains(defense)) return 2;
        if (RESIST.getOrDefault(attack, Set.of()).contains(defense)) return 0.5;
        return 1;
    }

    /** Whether an attack lands. {@code roll} is in [0,1). */
    public static boolean hits(int accuracy, double roll)
    {
        return roll * 100 < Math.max(0, Math.min(100, accuracy));
    }

    /**
     * Hit points taken. {@code roll} in [0,1) picks the damage spread between 85% and 100%.
     * A flat move returns {@code flatDamage}. Otherwise the result is 0 only when the target is immune
     * and at least 1 in every other case.
     */
    public static int damage(Stats attacker, Stats defender, Move move, int flatDamage, double roll)
    {
        if (move.flat()) return Math.max(1, flatDamage);
        if (absorbs(defender, move)) return 0;
        double effect = effectiveness(move.type(), defender.type());
        if (!defender.secondaryType().isEmpty()) effect *= effectiveness(move.type(), defender.secondaryType());
        if (effect == 0) return 0;
        // Level 50: floor(2 * 50 / 5 + 2) = 22.
        int attack = move.special() ? attacker.specialAttack() : attacker.attack();
        int defense = move.special() ? defender.specialDefense() : defender.defense();
        int base = 22 * move.power() * attack / defense / 50 + 2;
        double stab = (move.type().equalsIgnoreCase(attacker.type()) || move.type().equalsIgnoreCase(attacker.secondaryType())) ? STAB : 1;
        double spread = MIN_ROLL + (1 - MIN_ROLL) * Math.max(0, Math.min(1, roll));
        return Math.max(1, (int) Math.floor(base * stab * effect * spread));
    }

    static boolean absorbs(Stats defender, Move move)
    {
        return !move.flat() && defender.earthEater() && move.type().equalsIgnoreCase("Ground");
    }

    /** Hit points one use of a move takes: 0 on a miss or an immune target, otherwise at least 1. */
    public static int resolve(Stats attacker, Stats defender, Move move, int flatDamage, double hitRoll, double spreadRoll)
    {
        if (!hits(move.accuracy(), hitRoll)) return 0;
        return damage(attacker, defender, move, flatDamage, spreadRoll);
    }

    /**
     * Type guessed from a sprite's average colour, for packs that name no Type. Hue picks the type, dark or
     * washed-out colours pick Dark, Steel or Normal, and dark browns and purples pick Ground and Ghost.
     * An unknown colour (negative) is Normal.
     */
    public static String typeFromColor(int rgb)
    {
        if (rgb < 0) return DEFAULT_TYPE;
        float[] hsb = java.awt.Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, null);
        float hue = hsb[0] * 360f, sat = hsb[1], value = hsb[2];
        if (sat < 0.15f) return value < 0.25f ? "Dark" : value > 0.8f ? "Normal" : "Steel";
        if (value < 0.2f) return "Dark";
        if (hue >= 250 && hue < 310 && value < 0.4f) return "Ghost";
        if (hue >= 15 && hue < 45 && value < 0.6f) return "Ground";
        if (hue >= 345 || hue < 15) return "Fire";
        if (hue < 45) return "Fighting";
        if (hue < 70) return "Electric";
        if (hue < 100) return "Bug";
        if (hue < 165) return "Grass";
        if (hue < 200) return "Ice";
        if (hue < 250) return "Water";
        if (hue < 285) return "Psychic";
        if (hue < 310) return "Poison";
        return "Fairy";
    }
}
