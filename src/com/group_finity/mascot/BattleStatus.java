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
    static final long TICK = 6 * SECOND, THAW_CHECK = SECOND, CONFUSION = 5 * SECOND, SLEEP = 4 * SECOND, PROTECT = 6 * SECOND, FLINCH = 3 * SECOND / 2;
    static final int BURN_PERCENT = 6, POISON_PERCENT = 12, FULL_PARALYSIS = 25, THAW_CHANCE = 20, CONFUSED_HITS_SELF = 33;
    static final int CONFUSION_POWER = 40;

    private Major major = Major.NONE;
    private long nextTick, nextThaw, wakeAt, protectedUntil, confusedUntil, flinchedUntil;
    private final java.util.Set<String> boostedTypes = new java.util.HashSet<>();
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
                confusedUntil = now + CONFUSION;
                return true;
            case "protect":
                protectedUntil = now + PROTECT;
                return true;
            case "cure":
                major = Major.NONE;
                return true;
            case "flinch":
                flinchedUntil = now + FLINCH;
                return true;
            case "burn", "paralysis", "poison", "freeze", "sleep":
                if (major != Major.NONE || immune(kind, defenderTypes)) return false;
                major = Major.valueOf(kind.toUpperCase(Locale.ROOT));
                nextTick = now + TICK;
                nextThaw = now + THAW_CHECK;
                wakeAt = now + SLEEP;
                return true;
            default:
                return false;
        }
    }

    /** Moves a stage and returns the change that actually happened, 0 when it is already at the limit. */
    synchronized int changeStage(String kind, int delta)
    {
        int index = MoveEffect.STATS.indexOf(kind);
        if (index < 0) return 0;
        int next = Math.max(-6, Math.min(6, stages[index] + delta));
        int change = next - stages[index];
        stages[index] = next;
        return change;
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
        return stageMultiplier(stage("speed")) * (major == Major.PARALYSIS ? .5 : 1);
    }

    /** Battle stats with stages applied, burn halving Attack and paralysis halving Speed. */
    synchronized BattleMath.Stats apply(BattleMath.Stats base)
    {
        double attack = base.attack() * stageMultiplier(stage("atk")) * BattleData.abilities().attackPercent(base.ability()) / 100.0;
        int guts = BattleData.abilities().gutsPercent(base.ability());
        if (major != Major.NONE && guts > 100) attack = attack * guts / 100.0;
        else if (major == Major.BURN) attack *= .5;
        double speed = base.speed() * stageMultiplier(stage("speed")) * (major == Major.PARALYSIS ? .5 : 1);
        return new BattleMath.Stats((int) Math.max(1, attack), (int) Math.max(1, base.defense() * stageMultiplier(stage("def"))),
            base.type(), (int) Math.max(1, base.specialAttack() * stageMultiplier(stage("spatk"))),
            (int) Math.max(1, base.specialDefense() * stageMultiplier(stage("spdef"))), (int) Math.max(1, speed),
            base.secondaryType(), base.ability(), base.item());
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
        if (major == Major.PARALYSIS && random.getAsDouble() * 100 < FULL_PARALYSIS) return Attempt.PARALYSED;
        if (confusedUntil > now && random.getAsDouble() * 100 < CONFUSED_HITS_SELF) return Attempt.CONFUSED;
        return Attempt.ACT;
    }

    private Attempt wake()
    {
        major = Major.NONE;
        return Attempt.ACT;
    }

    /** Percent of maximum HP lost to burn or poison since the last call, and the thaw check for freeze. */
    synchronized int tick(long now, DoubleSupplier random)
    {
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
                if (random.getAsDouble() * 100 < THAW_CHANCE) major = Major.NONE;
            }
            return 0;
        }
        if (now < nextTick || major == Major.PARALYSIS) return 0;
        nextTick = now + TICK;
        return major == Major.BURN ? BURN_PERCENT : POISON_PERCENT;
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
        boostedTypes.clear();
    }

    synchronized Snapshot snapshot(long now)
    {
        List<Integer> copy = new ArrayList<>();
        for (int stage : stages) copy.add(stage);
        return new Snapshot(major, confusedUntil > now, flinchedUntil > now, protectedUntil > now, List.copyOf(copy));
    }
}
