package com.group_finity.mascot;

import java.util.List;

/** Ability effects: what the shipped abilities.txt says and how the damage math and status code use it. */
public final class AbilityEffectsTest
{
    private static BattleMath.Stats stats(String type, String ability)
    {
        return new BattleMath.Stats(100, 100, type, 100, 100, 100, "", ability);
    }

    public static void main(String[] args) throws Exception
    {
        var book = BattleData.abilities();

        // Every shipped ability has a description, and all parse.
        for (String name : List.of("Static", "Flame Body", "Poison Point", "Intimidate", "Stamina", "Flash Fire", "Lightning Rod", "Storm Drain",
            "Sap Sipper", "Motor Drive", "Thick Fat", "Heatproof", "Speed Boost", "Sturdy", "Technician", "Adaptability", "Huge Power",
            "Pure Power", "Guts", "Limber", "Insomnia", "Vital Spirit", "Immunity", "Water Veil", "Water Bubble", "Magma Armor", "Own Tempo",
            "Inner Focus", "Levitate", "Earth Eater", "Rock Head", "Skill Link", "Volt Absorb", "Water Absorb"))
            assert !book.text(name).isEmpty() : name + " has no text";

        // On-contact and on-hit effects.
        assert book.onHit("Static", true).equals(MoveEffect.parse("paralysis:30"));
        assert book.onHit("Static", false).isEmpty() : "Static needs contact";
        assert book.onHit("Intimidate", false).equals(MoveEffect.parse("atk-1"));
        assert book.onHit("Stamina", false).get(0).self();
        assert new BattleMath.Move(50, "Normal", 100, false, MoveEffect.parse("contact"), false).makesContact();
        assert !new BattleMath.Move(50, "Normal", 100).makesContact();

        // Absorbing: Lightning Rod blocks Electric damage and raises Sp. Atk, Flash Fire blocks and boosts, Sap Sipper blocks Grass.
        var electric = new BattleMath.Move(90, "Electric", 100, true);
        assert BattleMath.damage(stats("Normal", ""), stats("Normal", "Lightning Rod"), electric, 1, 0.5) == 0;
        assert book.absorbStat("Lightning Rod", "Electric").equals(MoveEffect.parse("spatk+1").get(0));
        assert book.absorbStat("Sap Sipper", "Electric") == null && book.absorbStat("Sap Sipper", "Grass") != null;
        assert BattleMath.damage(stats("Normal", ""), stats("Normal", "Flash Fire"), new BattleMath.Move(90, "Fire", 100, true), 1, .5) == 0;
        assert book.absorbBoosts("Flash Fire", "Fire") && !book.absorbBoosts("Flash Fire", "Water");
        var boosted = new BattleStatus();
        assert !boosted.boosts("Fire");
        boosted.boostType("Fire");
        assert boosted.boosts("fire");
        boosted.clear();
        assert !boosted.boosts("Fire");

        // Thick Fat halves Fire and Ice, not Water. Heatproof halves Fire.
        var fire = new BattleMath.Move(80, "Fire", 100, true);
        int plain = BattleMath.damage(stats("Normal", ""), stats("Normal", ""), fire, 1, .5);
        int thick = BattleMath.damage(stats("Normal", ""), stats("Normal", "Thick Fat"), fire, 1, .5);
        assert Math.abs(thick * 2 - plain) <= 1 : plain + " vs " + thick;
        var water = new BattleMath.Move(80, "Water", 100, true);
        assert BattleMath.damage(stats("Normal", ""), stats("Normal", ""), water, 1, .5) == BattleMath.damage(stats("Normal", ""), stats("Normal", "Thick Fat"), water, 1, .5);

        // Technician boosts power 60 or less only; Adaptability raises STAB to 2; Huge Power doubles Attack; Guts with a status.
        var weak = new BattleMath.Move(60, "Normal", 100);
        var strong = new BattleMath.Move(80, "Fire", 100);
        assert book.adjustedPower("Technician", 60) == 90 && book.adjustedPower("Technician", 80) == 80 && book.adjustedPower("", 60) == 60;
        assert BattleMath.damage(stats("Fire", "Technician"), stats("Water", ""), weak, 1, 1) > BattleMath.damage(stats("Fire", ""), stats("Water", ""), weak, 1, 1);
        assert BattleMath.damage(stats("Fire", "Technician"), stats("Water", ""), strong, 1, 1) == BattleMath.damage(stats("Fire", ""), stats("Water", ""), strong, 1, 1);
        assert book.stab("Adaptability") == 2.0 && book.stab("") == BattleMath.STAB;
        assert BattleMath.damage(stats("Fire", "Adaptability"), stats("Normal", ""), strong, 1, 1) > BattleMath.damage(stats("Fire", ""), stats("Normal", ""), strong, 1, 1);
        var status = new BattleStatus();
        assert status.apply(stats("Normal", "Huge Power")).attack() == 200 && status.apply(stats("Normal", "")).attack() == 100;
        status.inflict("burn", List.of("Normal", ""), 0);
        assert status.apply(stats("Normal", "")).attack() == 50 : "burn halves Attack";
        assert status.apply(stats("Normal", "Guts")).attack() == 150 : "Guts ignores burn and adds 50%";
        assert new BattleStatus().apply(stats("Normal", "Guts")).attack() == 100 : "Guts needs a status";

        // Status immunities, Speed Boost, Sturdy.
        assert book.statusImmune("Limber", "paralysis") && !book.statusImmune("Limber", "burn") && book.statusImmune("Water Bubble", "burn");
        assert !book.statusImmune("", "burn") && !book.statusImmune("Insomnia", "poison");
        var every = book.every("Speed Boost");
        assert every != null && every.seconds() == 8 && every.effect().equals(MoveEffect.parse("speed+1").get(0));
        assert book.every("Static") == null && book.sturdy("Sturdy") && !book.sturdy("Static");

        // Every ability in the roster has a description.
        var named = new java.util.TreeSet<String>();
        for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of("img/moves/conf/roster.txt")))
        {
            if (line.startsWith("#")) continue;
            int at = line.indexOf("; ability ");
            if (at < 0) continue;
            String list = line.substring(at + 10);
            if (list.contains(";")) list = list.substring(0, list.indexOf(';'));
            for (String ability : list.split(",")) if (!ability.isBlank()) named.add(ability.strip());
        }
        for (String ability : named) assert !book.text(ability).isEmpty() : ability + " has no description";

        // Damage scales: Blaze at low HP, Multiscale at full HP, Fur Coat, Solid Rock, Tinted Lens, Wonder Guard, converters.
        var firePhys = new BattleMath.Move(80, "Fire", 100, false);
        assert BattleMath.abilityScale(stats("Normal", "Blaze"), stats("Normal", ""), firePhys, .3, 1) == 1.5;
        assert BattleMath.abilityScale(stats("Normal", "Blaze"), stats("Normal", ""), firePhys, .9, 1) == 1.0;
        assert BattleMath.abilityScale(stats("Normal", ""), stats("Normal", "Multiscale"), firePhys, 1, 1) == 0.5;
        assert BattleMath.abilityScale(stats("Normal", ""), stats("Normal", "Multiscale"), firePhys, 1, .5) == 1.0;
        assert BattleMath.abilityScale(stats("Normal", ""), stats("Normal", "Fur Coat"), firePhys, 1, .5) == 0.5;
        assert BattleMath.abilityScale(stats("Normal", ""), stats("Grass", "Solid Rock"), firePhys, 1, .5) == 0.75;
        assert BattleMath.abilityScale(stats("Normal", ""), stats("Water", "Tinted Lens"), firePhys, 1, .5) == 1.0;
        assert BattleMath.abilityScale(stats("Normal", "Tinted Lens"), stats("Water", ""), firePhys, 1, .5) == 2.0;
        assert BattleMath.abilityScale(stats("Normal", ""), stats("Normal", "Wonder Guard"), firePhys, 1, 1) == 0;
        assert BattleMath.abilityScale(stats("Normal", ""), stats("Grass", "Wonder Guard"), firePhys, 1, 1) == 1;
        var plainMove = new BattleMath.Move(80, "Normal", 100, false);
        assert book.convert("Pixilate", plainMove).type().equals("Fairy") && book.convert("Pixilate", plainMove).power() == 96;
        assert book.convert("Pixilate", firePhys) == firePhys && book.convert("", plainMove) == plainMove;
        assert book.convert("Normalize", firePhys).type().equals("Normal");

        // Stat rules: Contrary and Simple, drop immunity, reactions.
        assert book.stageScale("Contrary") == -1 && book.stageScale("Simple") == 2 && book.stageScale("") == 1;
        assert book.dropImmune("Hyper Cutter", "atk") && !book.dropImmune("Hyper Cutter", "def") && book.dropImmune("Clear Body", "speed");
        assert book.onDrop("Defiant").equals(MoveEffect.parse("atk+2")) && book.onKo("Moxie").equals(MoveEffect.parse("atk+1"));
        assert book.contactDamage("Rough Skin") == 12 && book.poisonHeal("Poison Heal") == 12 && book.noIndirectDamage("Magic Guard");
        assert book.accuracy("Compound Eyes", false) == 1.3 && book.accuracy("Hustle", false) == 0.8 && book.accuracy("Hustle", true) == 1.0;
        assert book.statusDefense("Marvel Scale") == 150 && book.effectChance("Serene Grace") == 2.0 && book.shieldDust("Shield Dust");

        // Parser rejects nonsense quietly.
        var odd = AbilityBook.parse("Bad | contact: wobble | absorb-stat: Fire nonsense | every: x atk+1 | technician: high 150%\nGood | halve: Fire | text: ok\n");
        assert odd.find("Bad").contact().isEmpty() && odd.find("Bad").absorbStat().isEmpty() && odd.find("Bad").every() == null;
        assert odd.find("Bad").technicianMax() == 0 && odd.resist("Good", "Fire") == 0.5;
        System.out.println("AbilityEffectsTest OK");
    }
}
