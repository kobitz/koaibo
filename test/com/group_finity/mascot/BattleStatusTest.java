package com.group_finity.mascot;

import java.util.List;

/** Status conditions, stat stages and move effect parsing. */
public final class BattleStatusTest
{
    private static final long S = BattleStatus.SECOND;

    public static void main(String[] args) throws Exception
    {
        // Parsing.
        var effects = MoveEffect.parse("burn:10/self.atk+2:100/spdef-1:20/flinch");
        assert effects.size() == 4;
        assert effects.get(0).equals(new MoveEffect("burn", 0, 10, false));
        assert effects.get(1).equals(new MoveEffect("atk", 2, 100, true));
        assert effects.get(2).equals(new MoveEffect("spdef", -1, 20, false));
        assert effects.get(3).chance() == 100;
        assert !MoveEffect.valid("burn:10/wobble") && !MoveEffect.valid("atk:10") && !MoveEffect.valid("burn+1:10") && !MoveEffect.valid("burn:0");
        assert MoveEffect.valid("") && MoveEffect.valid(null);
        assert effects.get(0).describe().equals("10% chance to burn the target");
        assert effects.get(1).describe().equals("Sharply raise the user's Attack by 2");
        assert effects.get(2).describe().equals("20% chance to lower the target's Sp. Def by 1");

        // A saved mascot (ball, restart) keeps its status, remaining sleep and confusion, stat stages and type boosts.
        var saved = new BattleStatus();
        assert saved.inflict("sleep", List.of("Normal", ""), 0) && saved.inflict("confusion", List.of("Normal", ""), 0);
        saved.changeStage("atk", 2, 0);
        saved.changeStage("spdef", -1, 0);
        saved.boostType("Fire");
        String text = saved.export(S / 10);
        var back = new BattleStatus();
        back.restore(text, 100 * S);
        assert back.major() == BattleStatus.Major.SLEEP && back.asleep(100 * S) && back.confused(100 * S);
        assert back.stage("atk") == 2 && back.stage("spdef") == -1 && back.boosts("fire");
        assert !back.asleep(100 * S + 10_000 * S) : "sleep still ends";
        var clean = new BattleStatus();
        clean.restore("nonsense", 0);
        assert clean.major() == BattleStatus.Major.NONE && clean.stage("atk") == 0;

        // Baton Pass: stages and confusion move from one mascot's status to another's.
        assert MoveEffect.valid("pass") && MoveEffect.parse("pass").get(0).describe().contains("stat changes and confusion");
        var giver = new BattleStatus();
        var taker = new BattleStatus();
        giver.changeStage("atk", 2, 0);
        giver.changeStage("speed", 1, 0);
        giver.inflict("confusion", List.of(), 0);
        taker.changeStage("atk", 5, 0);
        var baton = giver.takeBaton(S);
        assert giver.stage("atk") == 0 && giver.stage("speed") == 0 && !giver.confused(S);
        taker.receiveBaton(baton, S);
        assert taker.stage("atk") == 6 && taker.stage("speed") == 1 && taker.confused(S);
        assert giver.takeBaton(S).empty();
        var expired = taker.snapshot(120 * S);
        assert expired.stages().stream().allMatch(stage -> stage == 0);
        back.tick(220 * S, () -> 0);
        assert back.stage("atk") == 0 && back.stage("spdef") == 0;

        // Major status: one at a time, type immunity.
        var status = new BattleStatus();
        assert !status.inflict("burn", List.of("Fire", ""), 0);
        assert !status.inflict("paralysis", List.of("Electric", "Flying"), 0);
        assert !status.inflict("poison", List.of("Steel", ""), 0);
        assert !status.inflict("freeze", List.of("Water", "Ice"), 0);
        assert status.inflict("burn", List.of("Grass", ""), 0) && status.major() == BattleStatus.Major.BURN;
        assert !status.inflict("poison", List.of("Grass", ""), 0) : "a second major status must not replace the first";

        // Burn takes 6% every 6 seconds (one turn) and halves Attack.
        assert status.tick(S, () -> 0) == 0;
        assert status.tick(6 * S, () -> 0) == BattleStatus.rule("burn").damage();
        assert status.tick(8 * S, () -> 0) == 0 && status.tick(12 * S, () -> 0) == BattleStatus.rule("burn").damage();
        var base = new BattleMath.Stats(100, 80, "Normal", 90, 70, 60, "", "");
        var burned = status.apply(base);
        assert burned.attack() == 50 && burned.specialAttack() == 90 && burned.defense() == 80;

        // Stages: +2 doubles, -2 halves, capped at 6.
        var stages = new BattleStatus();
        assert stages.changeStage("atk", 2, 0) == 2 && stages.apply(base).attack() == 200;
        assert stages.changeStage("def", -2, 0) == -2 && stages.apply(base).defense() == 40;
        assert stages.changeStage("atk", 9, 0) == 4 && stages.stage("atk") == 6 && stages.changeStage("atk", 1, 0) == 0;
        assert stages.apply(base).attack() == 400;
        assert BattleStatus.stageMultiplier(-6) == .25 && Math.abs(BattleStatus.accuracyMultiplier(-1) - 0.75) < 1e-9;
        stages.changeStage("accuracy", -3, 0);
        assert Math.abs(stages.accuracyMultiplier() - 0.5) < 1e-9;
        assert !stages.snapshot(0).empty();
        stages.clear();
        assert stages.snapshot(0).empty() && stages.apply(base).equals(base);

        // Paralysis: 25% fully paralysed, speed halved, no damage over time.
        var para = new BattleStatus();
        para.inflict("paralysis", List.of("Normal", ""), 0);
        assert para.attempt(S, () -> 0.1) == BattleStatus.Attempt.PARALYSED;
        assert para.attempt(S, () -> 0.9) == BattleStatus.Attempt.ACT;
        assert para.apply(base).speed() == 30 && para.tick(10 * S, () -> 0) == 0;

        // Poison is heavier than burn.
        var poison = new BattleStatus();
        poison.inflict("poison", List.of("Normal", ""), 0);
        assert poison.tick(6 * S, () -> 0) == BattleStatus.rule("poison").damage();

        // Freeze: cannot act, thaws by chance each second or from a Fire hit.
        var frozen = new BattleStatus();
        frozen.inflict("freeze", List.of("Normal", ""), 0);
        assert frozen.attempt(S, () -> 0.9) == BattleStatus.Attempt.FROZEN;
        assert frozen.tick(S, () -> 0.9) == 0 && frozen.major() == BattleStatus.Major.FREEZE;
        assert frozen.tick(2 * S, () -> 0.1) == 0 && frozen.major() == BattleStatus.Major.NONE;
        frozen.inflict("freeze", List.of("Normal", ""), 5 * S);
        assert frozen.thaw() && !frozen.thaw() && frozen.major() == BattleStatus.Major.NONE;

        // Flinch loses one move; confusion sometimes turns the move on the user and wears off.
        var volatile_ = new BattleStatus();
        assert volatile_.inflict("flinch", List.of(), 0) && volatile_.flinched(S);
        assert volatile_.attempt(S, () -> 0.9) == BattleStatus.Attempt.FLINCHED && volatile_.attempt(S, () -> 0.9) == BattleStatus.Attempt.ACT;
        assert volatile_.inflict("confusion", List.of(), 0) && !volatile_.inflict("confusion", List.of(), S);
        assert volatile_.attempt(S, () -> 0.1) == BattleStatus.Attempt.CONFUSED && volatile_.attempt(S, () -> 0.9) == BattleStatus.Attempt.ACT;
        assert volatile_.attempt(6 * S, () -> 0.1) == BattleStatus.Attempt.ACT && !volatile_.confused(6 * S);

        // Speed: stage 2 doubles, 4 triples, 6 quadruples, -2 halves; paralysis halves again.
        var speed = new BattleStatus();
        assert BattleMath.Stats.DEFAULT.speed() == 100;
        assert speed.effectiveSpeed(50) == 50;
        assert speed.effectiveSpeed(100) == 100;
        assert speed.effectiveSpeed(200) == 200;
        speed.changeStage("speed", 2, 0);
        assert speed.effectiveSpeed(100) == 200;
        speed.changeStage("speed", 2, 0);
        assert speed.effectiveSpeed(100) == 300;
        speed.changeStage("speed", 9, 0);
        assert speed.effectiveSpeed(200) == 800;
        speed.clear();
        speed.changeStage("speed", -2, 0);
        assert speed.effectiveSpeed(100) == 50;
        speed.inflict("paralysis", List.of("Normal", ""), 0);
        assert speed.effectiveSpeed(100) == 25;
        assert speed.effectiveSpeed(50) == 12.5;

        // Sleep: cannot act for 4 seconds, wakes by itself, and cure clears a major status.
        var sleeper = new BattleStatus();
        assert sleeper.inflict("sleep", List.of("Normal", ""), 0);
        assert sleeper.attempt(S, () -> 0.9) == BattleStatus.Attempt.ASLEEP && !sleeper.inflict("burn", List.of("Normal", ""), S);
        assert sleeper.tick(2 * S, () -> 0) == 0 && sleeper.major() == BattleStatus.Major.SLEEP;
        assert sleeper.attempt(5 * S, () -> 0.9) == BattleStatus.Attempt.ACT && sleeper.major() == BattleStatus.Major.NONE;
        assert !sleeper.asleep(5 * S);
        sleeper.inflict("burn", List.of("Normal", ""), 0);
        assert sleeper.inflict("cure", List.of(), 0) && sleeper.major() == BattleStatus.Major.NONE;
        var napper = new BattleStatus();
        napper.inflict("sleep", List.of("Normal", ""), 0);
        assert napper.tick(5 * S, () -> 0) == 0 && napper.major() == BattleStatus.Major.NONE;

        // Healing and draining effects.
        var heals = MoveEffect.parse("self.heal+50/self.drain+25:50/heal+101/drain-5/self.cure/sleep:75");
        assert heals.size() == 4 : heals;
        assert heals.get(0).equals(new MoveEffect("heal", 50, 100, true)) && heals.get(1).equals(new MoveEffect("drain", 25, 50, true));
        assert heals.get(0).describe().equals("Restore 50% of the user's max HP");
        assert heals.get(1).describe().equals("50% chance to restore 25% of the damage dealt as HP");
        assert !MoveEffect.valid("heal") && !MoveEffect.valid("atk+7");

        // Protect shields for 6 seconds and does not stack with other conditions.
        var shield = new BattleStatus();
        assert !shield.protecting(0) && shield.inflict("protect", List.of(), 0);
        assert shield.protecting(S) && !shield.protecting(7 * S) && !shield.snapshot(S).empty() && shield.snapshot(7 * S).empty();
        assert shield.snapshot(S).protecting();
        assert MoveEffect.parse("self.protect").get(0).describe().equals("Protect the user from every move for 6 seconds");
        var protectedModel = com.group_finity.mascot.effect.StatusBadge.Model.of("NONE", false, false, true, List.of(0, 0, 0, 0, 0, 0));
        assert protectedModel.tags().equals(List.of("PROTECT"));

        // Move records carry effects and Status.
        var thunderWave = new BattleMath.Move(0, "Electric", 90, false, MoveEffect.parse("paralysis"), true);
        assert !thunderWave.flat() && thunderWave.effects().size() == 1;
        assert new BattleMath.Move(0, "Normal", 100).flat();
        System.out.println("BattleStatusTest OK");
    }
}
