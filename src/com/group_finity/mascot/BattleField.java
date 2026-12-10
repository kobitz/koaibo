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
    public synchronized boolean set(String key, long now)
    {
        FieldBook.Field field = book().get(key);
        if (field == null) return false;
        Active active = new Active(field, now + field.seconds() * SECOND);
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
}
