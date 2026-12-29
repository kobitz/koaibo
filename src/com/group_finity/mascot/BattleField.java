package com.group_finity.mascot;

import java.util.List;

/**
 * The weather and terrain currently in effect, shared by every mascot. One of each at a time; setting a new
 * one replaces the old one of the same kind, and each expires after its own duration. Times are nanoseconds
 * from whatever clock the caller uses, so tests can inject their own.
 */
public final class BattleField
{
    public static final BattleField SHARED = new BattleField(null);
    private static final long SECOND = 1_000_000_000L;

    /** An active effect and when it ends. */
    public record Active(FieldBook.Field field, long endsAt) { }

    private final FieldBook fixedBook;
    private Active weather, terrain;

    /** A null book means the book loaded from {@link BattleData#field()}. */
    public BattleField(FieldBook book) { this.fixedBook = book; }

    private FieldBook book() { return fixedBook != null ? fixedBook : BattleData.field(); }

    /** Starts the effect with this key. False when the key is not a weather or terrain. */
    public boolean set(String key, long now) { return set(key, now, 100); }

    /** As {@link #set(String, long)} with the duration scaled by {@code durationPercent} (Damp Rock is 160). */
    public synchronized boolean set(String key, long now, int durationPercent)
    {
        FieldBook.Field field = book().get(key);
        if (field == null) return false;
        Active active = new Active(field, now + field.seconds() * SECOND * Math.max(1, durationPercent) / 100);
        if (field.weather()) weather = active; else terrain = active;
        return true;
    }

    public synchronized void clear() { weather = terrain = null; }

    public synchronized Active weather(long now) { if (weather != null && now >= weather.endsAt()) weather = null; return weather; }
    public synchronized Active terrain(long now) { if (terrain != null && now >= terrain.endsAt()) terrain = null; return terrain; }

    private List<FieldBook.Field> running(long now)
    {
        Active w = weather(now), t = terrain(now);
        if (w != null && t != null) return List.of(w.field(), t.field());
        if (w != null) return List.of(w.field());
        if (t != null) return List.of(t.field());
        return List.of();
    }

    public boolean idle(long now) { return running(now).isEmpty(); }

    /** Damage scale for a move of this type, 1 when nothing applies. */
    public double damageScale(String moveType, long now)
    {
        double scale = 1;
        for (FieldBook.Field f : running(now))
        {
            Integer percent = f.boost().get(BattleMath.normalizeType(moveType));
            if (percent != null) scale *= percent / 100.0;
        }
        return scale;
    }

    /** Defense scale for a mascot with these types. */
    public double defenseScale(String type, String secondary, long now)
    {
        double scale = 1;
        for (FieldBook.Field f : running(now))
            for (var entry : f.defend().entrySet())
                if (entry.getKey().equalsIgnoreCase(type) || entry.getKey().equalsIgnoreCase(secondary)) scale *= entry.getValue() / 100.0;
        return scale;
    }

    /** Percent of max HP lost per tick-of-3-seconds by a mascot of these types. */
    public int chipPercent(String type, String secondary, long now)
    {
        int total = 0;
        for (FieldBook.Field f : running(now))
        {
            FieldBook.Chip chip = f.chip();
            if (chip == null) continue;
            boolean exempt = chip.exempt().stream().anyMatch(t -> t.equalsIgnoreCase(type) || t.equalsIgnoreCase(secondary));
            if (!exempt) total += chip.percent();
        }
        return total;
    }

    public int healPercent(long now)
    {
        int total = 0;
        for (FieldBook.Field f : running(now)) total += f.heal();
        return total;
    }

    /** Whether a new status of this kind is stopped. */
    public boolean blocks(String status, long now)
    {
        for (FieldBook.Field f : running(now))
            if (f.block().contains("all") || f.block().contains(status)) return true;
        return false;
    }

    /** Keys of the weather and terrain running now, for example {@code [rain, electricterrain]}. */
    public java.util.List<String> keys(long now)
    {
        Active w = weather(now), t = terrain(now);
        if (w == null) return t == null ? List.of() : List.of(t.field().key());
        return t == null ? List.of(w.field().key()) : List.of(w.field().key(), t.field().key());
    }

    /** Chip damage like {@link #chipPercent(String, String, long)}, skipping fields the holder is immune to. */
    public int chipPercent(String type, String secondary, long now, java.util.function.Predicate<String> immuneTo)
    {
        int total = 0;
        for (FieldBook.Field f : running(now))
        {
            FieldBook.Chip chip = f.chip();
            if (chip == null || immuneTo.test(f.key())) continue;
            boolean exempt = chip.exempt().stream().anyMatch(t -> t.equalsIgnoreCase(type) || t.equalsIgnoreCase(secondary));
            if (!exempt) total += chip.percent();
        }
        return total;
    }

    /** True when the weather or terrain with this key is running. */
    public boolean active(String key, long now) { return keys(now).contains(key); }

    /**
     * The move as it behaves right now: {@code fpower}, {@code facc}, {@code weatherball} and {@code terrainpulse} rules applied.
     * Returns the same move when nothing applies. Call once per use, since Weather Ball's doubling is not idempotent.
     */
    public BattleMath.Move adjust(BattleMath.Move move, long now)
    {
        if (move.flat() || move.status() || move.effects().stream().noneMatch(MoveEffect::isFieldRule)) return move;
        int power = move.power(), accuracy = move.accuracy();
        String type = move.type();
        for (MoveEffect rule : move.effects())
        {
            if (!rule.isFieldRule()) continue;
            if (rule.kind().equals("weatherball") || rule.kind().equals("terrainpulse"))
            {
                Active slot = rule.kind().equals("weatherball") ? weather(now) : terrain(now);
                if (slot != null && !slot.field().ball().isEmpty()) { type = slot.field().ball(); power = Math.min(250, power * 2); }
            }
            else if (active(rule.fieldKey(), now))
            {
                if (rule.kind().startsWith("fpower")) power = Math.max(1, Math.min(250, power * (100 + rule.delta()) / 100));
                else if (rule.kind().startsWith("facc")) accuracy = rule.delta();
            }
        }
        if (power == move.power() && accuracy == move.accuracy() && type.equals(move.type())) return move;
        return new BattleMath.Move(power, type, accuracy, move.special(), move.effects(), move.status(), move.knockback());
    }

    /** Heal percent for a move's {@code heal} effect, replaced by an {@code fheal} rule when its field is running. */
    public int healFor(java.util.List<MoveEffect> effects, int base, long now)
    {
        int percent = base;
        for (MoveEffect rule : effects)
            if (rule.kind().startsWith("fheal") && rule.isFieldRule() && active(rule.fieldKey(), now)) percent = rule.delta();
        return percent;
    }
}
