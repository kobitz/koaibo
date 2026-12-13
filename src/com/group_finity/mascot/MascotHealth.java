package com.group_finity.mascot;

/** Damage belongs to an instance. Its maximum comes from the current image set. */
final class MascotHealth
{
    record Snapshot(int maximum, int damage)
    {
        int remaining() { return Math.max(0, maximum - damage); }
    }

    private int maximum, damage;

    MascotHealth(int maximum, String savedDamage)
    {
        this.maximum = maximum;
        restoreDamage(savedDamage);
    }

    synchronized void restoreDamage(String savedDamage)
    {
        if (savedDamage == null) return;
        try
        {
            // A saved entry represents a live mascot. Pack edits may have lowered its maximum.
            damage = Math.max(0, Math.min(maximum - 1, Integer.parseInt(savedDamage)));
        }
        catch (NumberFormatException ignored) { }
    }

    synchronized boolean hit()
    {
        return hit(1);
    }

    /** Takes the damage, never past the maximum, and reports whether the mascot is now at zero. */
    synchronized boolean hit(int amount)
    {
        damage = (int) Math.min((long) maximum, (long) damage + Math.max(1, amount));
        return damage >= maximum;
    }

    /** Heals this percent of maximum HP, at least one point, never past full. */
    synchronized void heal(int percent)
    {
        if (damage < maximum) damage = Math.max(0, damage - Math.max(1, maximum * Math.max(0, Math.min(100, percent)) / 100));
    }

    /** Heals this many points, never past full. */
    synchronized void healPoints(int points)
    {
        damage = Math.max(0, damage - Math.max(0, points));
    }

    synchronized boolean setMaximum(int maximum)
    {
        this.maximum = maximum;
        return damage >= maximum;
    }

    /** Changes the maximum without ever fainting the mascot: damage stays below it. */
    synchronized void setMaximumKeepingAlive(int maximum)
    {
        this.maximum = Math.max(1, maximum);
        damage = Math.min(damage, this.maximum - 1);
    }

    synchronized void restoreFull() { damage = 0; }

    synchronized Snapshot snapshot() { return new Snapshot(maximum, damage); }
}
