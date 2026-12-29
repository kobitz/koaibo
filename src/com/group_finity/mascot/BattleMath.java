package com.group_finity.mascot;

/**
 * Pokemon-style damage maths. Pure functions so every rule is testable without a running mascot.
 * Level is fixed at 50. Type names are free text from pack XML, and a type outside the chart is neutral.
 */
public final class BattleMath
{
    public static final int DEFAULT_STAT = 50;
    public static final int DEFAULT_SPEED = 100;
    /** Hit points of a mascot whose pack, profile and roster entry give none. */
    public static final int DEFAULT_HP = 1;
    public static final String DEFAULT_TYPE = "Normal";
    public static final double STAB = 1.5;
    static final double MIN_ROLL = 0.85;

    public record Stats(int attack, int defense, String type, int specialAttack, int specialDefense, int speed, String secondaryType, String ability, String item)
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
            item = item == null ? "" : item.trim();
        }

        public Stats(int attack, int defense, String type, int specialAttack, int specialDefense, int speed, String secondaryType, String ability)
        {
            this(attack, defense, type, specialAttack, specialDefense, speed, secondaryType, ability, "");
        }

        public Stats(int attack, int defense, String type)
        {
            this(attack, defense, type, attack, defense, DEFAULT_SPEED, "", "");
        }

        /** These stats with Build-window points added to Attack, Defense, Special Attack, Special Defense and Speed (HP is the health maximum). */
        Stats withPoints(int plusAttack, int plusDefense, int plusSpecialAttack, int plusSpecialDefense, int plusSpeed)
        {
            return new Stats(attack + plusAttack, defense + plusDefense, type, specialAttack + plusSpecialAttack,
                specialDefense + plusSpecialDefense, speed + plusSpeed, secondaryType, ability, item);
        }

        Stats withAbility(String selected)
        {
            return new Stats(attack, defense, type, specialAttack, specialDefense, speed, secondaryType, selected, item);
        }

        /** These stats holding {@code held}, with the item's stat scaling applied. */
        Stats holding(String held, java.util.Map<String, Integer> scale)
        {
            int at = attack, df = defense, sa = specialAttack, sd = specialDefense;
            for (var entry : scale.entrySet())
                switch (entry.getKey())
                {
                    case "atk" -> at = at * entry.getValue() / 100;
                    case "def" -> df = df * entry.getValue() / 100;
                    case "spatk" -> sa = sa * entry.getValue() / 100;
                    case "spdef" -> sd = sd * entry.getValue() / 100;
                    default -> { }
                }
            return new Stats(at, df, type, sa, sd, speed, secondaryType, ability, held);
        }

        public static final Stats DEFAULT = new Stats(DEFAULT_STAT, DEFAULT_STAT, DEFAULT_TYPE);
    }

    /**
     * One attack. Power 0 means a flat hit that ignores stats and types, unless it is a status move, which
     * does no damage and only applies its effects. Accuracy is a percentage.
     */
    public record Move(int power, String type, int accuracy, boolean special, java.util.List<MoveEffect> effects,
                       boolean status, Knockback.Profile knockback)
    {
        public Move
        {
            power = Math.max(0, Math.min(250, power));
            if (knockback == null) knockback = Knockback.Profile.forMove(power, status);
            type = normalizeType(type);
            accuracy = Math.max(0, Math.min(100, accuracy));
            effects = effects == null ? java.util.List.of() : java.util.List.copyOf(effects);
        }

        public Move(int power, String type, int accuracy, boolean special, java.util.List<MoveEffect> effects, boolean status) {
            this(power, type, accuracy, special, effects, status, null);
        }

        public Move withKnockback(Knockback.Profile profile) {
            return new Move(power, type, accuracy, special, effects, status, profile);
        }

        public Move(int power, String type, int accuracy, boolean special)
        {
            this(power, type, accuracy, special, java.util.List.of(), false);
        }

        public Move(int power, String type, int accuracy) { this(power, type, accuracy, false); }

        public boolean flat() { return power == 0 && !status; }

        public boolean makesContact() { return effects.stream().anyMatch(MoveEffect::isContact); }
    }

    static int hitCount(Move move, String ability, double roll)
    {
        for (MoveEffect effect : move.effects())
        {
            if (effect.kind().equals("hits")) return effect.delta();
            if (effect.kind().equals("multihit"))
                return BattleData.abilities().maximizesHits(ability) ? 5
                    : roll < .35 ? 2 : roll < .70 ? 3 : roll < .85 ? 4 : 5;
        }
        return 1;
    }

    static int recoilDamage(Move move, String ability, int damageDealt)
    {
        if (damageDealt <= 0) return 0;
        for (MoveEffect effect : move.effects())
            if (effect.kind().equals("recoil"))
                return BattleData.abilities().preventsRecoil(ability) ? 0
                    : Math.max(1, (int) Math.round((double) damageDealt / effect.delta()));
        return 0;
    }

    private BattleMath() { }

    public static int clampStat(int stat)
    {
        return Math.max(1, Math.min(9999, stat));
    }

    public static String normalizeType(String type)
    {
        return type == null || type.isBlank() ? DEFAULT_TYPE : type.trim();
    }

    /** 0 for immune, 0.5 resisted, 2 super effective, otherwise 1. The chart is img/moves/conf/types.txt. */
    public static double effectiveness(String attackType, String defenseType)
    {
        return BattleData.chart().effectiveness(attackType, defenseType);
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
        if (abilityBlocks(defender, move)) return 0;
        double effect = effectiveness(move.type(), defender.type());
        if (!defender.secondaryType().isEmpty()) effect *= effectiveness(move.type(), defender.secondaryType());
        if (effect == 0) return 0;
        effect *= BattleData.abilities().resist(defender.ability(), move.type());
        // Level 50: floor(2 * 50 / 5 + 2) = 22.
        int attack = move.special() ? attacker.specialAttack() : attacker.attack();
        long now = System.nanoTime();
        int defense = (int) Math.max(1, Math.round((move.special() ? defender.specialDefense() : defender.defense())
            * BattleField.SHARED.defenseScale(defender.type(), defender.secondaryType(), now)));
        int power = BattleData.abilities().adjustedPower(attacker.ability(), move.power());
        int base = 22 * power * attack / defense / 50 + 2;
        double itemScale = BattleData.items().damageScale(attacker.item(), move.type(), move.special(), effect > 1);
        double stab = (move.type().equalsIgnoreCase(attacker.type()) || move.type().equalsIgnoreCase(attacker.secondaryType()))
            ? BattleData.abilities().stab(attacker.ability()) : 1;
        double spread = MIN_ROLL + (1 - MIN_ROLL) * Math.max(0, Math.min(1, roll));
        return Math.max(1, (int) Math.floor(base * stab * effect * spread * itemScale * BattleField.SHARED.damageScale(move.type(), now)
            * BattleData.abilities().fieldPower(attacker.ability(), BattleField.SHARED.keys(now), move.type(), move.special())));
    }

    /**
     * Ability scales that need more than the stats: the holder's HP (Blaze at a third), full HP (Multiscale) and how the
     * move fares against the defender's types (Solid Rock, Tinted Lens, Wonder Guard). 0 means the move does nothing.
     */
    static double abilityScale(Stats attacker, Stats defender, Move move, double attackerHp, double defenderHp)
    {
        if (move.flat()) return 1;
        var book = BattleData.abilities();
        double effect = effectiveness(move.type(), defender.type());
        if (!defender.secondaryType().isEmpty()) effect *= effectiveness(move.type(), defender.secondaryType());
        if (book.wonderGuard(defender.ability()) && effect <= 1) return 0;
        double scale = book.typeBoost(attacker.ability(), move.type(), attackerHp <= 1.0 / 3)
            * book.categoryPower(attacker.ability(), move.special())
            * book.incoming(defender.ability(), move.special(), effect > 1);
        if (move.makesContact()) scale *= book.contactPower(attacker.ability());
        if (move.effects().stream().anyMatch(e -> e.kind().equals("recoil"))) scale *= book.recoilPower(attacker.ability());
        if (effect < 1 && book.tintedLens(attacker.ability())) scale *= 2;
        if (defenderHp >= 1) scale *= book.fullHpIncoming(defender.ability());
        return scale;
    }

    /** Whether the defender's ability stops this move from doing damage. */
    static boolean abilityBlocks(Stats defender, Move move)
    {
        return !move.flat() && BattleData.abilities().blocks(defender.ability(), move.type());
    }

    /** Percent of maximum HP the defender heals from this move through its ability, or 0. */
    static int absorbPercent(Stats defender, Move move)
    {
        return move.flat() ? 0 : BattleData.abilities().absorbPercent(defender.ability(), move.type());
    }

    static boolean absorbs(Stats defender, Move move)
    {
        return absorbPercent(defender, move) > 0;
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
