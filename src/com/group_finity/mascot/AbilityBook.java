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
 * What abilities do. Read from {@code img/moves/conf/abilities.txt}, one line per ability:
 * {@code Static | contact: paralysis:30 | text: ...}. See the header of that file for every key.
 * An ability with no effect listed can still be chosen and shown.
 */
public final class AbilityBook
{
    public static final AbilityBook EMPTY = new AbilityBook(Map.of());

    /** Repeating self effect, for example Speed Boost: every {@code seconds} apply {@code effect} to the holder. */
    public record Every(int seconds, MoveEffect effect) { }

    public record Ability(String name, Set<String> immune, Map<String, Integer> absorb, boolean preventsRecoil, boolean maxHits, String text,
                          List<MoveEffect> contact, List<MoveEffect> hit, Map<String, MoveEffect> absorbStat, Set<String> absorbBoost,
                          Map<String, Double> resist, Set<String> statusImmune, Every every, boolean sturdy,
                          int technicianMax, int technicianPercent, double stab, int attackPercent, int gutsPercent, FieldRules field,
                          Map<String, String> extra) { }

    /** One power rule: scale the holder's damage by {@code percent} in a field, for these types ({@code special} = special moves only). */
    public record FieldPower(int percent, Set<String> types, boolean special) { }

    /**
     * What an ability does with weather and terrain. {@code set} is the field key it brings (re-applied every {@code setSeconds}
     * while that slot is empty); the maps are keyed by field key.
     */
    public record FieldRules(String set, int setSeconds, Map<String, Integer> speed, Map<String, Integer> heal, Set<String> immune,
                             Map<String, FieldPower> power, Set<String> cure, Map<String, Integer> evasion)
    {
        static final FieldRules NONE = new FieldRules("", 60, Map.of(), Map.of(), Set.of(), Map.of(), Set.of(), Map.of());
    }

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
            List<MoveEffect> contact = new ArrayList<>(), hit = new ArrayList<>();
            Map<String, MoveEffect> absorbStat = new HashMap<>();
            Set<String> absorbBoost = new HashSet<>(), statusImmune = new HashSet<>();
            Map<String, Double> resist = new HashMap<>();
            Every every = null;
            boolean sturdy = false;
            int techMax = 0, techPercent = 100, attackPercent = 100, gutsPercent = 100, setSeconds = 60;
            String fieldSet = "";
            Map<String, Integer> fieldSpeed = new HashMap<>(), fieldHeal = new HashMap<>(), fieldEvasion = new HashMap<>();
            Map<String, FieldPower> fieldPower = new HashMap<>();
            Set<String> fieldImmune = new HashSet<>(), fieldCure = new HashSet<>();
            double stab = BattleMath.STAB;
            Map<String, String> extra = new HashMap<>();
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
                    case "contact" -> contact.addAll(MoveEffect.parse(value));
                    case "hit" -> hit.addAll(MoveEffect.parse(value));
                    case "absorb-stat" ->
                    {
                        String[] pair = value.split("\\s+");
                        var effects = pair.length == 2 ? MoveEffect.parse(pair[1]) : List.<MoveEffect>of();
                        if (effects.size() == 1 && effects.get(0).isStat()) absorbStat.put(TypeChart.key(pair[0]), effects.get(0));
                    }
                    case "absorb-boost" -> { for (String type : value.split("\\s+")) if (!type.isEmpty()) absorbBoost.add(TypeChart.key(type)); }
                    case "halve" -> { for (String type : value.split("\\s+")) if (!type.isEmpty()) resist.put(TypeChart.key(type), 0.5); }
                    case "status-immune" -> { for (String kind : value.split("\\s+")) if (!kind.isEmpty()) statusImmune.add(kind.toLowerCase(Locale.ROOT)); }
                    case "every" ->
                    {
                        String[] pair = value.split("\\s+");
                        var effects = pair.length == 2 && pair[0].matches("\\d{1,3}") ? MoveEffect.parse(pair[1]) : List.<MoveEffect>of();
                        if (effects.size() == 1 && Integer.parseInt(pair[0]) > 0) every = new Every(Integer.parseInt(pair[0]), effects.get(0));
                    }
                    case "sturdy" -> sturdy = value.equalsIgnoreCase("yes");
                    case "technician" ->
                    {
                        String[] pair = value.split("\\s+");
                        if (pair.length == 2 && pair[0].matches("\\d{1,3}")) { techMax = Integer.parseInt(pair[0]); techPercent = percentOver(pair[1], 100); }
                    }
                    case "stab" -> { try { stab = Math.max(1, Math.min(3, Double.parseDouble(value))); } catch (NumberFormatException ignored) { } }
                    case "attack" -> attackPercent = percentOver(value, 100);
                    case "guts" -> gutsPercent = percentOver(value, 100);
                    case "field-set" ->
                    {
                        String[] pair = value.split("\\s+");
                        fieldSet = FieldBook.keyOf(pair[0]);
                        if (pair.length > 1 && pair[1].matches("\\d{1,3}")) setSeconds = Math.max(5, Integer.parseInt(pair[1]));
                    }
                    case "field-speed" -> pairs(value, fieldSpeed);
                    case "field-heal" -> pairs(value, fieldHeal);
                    case "field-evasion" -> pairs(value, fieldEvasion);
                    case "field-immune" -> { for (String key : value.split("[ ,]+")) if (!key.isEmpty()) fieldImmune.add(FieldBook.keyOf(key)); }
                    case "field-cure" -> { for (String key : value.split("[ ,]+")) if (!key.isEmpty()) fieldCure.add(FieldBook.keyOf(key)); }
                    case "field-power" ->
                    {
                        for (String rule : value.split(","))
                        {
                            String[] words = rule.strip().split("\\s+");
                            if (words.length < 2) continue;
                            boolean special = false;
                            Set<String> types = new HashSet<>();
                            for (int w = 2; w < words.length; w++)
                                if (words[w].equalsIgnoreCase("special")) special = true; else types.add(TypeChart.key(words[w]));
                            fieldPower.put(FieldBook.keyOf(words[0]), new FieldPower(percentOver(words[1], 100), Set.copyOf(types), special));
                        }
                    }
                    default -> extra.put(label, value);
                }
            }
            found.put(name.toLowerCase(Locale.ROOT), new Ability(name, Set.copyOf(immune), Map.copyOf(absorb), preventsRecoil, maxHits, description,
                List.copyOf(contact), List.copyOf(hit), Map.copyOf(absorbStat), Set.copyOf(absorbBoost), Map.copyOf(resist), Set.copyOf(statusImmune),
                every, sturdy, techMax, techPercent, stab, attackPercent, gutsPercent,
                new FieldRules(fieldSet, setSeconds, Map.copyOf(fieldSpeed), Map.copyOf(fieldHeal), Set.copyOf(fieldImmune), Map.copyOf(fieldPower),
                    Set.copyOf(fieldCure), Map.copyOf(fieldEvasion)), Map.copyOf(extra)));
        }
        return new AbilityBook(found);
    }

    /** Pairs like {@code rain 200%, sun 150%} into field key to percent. */
    private static void pairs(String value, Map<String, Integer> into)
    {
        for (String pair : value.split(","))
        {
            String[] words = pair.strip().split("\\s+");
            if (words.length == 2) into.put(FieldBook.keyOf(words[0]), percentOver(words[1], 100));
        }
    }

    /** A percent like {@code 150%} between 1 and 500, or the fallback. */
    private static int percentOver(String text, int fallback)
    {
        try { return Math.max(1, Math.min(500, Integer.parseInt(text.replace("%", "").strip()))); }
        catch (NumberFormatException bad) { return fallback; }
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
        return ability.immune().contains(type) || ability.absorb().containsKey(type)
            || ability.absorbStat().containsKey(type) || ability.absorbBoost().contains(type);
    }

    /** Percent of maximum HP healed when this move type lands, or 0. */
    public int absorbPercent(String name, String moveType)
    {
        var ability = find(name);
        return ability == null ? 0 : ability.absorb().getOrDefault(TypeChart.key(BattleMath.normalizeType(moveType)), 0);
    }

    /** Stat change the holder gets when a move of this type is absorbed (Lightning Rod), or null. */
    public MoveEffect absorbStat(String name, String moveType)
    {
        var ability = find(name);
        return ability == null ? null : ability.absorbStat().get(TypeChart.key(BattleMath.normalizeType(moveType)));
    }

    /** Whether absorbing a move of this type powers up the holder's own moves of that type (Flash Fire). */
    public boolean absorbBoosts(String name, String moveType)
    {
        var ability = find(name);
        return ability != null && ability.absorbBoost().contains(TypeChart.key(BattleMath.normalizeType(moveType)));
    }

    /** 0.5 for a type the ability halves (Thick Fat), otherwise 1. */
    public double resist(String name, String moveType)
    {
        var ability = find(name);
        return ability == null ? 1 : ability.resist().getOrDefault(TypeChart.key(BattleMath.normalizeType(moveType)), 1.0);
    }

    public boolean statusImmune(String name, String kind)
    {
        var ability = find(name);
        return ability != null && ability.statusImmune().contains(kind);
    }

    /** Same-type bonus the holder gets on its own moves, 1.5 unless the ability changes it (Adaptability). */
    public double stab(String name)
    {
        var ability = find(name);
        return ability == null ? BattleMath.STAB : ability.stab();
    }

    /** Power after Technician: weak moves get stronger. */
    public int adjustedPower(String name, int power)
    {
        var ability = find(name);
        return ability == null || ability.technicianMax() <= 0 || power > ability.technicianMax() ? power : power * ability.technicianPercent() / 100;
    }

    /** Percent of its Attack the holder keeps (Huge Power doubles it), 100 for most. */
    public int attackPercent(String name)
    {
        var ability = find(name);
        return ability == null ? 100 : ability.attackPercent();
    }

    /** Percent Attack boost while the holder has a status (Guts), 100 for most. */
    public int gutsPercent(String name)
    {
        var ability = find(name);
        return ability == null ? 100 : ability.gutsPercent();
    }

    public boolean sturdy(String name)
    {
        var ability = find(name);
        return ability != null && ability.sturdy();
    }

    public Every every(String name)
    {
        var ability = find(name);
        return ability == null ? null : ability.every();
    }

    /** Effects that trigger on the attacker when a move lands on the holder; contact ones only for contact moves. */
    public List<MoveEffect> onHit(String name, boolean contact)
    {
        var ability = find(name);
        if (ability == null) return List.of();
        List<MoveEffect> effects = new ArrayList<>(ability.hit());
        if (contact) effects.addAll(ability.contact());
        return effects;
    }

    private FieldRules rules(String name)
    {
        var ability = find(name);
        return ability == null ? FieldRules.NONE : ability.field();
    }

    /** The field this ability brings (a key like {@code rain}) or empty, and how often it comes back. */
    public String fieldSet(String name) { return rules(name).set(); }
    public int fieldSetSeconds(String name) { return rules(name).setSeconds(); }

    /** Movement scale from the fields in {@code active}. */
    public double fieldSpeed(String name, java.util.Collection<String> active)
    {
        double scale = 1;
        for (String key : active) scale *= rules(name).speed().getOrDefault(key, 100) / 100.0;
        return scale;
    }

    /** Percent of max HP healed per 6 s while these fields run. */
    public int fieldHeal(String name, java.util.Collection<String> active)
    {
        int total = 0;
        for (String key : active) total += rules(name).heal().getOrDefault(key, 0);
        return total;
    }

    public boolean fieldImmune(String name, String key) { return rules(name).immune().contains(key); }
    public boolean fieldCures(String name, java.util.Collection<String> active) { return active.stream().anyMatch(rules(name).cure()::contains); }

    /** Scale on incoming accuracy (Sand Veil, Snow Cloak). */
    public double fieldEvasion(String name, java.util.Collection<String> active)
    {
        double scale = 1;
        for (String key : active) scale *= rules(name).evasion().getOrDefault(key, 100) / 100.0;
        return scale;
    }

    /** Scale on the holder's damage with a move of this kind. */
    public double fieldPower(String name, java.util.Collection<String> active, String moveType, boolean special)
    {
        double scale = 1;
        for (String key : active)
        {
            FieldPower rule = rules(name).power().get(key);
            if (rule == null || (rule.special() && !special)) continue;
            if (!rule.types().isEmpty() && !rule.types().contains(TypeChart.key(BattleMath.normalizeType(moveType)))) continue;
            scale *= rule.percent() / 100.0;
        }
        return scale;
    }

    // ---- Keys read straight from the line: see the header of abilities.txt ----

    private String extra(String name, String key)
    {
        var ability = find(name);
        return ability == null ? null : ability.extra().get(key);
    }

    /** The percent in {@code <word> <pct>%} pairs such as {@code Fire 150%} or {@code physical 150%}, for a word (or {@code *}); 100 when absent. */
    private int pairPercent(String name, String key, String word)
    {
        String value = extra(name, key);
        if (value == null) return 100;
        for (String pair : value.split(","))
        {
            String[] words = pair.strip().split("\\s+");
            if (words.length == 2 && (words[0].equals("*") || words[0].equalsIgnoreCase(word)))
                return percentOver(words[1], 100);
        }
        return 100;
    }

    private int plainPercent(String name, String key)
    {
        String value = extra(name, key);
        return value == null ? 100 : percentOver(value, 100);
    }

    private boolean flag(String name, String key)
    {
        String value = extra(name, key);
        return value != null && value.equalsIgnoreCase("yes");
    }

    /** Scale on the holder's damage for a move of this type, optionally only at low HP (Blaze) or always (Dark Aura). */
    public double typeBoost(String name, String moveType, boolean lowHp)
    {
        String type = BattleMath.normalizeType(moveType);
        double scale = pairPercent(name, "boost", type) / 100.0;
        if (lowHp) scale *= pairPercent(name, "low-hp", type) / 100.0;
        return scale;
    }

    /** Scale on the holder's physical or special damage (Hustle, Gorilla Tactics). */
    public double categoryPower(String name, boolean special) { return pairPercent(name, "power", special ? "special" : "physical") / 100.0; }
    public double contactPower(String name) { return plainPercent(name, "contact-power") / 100.0; }
    public double recoilPower(String name) { return plainPercent(name, "recoil-power") / 100.0; }
    public boolean tintedLens(String name) { return flag(name, "tinted"); }
    public boolean wonderGuard(String name) { return flag(name, "wonder"); }
    /** Scale on damage taken from a physical or special move (Fur Coat), or a super effective one ({@code super}). */
    public double incoming(String name, boolean special, boolean superEffective)
    {
        return pairPercent(name, "incoming", special ? "special" : "physical") / 100.0
            * (superEffective ? pairPercent(name, "incoming", "super") / 100.0 : 1);
    }
    public double fullHpIncoming(String name) { return plainPercent(name, "full-hp-incoming") / 100.0; }
    /** Scale on the holder's accuracy with a physical or special move (Compound Eyes 130%, Hustle). */
    public double accuracy(String name, boolean special) { return pairPercent(name, "accuracy", special ? "special" : "physical") / 100.0; }
    public boolean neverMisses(String name) { return flag(name, "no-miss"); }
    /** Percent Defense while the holder has a status (Marvel Scale). */
    public int statusDefense(String name) { return plainPercent(name, "status-defense"); }
    public boolean noIndirectDamage(String name) { return flag(name, "indirect-immune"); }
    /** Percent of max HP healed in place of poison damage (Poison Heal), 0 for most. */
    public int poisonHeal(String name) { String v = extra(name, "poison-heal"); return v == null ? 0 : percentOver(v, 0); }
    public int contactDamage(String name) { String v = extra(name, "contact-damage"); return v == null ? 0 : percentOver(v, 0); }
    public boolean shieldDust(String name) { return flag(name, "shield-dust"); }
    /** Scale on the chance of a move's own effects (Serene Grace doubles them). */
    public double effectChance(String name) { return plainPercent(name, "effect-chance") / 100.0; }
    /** Stage multiplier: -1 flips every change (Contrary), 2 doubles it (Simple), 1 for most. */
    public int stageScale(String name) { String v = extra(name, "stages"); try { return v == null ? 1 : Integer.parseInt(v.strip()); } catch (NumberFormatException e) { return 1; } }
    /** Whether other mascots cannot lower this stat on the holder (Hyper Cutter: atk, Clear Body: all). */
    public boolean dropImmune(String name, String stat)
    {
        String v = extra(name, "drop-immune");
        if (v == null) return false;
        for (String word : v.split("[ ,]+")) if (word.equalsIgnoreCase("all") || word.equalsIgnoreCase(stat)) return true;
        return false;
    }
    /** Effects the holder gets when another mascot lowers one of its stats (Defiant), and when its move knocks a target out (Moxie). */
    public List<MoveEffect> onDrop(String name) { String v = extra(name, "on-drop"); return v == null ? List.of() : MoveEffect.parse(v); }
    public List<MoveEffect> onKo(String name) { String v = extra(name, "on-ko"); return v == null ? List.of() : MoveEffect.parse(v); }

    /** The move with its type changed by the ability (Pixilate: Normal becomes Fairy, 120% power), or the move itself. */
    public BattleMath.Move convert(String name, BattleMath.Move move)
    {
        String v = extra(name, "convert");
        if (v == null || move.flat()) return move;
        String[] words = v.strip().split("\\s+");
        if (words.length != 3 || !(words[0].equals("*") || words[0].equalsIgnoreCase(move.type())) || words[1].equalsIgnoreCase(move.type())) return move;
        return new BattleMath.Move(move.power() * percentOver(words[2], 100) / 100, words[1], move.accuracy(), move.special(), move.effects(), move.status(), move.knockback());
    }
}
