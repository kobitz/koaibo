package com.group_finity.mascot;

import java.util.Properties;

public final class DiceScoreTest {
    public static void main(String[] args) {
        var sum = DiceScore.Mode.SUM;
        var adv = DiceScore.Mode.ADVANTAGE;
        var dis = DiceScore.Mode.DISADVANTAGE;
        is("14", new int[] {14}, sum, 0, 20);
        is("Natural 20!", new int[] {20}, sum, 0, 20);
        is("Natural 1...", new int[] {1}, sum, 0, 20);
        is("19 (14 +5)", new int[] {14}, sum, 5, 20);
        is("Natural 20! 25 (20 +5)", new int[] {20}, sum, 5, 20);
        is("4 (6 -2)", new int[] {6}, sum, -2, 6);
        is("Total 12 (9 +3)", new int[] {4, 5}, sum, 3, 6);
        is("Total 9", new int[] {4, 5}, sum, 0, 6);
        is("Advantage 17 (17, 8)", new int[] {17, 8}, adv, 0, 20);
        is("Disadvantage 8 (17, 8)", new int[] {17, 8}, dis, 0, 20);
        is("Advantage 22 (8, 17; +5)", new int[] {8, 17}, adv, 5, 20);
        is("Natural 20! 20 (3, 20)", new int[] {3, 20}, adv, 0, 20);

        var settings = new Properties();
        check(DiceScore.bonus(settings, "dice-d20") == 0, "no bonus by default");
        settings.setProperty("DiceBonus.set.dice-d20", "99");
        check(DiceScore.bonus(settings, "dice-d20") == 10, "bonus is limited");
        check(DiceScore.bonus(settings, "dice-d6") == 0, "bonus is per die type");
        settings.setProperty("DiceBonus.set.dice-d20", "lots");
        check(DiceScore.bonus(settings, "dice-d20") == 0, "bad value ignored");
        System.out.println("DiceScoreTest OK");
    }

    private static void is(String expected, int[] faces, DiceScore.Mode mode, int bonus, int sides) {
        String actual = DiceScore.text(faces, mode, bonus, sides);
        check(expected.equals(actual), "expected " + expected + " but got " + actual);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
