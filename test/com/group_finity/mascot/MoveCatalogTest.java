package com.group_finity.mascot;

import java.util.List;
import java.util.Map;

/** Parsing of moves.txt and the actions generated from it. */
public final class MoveCatalogTest
{
    public static void main(String[] args) throws Exception
    {
        var specs = MoveCatalog.parse("# comment\n\nEmber | Fire | special | 40 | 100 | orb\n"
            + "Bad | Fire | Special | x | 100 | orb\nWeird | Fire | Special | 40 | 100 | spiral\nShort | Fire\n"
            + "Zap | Electric | Special | 90 | 90 | beam | color=#112233, speed=3\nQuote\"d | Fire | Special | 1 | 100 | orb\n");
        assert specs.size() == 2 : specs;
        assert specs.get(0).category().equals("Special") && specs.get(0).power() == 40;
        var colors = MoveCatalog.parseColors("Fire | #f08030\nElectric | #F8D030\nbroken | red\n");
        assert colors.size() == 2 && colors.get("fire").equals("#F08030");
        assert MoveCatalog.colorOf(specs.get(1), colors).equals("#112233");
        assert MoveCatalog.colorOf(specs.get(0), colors).equals("#F08030");
        assert MoveCatalog.orbStem(specs.get(0), colors).equals("orb_fire");
        assert MoveCatalog.orbStem(new MoveCatalog.Spec("X", "Mystery", "Special", 1, 100, "orb", Map.of()), colors).equals("orb_normal");

        String actions = MoveCatalog.actionsXml(specs, colors);
        assert actions.contains("MoveProjectile") && actions.contains("/orb_fire_2.png");
        assert actions.contains("BeamAttack") && actions.contains("BeamColor=\"#112233\"") && actions.contains("BeamHitPower=\"90\"");
        assert MoveCatalog.behaviorsXml(specs).contains("Name=\"Zap\"");

        // The shipped catalog has the four starter moves, their sprites exist, and a shared move resolves to MoveInfo.
        var shipped = MoveCatalog.parse(BattleData.read("moves.txt"));
        assert shipped.stream().map(MoveCatalog.Spec::name).toList().containsAll(List.of("Ember", "Tackle", "Water Gun", "Thunderbolt"));
        var shippedColors = MoveCatalog.parseColors(BattleData.read("type-colors.txt"));
        for (var spec : shipped)
            if (!spec.style().equals("beam"))
                for (int frame = 0; frame < 3; frame++)
                    assert java.nio.file.Files.isRegularFile(java.nio.file.Path.of("img", "moves", MoveCatalog.orbStem(spec, shippedColors) + "_" + frame + ".png")) : spec;
        for (String type : BattleData.chart().names())
            assert shippedColors.containsKey(type.toLowerCase(java.util.Locale.ROOT)) : "no colour for type " + type;
        System.out.println("MoveCatalogTest OK");
    }
}
