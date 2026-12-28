package com.group_finity.mascot;

import java.util.List;
import java.util.Map;

public final class BattleProfileTest
{
    public static void main(String[] args)
    {
        var profile = BattleProfile.parse("# Type = Water\nType = Fire\nMoves = Ember, Cut\nHeldItem =\nAttackChange = +5\n");
        assert profile.get("type").equals("Fire");
        assert profile.list("Moves").equals(List.of("Ember", "Cut"));
        assert profile.get("HeldItem").isEmpty() && profile.get("Ability") == null;
        assert profile.number("AttackChange", 0) == 5 && profile.number("HP", 7) == 7;

        String text = BattleProfile.update("# keep me\n# HeldItem = Leftovers\nMoves = Old\n# Moves = Template\n",
            Map.of("HeldItem", "Charcoal", "Moves", "Ember", "Ability", "Blaze"));
        assert text.contains("# keep me\n") && text.contains("# Moves = Template") : text;
        var saved = BattleProfile.parse(text);
        assert saved.get("HeldItem").equals("Charcoal") && saved.get("Moves").equals("Ember") && saved.get("Ability").equals("Blaze") : text;

        String oldTemplate = "# --- Learnset. Set it to limit or choose which moves this mascot can learn ---\r\n"
            + "# Learnset = Ember, Cut, Surf\r\n";
        String custom = "# Learnset = Template note\r\nLearnset = Ember, Cut\r\n";
        String trimmed = BattleProfile.removeGeneratedLearnset(oldTemplate + custom);
        assert trimmed.equals(custom) : trimmed;
        assert BattleProfile.parse(trimmed).list("Learnset").equals(List.of("Ember", "Cut"));

        assert BattleRoster.parse("A = Fire ; ability Blaze ; item Charcoal").find("a").item().equals("Charcoal");
        System.out.println("BattleProfileTest OK");
    }
}
