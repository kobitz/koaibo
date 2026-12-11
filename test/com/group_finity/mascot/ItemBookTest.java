package com.group_finity.mascot;

import java.util.List;

public class ItemBookTest
{
    public static void main(String[] args)
    {
        var items = BattleData.items();
        assert items.names().size() >= 49 : items.names().size();
        assert items.find("charcoal").boost().get("fire") == 120 && items.find("Charcoal").text().contains("Fire");
        var band = items.find("Choice Band");
        assert band.damagePercent() == 150 && band.damageKind().equals("physical");
        assert items.damageScale("Choice Band", "Fire", false, false) == 1.5 && items.damageScale("Choice Band", "Fire", true, false) == 1;
        assert items.damageScale("Charcoal", "Fire", true, false) == 1.2 && items.damageScale("Charcoal", "Water", true, false) == 1;
        assert items.damageScale("Expert Belt", "Fire", true, true) == 1.2 && items.damageScale("Expert Belt", "Fire", true, false) == 1;
        assert items.damageScale("", "Fire", true, false) == 1 && items.damageScale("Nonsense", "Fire", true, true) == 1;
        assert items.speedScale("Choice Scarf") == 1.5 && items.speedScale("Charcoal") == 1;
        var orb = items.find("Life Orb");
        assert orb.damagePercent() == 130 && orb.selfDamage() == 10 && !orb.consumable();
        assert items.find("Choice Band").choice() && items.find("Choice Scarf").choice() && !items.find("Life Orb").choice();
        assert items.find("Leftovers").regen().percent() == 6 && items.find("Black Sludge").regen().types().contains("poison");
        assert items.find("Rocky Helmet").retaliate() == 16;
        assert items.find("Assault Vest").stat().get("spdef") == 150 && items.find("Assault Vest").noStatus() && !items.find("Choice Band").noStatus();
        assert items.find("Safety Goggles").fieldImmune().contains("sandstorm");
        assert items.find("Damp Rock").fieldExtend().get("rain") == 200 && items.find("Terrain Extender").fieldExtend().size() == 4;

        var sash = items.find("Focus Sash");
        assert sash.sash() && sash.consumable();
        var sitrus = items.find("Sitrus Berry");
        assert sitrus.consumable() && sitrus.when().met(50, "none") && !sitrus.when().met(51, "none");
        assert sitrus.use().size() == 1 && sitrus.use().get(0).kind().equals("heal") && sitrus.use().get(0).delta() == 25;
        var lum = items.find("Lum Berry");
        assert lum.when().met(100, "burn") && !lum.when().met(100, "none") && lum.use().get(0).kind().equals("cure");
        var cheri = items.find("Cheri Berry");
        assert cheri.when().met(100, "paralysis") && !cheri.when().met(100, "burn");
        assert items.find("Liechi Berry").when().met(25, "none") && items.find("Liechi Berry").use().get(0).isStat();

        // Every line in items.txt reads: each item has some rule, and every effect is valid.
        for (String name : items.names())
        {
            var i = items.find(name);
            boolean any = !i.boost().isEmpty() || i.damagePercent() != 100 || i.superPercent() != 100 || !i.stat().isEmpty() || i.speedPercent() != 100
                || i.regen() != null || i.retaliate() > 0 || i.sash() || i.when() != null || !i.fieldImmune().isEmpty() || !i.fieldExtend().isEmpty();
            assert any : name + " has no rule";
            assert !i.text().isEmpty() : name + " has no text";
            assert i.when() == null || !i.use().isEmpty() : name + " fires but does nothing";
        }

        // Damage uses the attacker's item.
        var holder = new BattleMath.Stats(100, 100, "Normal", 100, 100, 50, "", "", "Charcoal");
        var bare = new BattleMath.Stats(100, 100, "Normal");
        var target = new BattleMath.Stats(100, 100, "Normal");
        var ember = new BattleMath.Move(80, "Fire", 100, true);
        int plain = BattleMath.damage(bare, target, ember, 0, 0.5), boosted = BattleMath.damage(holder, target, ember, 0, 0.5);
        assert boosted > plain && boosted <= Math.ceil(plain * 1.2) + 1 : plain + " " + boosted;
        var scaled = holder.holding("Assault Vest", java.util.Map.of("spdef", 150, "atk", 50));
        assert scaled.specialDefense() == 150 && scaled.attack() == 50 && scaled.item().equals("Assault Vest") && scaled.ability().isEmpty();
        assert new BattleStatus().apply(holder).item().equals("Charcoal") : "stages keep the item";

        // Weather rocks lengthen a field.
        var field = new BattleField(BattleData.field());
        field.set("rain", 0, 160);
        assert field.weather(47_000_000_000L) != null && field.weather(48_000_000_000L) == null;
        System.out.println("ItemBookTest OK");
    }
}
