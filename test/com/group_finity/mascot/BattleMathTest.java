package com.group_finity.mascot;

import com.group_finity.mascot.BattleMath.Move;
import com.group_finity.mascot.BattleMath.Stats;

public final class BattleMathTest
{
    public static void main(String[] args)
    {
        // Type chart: super effective, resisted, immune, neutral, unknown and case-insensitive.
        assert BattleMath.effectiveness("Fire", "Grass") == 2;
        assert BattleMath.effectiveness("fire", "WATER") == 0.5;
        assert BattleMath.effectiveness("Electric", "Ground") == 0;
        assert BattleMath.effectiveness("Normal", "Ghost") == 0;
        assert BattleMath.effectiveness("Water", "Electric") == 1;
        assert BattleMath.effectiveness("Sound", "Fire") == 1;
        assert BattleMath.effectiveness(null, "Rock") == 0.5;

        var even = new Stats(50, 50, "Fire");
        var plain = new Stats(50, 50, "Normal");
        var wet = new Stats(50, 50, "Water");
        // Level 50, power 40, equal stats: base 19. Top and bottom of the spread, no type bonus.
        var tackle = new Move(40, "Normal", 100);
        assert BattleMath.damage(wet, plain, tackle, 1, 1.0) == 19;
        assert BattleMath.damage(wet, plain, tackle, 1, 0.0) == 16;
        // An attacker of the move's own type gets 1.5x.
        assert BattleMath.damage(plain, plain, tackle, 1, 1.0) == 28;
        // Same type as the attacker gets 1.5x, super effective doubles, resisted halves.
        var ember = new Move(40, "Fire", 100);
        assert BattleMath.damage(even, plain, ember, 1, 1.0) == 28;
        assert BattleMath.damage(even, new Stats(50, 50, "Grass"), ember, 1, 1.0) == 57;
        assert BattleMath.damage(even, new Stats(50, 50, "Water"), ember, 1, 1.0) == 14;
        // Stats scale it. Double attack roughly doubles damage, double defense roughly halves it.
        assert BattleMath.damage(new Stats(100, 50, "Water"), plain, tackle, 1, 1.0) == 37;
        assert BattleMath.damage(wet, new Stats(50, 100, "Normal"), tackle, 1, 1.0) == 10;
        // Immune takes nothing. Weak hits still take at least one point.
        assert BattleMath.damage(wet, new Stats(50, 50, "Ghost"), tackle, 1, 1.0) == 0;
        assert BattleMath.damage(new Stats(1, 1, "Normal"), new Stats(9999, 9999, "Rock"), new Move(1, "Normal", 100), 1, 0) >= 1;
        // A flat move ignores stats and types.
        var flat = new Move(0, "Fire", 100);
        assert flat.flat();
        assert BattleMath.damage(even, new Stats(50, 50, "Grass"), flat, 7, 0.5) == 7;
        assert BattleMath.damage(even, plain, flat, 0, 0.5) == 1;

        var doubleHit = new Move(35, "Normal", 90, false, MoveEffect.parse("hits+2/recoil+3"), false);
        var bulletSeed = new Move(25, "Grass", 100, false, MoveEffect.parse("multihit"), false);
        assert BattleMath.hitCount(tackle, "", 0.99) == 1;
        assert BattleMath.hitCount(doubleHit, "", 0.99) == 2;
        assert BattleMath.hitCount(bulletSeed, "", 0.349) == 2;
        assert BattleMath.hitCount(bulletSeed, "", 0.35) == 3;
        assert BattleMath.hitCount(bulletSeed, "", 0.70) == 4;
        assert BattleMath.hitCount(bulletSeed, "", 0.85) == 5;
        assert BattleMath.recoilDamage(doubleHit, "", 0) == 0;
        assert BattleMath.recoilDamage(doubleHit, "", 1) == 1;
        assert BattleMath.recoilDamage(doubleHit, "", 26) == 9;
        assert BattleMath.recoilDamage(tackle, "", 100) == 0;

        assert BattleMath.hitCount(bulletSeed, "Skill Link", 0.01) == 5;
        assert BattleMath.hitCount(doubleHit, "Skill Link", 0.99) == 2;
        assert BattleMath.recoilDamage(doubleHit, "Rock Head", 26) == 0;

        // Accuracy: a roll below the percentage lands.
        assert BattleMath.hits(100, 0.999);
        assert !BattleMath.hits(0, 0.0);
        assert BattleMath.hits(70, 0.69) && !BattleMath.hits(70, 0.70);
        assert BattleMath.resolve(wet, plain, new Move(40, "Normal", 50), 1, 0.9, 1.0) == 0;
        assert BattleMath.resolve(wet, plain, new Move(40, "Normal", 50), 1, 0.1, 1.0) == 19;

        var koaibo = new Stats(100, 100, "Steel", 100, 100, 100, "Electric", "Earth Eater");
        var ground = new Move(40, "Ground", 100);
        assert BattleMath.absorbs(koaibo, ground);
        assert BattleMath.damage(plain, koaibo, ground, 1, 1) == 0;
        var dualWithoutAbility = new Stats(100, 100, "Steel", 100, 100, 100, "Electric", "");
        assert BattleMath.damage(plain, dualWithoutAbility, ground, 1, 1) == 40;
        assert BattleMath.damage(koaibo, plain, new Move(40, "Electric", 100, true), 1, 1) == 55;
        assert BattleMath.damage(new Stats(10, 50, "Fire", 100, 50, 50, "", ""),
            plain, new Move(40, "Fire", 100, true), 1, 1) == 55;
        var health = new MascotHealth(12, "5");
        health.heal(25);
        assert health.snapshot().remaining() == 10;

        // Clamping.
        assert new Stats(-5, 100000, " ").equals(new Stats(1, 9999, "Normal"));
        assert new Move(-1, null, 500).equals(new Move(0, "Normal", 100));
        assert new Move(9999, "x", -3).power() == 250;

        // Colour to type: hue picks it, dim or washed-out colours pick the neutral ones.
        assert BattleMath.typeFromColor(0xD03020).equals("Fire");
        assert BattleMath.typeFromColor(0x3070D0).equals("Water");
        assert BattleMath.typeFromColor(0x40B040).equals("Grass");
        assert BattleMath.typeFromColor(0xE8D020).equals("Electric");
        assert BattleMath.typeFromColor(0x40D0E0).equals("Ice");
        assert BattleMath.typeFromColor(0x9050C0).equals("Psychic");
        assert BattleMath.typeFromColor(0xE070B0).equals("Fairy");
        assert BattleMath.typeFromColor(0x805030).equals("Ground");
        assert BattleMath.typeFromColor(0x302040).equals("Ghost");
        assert BattleMath.typeFromColor(0x151515).equals("Dark");
        assert BattleMath.typeFromColor(0x909090).equals("Steel");
        assert BattleMath.typeFromColor(0xF0F0F0).equals("Normal");
        assert BattleMath.typeFromColor(-1).equals("Normal");
        System.out.println("BattleMathTest OK");
    }
}
