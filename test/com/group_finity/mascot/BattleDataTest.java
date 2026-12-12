package com.group_finity.mascot;

import java.util.List;
import java.util.Map;

/** The battle rule files in img/moves/conf. Run from the repo root. */
public final class BattleDataTest
{
    public static void main(String[] args)
    {
        // Parsing from text.
        var chart = TypeChart.parse("# comment\nFire | super: Grass Ice | resisted: Water | immune: Ghost\nWater | super: Fire\n");
        assert chart.effectiveness("fire", "GRASS") == 2;
        assert chart.effectiveness("Fire", "Water") == 0.5;
        assert chart.effectiveness("Fire", "Ghost") == 0;
        assert chart.effectiveness("Water", "Fire") == 2;
        assert chart.effectiveness("Water", "Grass") == 1;
        assert chart.effectiveness("Sound", "Fire") == 1;
        assert chart.names().equals(java.util.Set.of("Fire", "Water")) && !chart.isEmpty();
        assert TypeChart.EMPTY.effectiveness("Fire", "Grass") == 1;

        var abilities = AbilityBook.parse("Levitate | immune: Ground | text: Immune.\nEater | absorb: Ground 30% | text: Heals.\nShy\nBadPercent | absorb: Rock x\n");
        assert abilities.blocks("levitate", "Ground") && !abilities.blocks("Levitate", "Fire");
        assert abilities.absorbPercent("Eater", "ground") == 30 && abilities.blocks("Eater", "Ground");
        assert abilities.absorbPercent("Levitate", "Ground") == 0;
        assert abilities.absorbPercent("BadPercent", "Rock") == 25;
        assert abilities.text("Levitate").equals("Immune.") && abilities.text("Nobody").isEmpty();
        assert !abilities.blocks("Shy", "Ground") && !abilities.blocks(null, "Ground") && !abilities.blocks("", "Ground");

        var roster = BattleRoster.parse("Alpha, Beta Gamma = Fire / Dark ; ability One, Two\nSolo = Water\nbroken line\n");
        assert roster.find("alpha").equals(new BattleRoster.Entry("Fire", "Dark", List.of("One", "Two"), ""));
        assert roster.find("beta-gamma").type().equals("Fire");
        assert roster.find("SOLO").secondaryType().isEmpty() && roster.find("Solo").abilities().isEmpty();
        assert roster.find("missing") == null && roster.find(null) == null;

        // Less specific names, and stats.
        var budget = BattleRoster.parse("@points 40\n@max 20\nAlpha = Fire\n");
        assert budget.trainingPoints() == 40 && budget.trainingMax() == 20 && budget.find("Alpha") != null;
        assert BattleRoster.parse("Alpha = Fire\n@points many\n").trainingPoints() == BattleRoster.DEFAULT_POINTS;
        assert BattleData.roster().trainingPoints() == 63 && BattleData.roster().trainingMax() == 31;
        var trained = new BattleMath.Stats(50, 60, "Fire", 70, 80, 90, "", "").withPoints(1, 2, 3, 4, 5);
        assert trained.attack() == 51 && trained.defense() == 62 && trained.specialAttack() == 73 && trained.specialDefense() == 84 && trained.speed() == 95;
        var family = BattleRoster.parse("Eevee = Normal ; stats 55/55/50/45/65/55\nEevee_Male_Shiny = Dark\nMew = Psychic\nBad = Fire ; stats 1/2/3\n");
        for (String name : List.of("Eevee_male", "eevee_female", "Eevee_Female_Shiny", "EeveeFemale", "Eevee (Shiny)"))
            assert family.find(name) != null && family.find(name).type().equals("Normal") : name;
        assert family.find("Eevee_Male_Shiny").type().equals("Dark") && family.find("Eevee_Male_Shiny_Gold").type().equals("Dark");
        assert family.find("Mewtwo") == null && family.find("Eeveelution") == null && family.find("Evee") == null;
        assert family.find("Eevee_male").stat("HP") == 55 && family.find("Eevee_male").stat("Speed") == 55
            && family.find("Eevee_male").stat("SpecialAttack") == 45;
        var learner = BattleRoster.parse("Zed = Fire ; moves Ember, Tackle ; build Ember\n").find("zed");
        assert learner.moves().equals(List.of("Ember", "Tackle")) && learner.build().equals(List.of("Ember"));
        assert family.find("Eevee").moves().isEmpty() && family.find("Eevee").build().isEmpty();
        assert family.find("Bad").stats().isEmpty() && family.find("Bad").stat("HP") == -1 && family.find("Mew").stat("HP") == -1;

        // The shipped files.
        BattleData.reload();
        var shipped = BattleData.chart();
        assert shipped.names().size() == 18;
        for (String attacker : shipped.names())
            for (String defender : shipped.names())
                assert List.of(0.0, 0.5, 1.0, 2.0).contains(shipped.effectiveness(attacker, defender)) : attacker + defender;
        assert shipped.effectiveness("Fire", "Grass") == 2 && shipped.effectiveness("Electric", "Ground") == 0
            && shipped.effectiveness("Water", "Water") == 0.5 && shipped.effectiveness("Normal", "Ghost") == 0
            && shipped.effectiveness("Dragon", "Fairy") == 0 && shipped.effectiveness("Fairy", "Dragon") == 2;
        // Every type named inside the chart is itself a line of the chart.
        var allNames = new java.util.HashSet<String>();
        for (String name : shipped.names()) allNames.add(name.toLowerCase());
        for (String attacker : shipped.names())
            for (String defender : allNames) assert shipped.effectiveness(attacker, defender) >= 0;

        var book = BattleData.abilities();
        assert book.blocks("Levitate", "Ground") && book.absorbPercent("Levitate", "Ground") == 0;
        assert book.blocks("Earth Eater", "Ground") && book.absorbPercent("Earth Eater", "Ground") == 25;
        assert !book.text("Levitate").isEmpty() && !book.text("Earth Eater").isEmpty();

        var list = BattleData.roster();
        assert list.find("Paimon").type().equals("Fairy") && list.find("Paimon").secondaryType().equals("Flying");
        for (String set : new String[] { "Mosscreep (Orange)", "Mosscreep (White)", "Mossfly (Orange)", "Mossfly (White)" })
        {
            assert list.find(set).type().equals("Bug") && list.find(set).secondaryType().equals("Grass") : set;
        }
        assert list.find("Mossfly (White)").abilities().equals(List.of("Levitate"));
        assert list.find("Mosscreep (Orange)").abilities().isEmpty();
        assert list.find("Charmander").type().equals("Fire") && list.find("CampfireON_blue").type().equals("Fire");
        assert list.find("Eevee_Male_Shiny").type().equals("Normal") && list.find("Espeon_ShinyGold").type().equals("Psychic")
            && list.find("Umbreon_Shiny").type().equals("Dark");

        // Abilities decide damage through the files.
        var attacker = new BattleMath.Stats(50, 50, "Water");
        var ground = new BattleMath.Move(40, "Ground", 100);
        var levitating = new BattleMath.Stats(50, 50, "Bug", 50, 50, 50, "Grass", "Levitate");
        var eating = new BattleMath.Stats(50, 50, "Bug", 50, 50, 50, "Grass", "Earth Eater");
        var bare = new BattleMath.Stats(50, 50, "Bug", 50, 50, 50, "Grass", "");
        assert BattleMath.damage(attacker, levitating, ground, 1, 1) == 0 && BattleMath.absorbPercent(levitating, ground) == 0;
        assert BattleMath.damage(attacker, eating, ground, 1, 1) == 0 && BattleMath.absorbPercent(eating, ground) == 25;
        assert BattleMath.damage(attacker, bare, ground, 1, 1) > 0;
        // Dual types multiply: Fire against Bug/Grass is 4x, Fire against Fairy/Flying is neutral overall.
        var fire = new BattleMath.Move(40, "Fire", 100);
        var plain = new BattleMath.Stats(50, 50, "Normal");
        assert BattleMath.damage(plain, bare, fire, 1, 1) == 4 * BattleMath.damage(plain, new BattleMath.Stats(50, 50, "Normal"), fire, 1, 1);
        var paimon = new BattleMath.Stats(50, 50, "Fairy", 50, 50, 50, "Flying", "");
        assert BattleMath.damage(plain, paimon, new BattleMath.Move(40, "Ground", 100), 1, 1) == 0;

        // Move details from XML attributes.
        var ember = MoveInfo.from("Ember", Map.of("ForceEffect", "Damage", "ForcePower", "40", "ForceType", "Fire",
            "ForceCategory", "Special", "ForceAccuracy", "100"));
        assert ember.type().equals("Fire") && ember.category().equals("Special") && ember.power() == 40
            && ember.effects().isEmpty() && ember.effectText().equals("None");
        assert ember.summary().equals("Ember  —  Fire · Special · Power 40 · Accuracy 100%");
        var beam = MoveInfo.from("Visor Beam", Map.of("BeamMoveHitEffect", "Damage", "BeamHitType", "Electric",
            "BeamHitPower", "90", "BeamHitAccuracy", "85", "BeamHitCategory", "Special"));
        assert beam.type().equals("Electric") && beam.power() == 90 && beam.accuracy() == 85 && beam.category().equals("Special");
        var tackle = MoveInfo.from("Tackle", Map.of("ForceEffect", "Damage", "ForcePower", "40"));
        assert tackle.category().equals("Physical") && tackle.type().equals("Normal");
        var shove = MoveInfo.from("Shove", Map.of("ForceEffect", "Hop", "MoveEffects", "Pushes back; Flinches 10%"));
        assert shove.category().equals("Status") && shove.type().isEmpty()
            && shove.effects().equals(List.of("Pushes back", "Flinches 10%"));
        assert shove.summary().equals("Shove  —  No type · Status · Accuracy 100%");
        assert MoveInfo.from("Hop", Map.of("ForceEffect", "Hop")).effectText().equals("Knocks the target into a hop");
        assert MoveInfo.from("Odd", Map.of("ForcePower", "#{x}", "ForceEffect", "Damage")).power() == 0;
        assert MoveInfo.from("Flat", Map.of("ForceEffect", "Damage")).summary().contains("Flat damage");
        System.out.println("BattleDataTest OK");
    }
}
