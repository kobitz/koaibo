package com.group_finity.mascot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleSupplier;

/**
 * Status conditions and stat stages of one mascot. Pure state with the clock passed in, so every rule is
 * testable. One major status at a time (burn, paralysis, poison, freeze) plus the short confusion and flinch,
 * and six stat stages from -6 to +6.
 */
final class BattleStatus
{
    enum Major { NONE, BURN, PARALYSIS, POISON, FREEZE, SLEEP }

    enum Attempt { ACT, PARALYSED, FROZEN, ASLEEP, FLINCHED, CONFUSED }

    record Snapshot(Major major, boolean confused, boolean flinched, boolean protecting, List<Integer> stages)
    {
        boolean empty()
        {
            return major == Major.NONE && !confused && !flinched && !protecting && stages.stream().allMatch(s -> s == 0);
        }
    }

    static final long SECOND = 1_000_000_000L;
    static final long THAW_CHECK = SECOND;

    /** The numbers for a status, from {@code conf/status.txt}. */
    static StatusBook.Rule rule(String kind) { return BattleData.status().get(kind); }

    /** Power of the hit a confused mascot deals to itself. */
    static int confusionPower() { return rule("confusion").power(); }

    private StatusBook.Rule rule(Major major) { return rule(major.name()); }

    private Major major = Major.NONE;
    private long nextTick, nextThaw, wakeAt, protectedUntil, confusedUntil, flinchedUntil;
    private final java.util.Set<String> boostedTypes = new java.util.HashSet<>();
    private static final long STAGE_DURATION = 120 * SECOND;
    private final long[] stageUntil = new long[MoveEffect.STATS.size()];
    private final int[] stages = new int[MoveEffect.STATS.size()];

    synchronized Major major() { return major; }

    synchronized boolean confused(long now) { return confusedUntil > now; }

    synchronized boolean flinched(long now) { return flinchedUntil > now; }

    /** True while Protect shields the mascot: every move aimed at it fails. */
    synchronized boolean protecting(long now) { return protectedUntil > now; }

    /** Flash Fire: from now on this mascot's moves of the type do 50% more damage. */
    synchronized void boostType(String type) { boostedTypes.add(type.toLowerCase(Locale.ROOT)); }

    synchronized boolean boosts(String type) { return boostedTypes.contains(type.toLowerCase(Locale.ROOT)); }

    synchronized int stage(String kind) { return stages[MoveEffect.STATS.indexOf(kind)]; }

    /** Types that cannot catch a major status: Fire burn, Electric paralysis, Poison and Steel poison, Ice freeze. */
    static boolean immune(String kind, List<String> defenderTypes)
    {
        String blocked = switch (kind)
        {
            case "burn" -> "fire";
            case "paralysis" -> "electric";
            case "freeze" -> "ice";
            case "poison" -> "poison steel";
            default -> "";
        };
        for (String type : defenderTypes)
            if (!type.isBlank() && blocked.contains(type.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** Gives a status condition. False when it cannot take: already has a major status, or the type is immune. */
    synchronized boolean inflict(String kind, List<String> defenderTypes, long now)
    {
        switch (kind)
        {
            case "confusion":
                if (confusedUntil > now) return false;
                confusedUntil = now + rule("confusion").nanos();
                return true;
            case "protect":
                protectedUntil = now + rule("protect").nanos();
                return true;
            case "cure":
                major = Major.NONE;
                return true;
            case "flinch":
                flinchedUntil = now + rule("flinch").nanos();
                return true;
            case "burn", "paralysis", "poison", "freeze", "sleep":
                if (major != Major.NONE || immune(kind, defenderTypes)) return false;
                major = Major.valueOf(kind.toUpperCase(Locale.ROOT));
                nextTick = now + rule(kind).intervalNanos();
                nextThaw = now + THAW_CHECK;
                wakeAt = now + rule("sleep").nanos();
                return true;
            default:
                return false;
        }
    }

    /** What Baton Pass carries: stat stages and the time confusion has left. */
    record Baton(int[] stages, long[] stageUntil, long confusedFor) { boolean empty() { return confusedFor <= 0 && java.util.Arrays.stream(stages).allMatch(v -> v == 0); } }

    /** Removes stat stages and confusion from this mascot and returns them. */
    synchronized Baton takeBaton(long now)
    {
        expireStages(now);
        var baton = new Baton(stages.clone(), stageUntil.clone(), Math.max(0, confusedUntil - now));
        java.util.Arrays.fill(stages, 0);
        java.util.Arrays.fill(stageUntil, 0);
        confusedUntil = 0;
        return baton;
    }

    /** Adds a passed baton: stages add (kept within -6..+6) and confusion lasts as long as the longer of the two. */
    synchronized void receiveBaton(Baton baton, long now)
    {
        expireStages(now);
        for (int i = 0; i < stages.length; i++)
        {
            if (baton.stages()[i] == 0 || now - baton.stageUntil()[i] >= 0) continue;
            long until = stages[i] == 0 || stageUntil[i] - baton.stageUntil()[i] < 0
                ? baton.stageUntil()[i] : stageUntil[i];
            stages[i] = Math.max(-6, Math.min(6, stages[i] + baton.stages()[i]));
            stageUntil[i] = stages[i] == 0 ? 0 : until;
        }
        if (baton.confusedFor() > 0) confusedUntil = Math.max(confusedUntil, now + baton.confusedFor());
    }

    /** Moves a stage and returns the change that actually happened, 0 when it is already at the limit. */
    synchronized int changeStage(String kind, int delta, long now)
    {
        expireStages(now);
        int index = MoveEffect.STATS.indexOf(kind);
        if (index < 0) return 0;
        int next = Math.max(-6, Math.min(6, stages[index] + delta));
        int change = next - stages[index];
        stages[index] = next;
        if (change != 0) stageUntil[index] = next == 0 ? 0 : now + STAGE_DURATION;
        return change;
    }

    private void expireStages(long now)
    {
        for (int i = 0; i < stages.length; i++)
        {
            if (stages[i] != 0 && now - stageUntil[i] >= 0)
            {
                stages[i] = 0;
                stageUntil[i] = 0;
            }
        }
    }

    static double stageMultiplier(int stage)
    {
        return stage >= 0 ? (2 + stage) / 2.0 : 2.0 / (2 - stage);
    }

    static double accuracyMultiplier(int stage)
    {
        return stage >= 0 ? (3 + stage) / 3.0 : 3.0 / (3 - stage);
    }

    synchronized double accuracyMultiplier() { return accuracyMultiplier(stage("accuracy")); }

    /** How fast the mascot moves: its Speed stage (+2 is double, -2 half, +6 quadruple) halved by paralysis. */
    synchronized double speedMultiplier()
    {
        return stageMultiplier(stage("speed")) * statusScale("speed");
    }

    /** Battle stats with stages applied, burn halving Attack and paralysis halving Speed. */
    synchronized BattleMath.Stats apply(BattleMath.Stats base)
    {
        double attack = base.attack() * stageMultiplier(stage("atk")) * BattleData.abilities().attackPercent(base.ability()) / 100.0;
        int guts = BattleData.abilities().gutsPercent(base.ability());
        if (major != Major.NONE && guts > 100) attack = attack * guts / 100.0;
        else attack *= statusScale("atk");
        double speed = base.speed() * stageMultiplier(stage("speed")) * statusScale("speed");
        double defense = base.defense() * stageMultiplier(stage("def")) * statusScale("def");
        if (major != Major.NONE) defense = defense * BattleData.abilities().statusDefense(base.ability()) / 100.0;
        return new BattleMath.Stats((int) Math.max(1, attack), (int) Math.max(1, defense),
            base.type(), (int) Math.max(1, base.specialAttack() * stageMultiplier(stage("spatk")) * statusScale("spatk")),
            (int) Math.max(1, base.specialDefense() * stageMultiplier(stage("spdef")) * statusScale("spdef")), (int) Math.max(1, speed),
            base.secondaryType(), base.ability(), base.item());
    }

    /** The current major status's scale for a stat (burn halves atk, paralysis halves speed by default), as a fraction. */
    private double statusScale(String stat)
    {
        return major == Major.NONE ? 1 : rule(major).statPercent(stat) / 100.0;
    }

    /** Whether the mascot can use a move now. A flinch is used up by the attempt. */
    synchronized Attempt attempt(long now, DoubleSupplier random)
    {
        if (major == Major.FREEZE) return Attempt.FROZEN;
        if (major == Major.SLEEP) return now >= wakeAt ? wake() : Attempt.ASLEEP;
        if (flinchedUntil > now)
        {
            flinchedUntil = 0;
            return Attempt.FLINCHED;
        }
        if (major != Major.NONE && rule(major).fail() > 0 && random.getAsDouble() * 100 < rule(major).fail()) return Attempt.PARALYSED;
        if (confusedUntil > now && random.getAsDouble() * 100 < rule("confusion").selfHit()) return Attempt.CONFUSED;
        return Attempt.ACT;
    }

    /** True while a sleep is still running. */
    synchronized boolean asleep(long now) { return major == Major.SLEEP && now < wakeAt; }

    private Attempt wake()
    {
        major = Major.NONE;
        return Attempt.ACT;
    }

    /** Percent of maximum HP lost to burn or poison since the last call, and the thaw check for freeze. */
    synchronized int tick(long now, DoubleSupplier random)
    {
        expireStages(now);
        if (major == Major.NONE) return 0;
        if (major == Major.SLEEP)
        {
            if (now >= wakeAt) major = Major.NONE;
            return 0;
        }
        if (major == Major.FREEZE)
        {
            if (now >= nextThaw)
            {
                nextThaw = now + THAW_CHECK;
                if (random.getAsDouble() * 100 < rule(major).thaw()) major = Major.NONE;
            }
            return 0;
        }
        if (now < nextTick || rule(major).damage() <= 0) return 0;
        nextTick = now + rule(major).intervalNanos();
        return rule(major).damage();
    }

    /** A Fire hit melts ice. True when something thawed. */
    synchronized boolean thaw()
    {
        if (major != Major.FREEZE) return false;
        major = Major.NONE;
        return true;
    }

    synchronized void clear()
    {
        major = Major.NONE;
        confusedUntil = flinchedUntil = protectedUntil = 0;
        java.util.Arrays.fill(stages, 0);
        java.util.Arrays.fill(stageUntil, 0);
        boostedTypes.clear();
    }

    /**
     * The status and stat stages as text for a saved mascot: {@code MAJOR|sleepLeftNanos|confusionLeftNanos|stages|boostedTypes|stageTimesLeftNanos}.
     * Times are what is left, not clock readings, so they survive a restart or a stay in a ball.
     */
    synchronized String export(long now)
    {
        expireStages(now);
        var times = new java.util.StringJoiner(",");
        for (int i = 0; i < stages.length; i++) times.add(Long.toString(stages[i] == 0 ? 0 : stageUntil[i] - now));
        var stageText = new StringBuilder();
        for (int stage : stages) stageText.append(stageText.length() == 0 ? "" : ",").append(stage);
        return major.name() + "|" + Math.max(0, wakeAt - now) + "|" + Math.max(0, confusedUntil - now) + "|" + stageText + "|" + String.join(",", boostedTypes) + "|" + times;
    }

    /** Puts back what {@link #export} wrote; unreadable text leaves the status clear. */
    synchronized void restore(String text, long now)
    {
        clear();
        if (text == null) return;
        String[] part = text.split("\\|", -1);
        if (part.length < 4) return;
        try
        {
            Major saved = Major.valueOf(part[0]);
            if (saved != Major.NONE)
            {
                major = saved;
                nextTick = now + rule(saved).intervalNanos();
                nextThaw = now + THAW_CHECK;
                wakeAt = now + Long.parseLong(part[1]);
            }
            confusedUntil = now + Long.parseLong(part[2]);
            String[] values = part[3].isEmpty() ? new String[0] : part[3].split(",");
            for (int i = 0; i < Math.min(values.length, stages.length); i++) stages[i] = Math.max(-6, Math.min(6, Integer.parseInt(values[i].strip())));
            String[] times = part.length > 5 ? part[5].split(",") : new String[0];
            for (int i = 0; i < stages.length; i++)
            {
                if (stages[i] == 0) continue;
                long remaining = i < times.length ? Long.parseLong(times[i]) : STAGE_DURATION;
                stageUntil[i] = now + Math.min(STAGE_DURATION, Math.max(0, remaining));
            }
            expireStages(now);
            if (part.length > 4) for (String type : part[4].split(",")) if (!type.isBlank()) boostedTypes.add(type.strip());
        }
        catch (IllegalArgumentException unreadable) { clear(); }
    }

    synchronized Snapshot snapshot(long now)
    {
        expireStages(now);
        List<Integer> copy = new ArrayList<>();
        for (int stage : stages) copy.add(stage);
        return new Snapshot(major, confusedUntil > now, flinchedUntil > now, protectedUntil > now, List.copyOf(copy));
    }
}
