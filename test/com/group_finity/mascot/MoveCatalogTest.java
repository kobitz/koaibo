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
        assert MoveCatalog.orbStem(new MoveCatalog.Spec("X", "Mystery", "Special", 1, 100, "orb", Map.of()), colors).equals("orb_base");

        for (String style : List.of("beam", "orb", "area", "contact")) {
            var custom = MoveCatalog.parse("Test | Bug | Physical | 80 | 100 | " + style + " | kbx=2, kby=-30, kbdamage=17");
            String xml = MoveCatalog.actionsXml(custom, colors);
            String prefix = style.equals("beam") ? "BeamHit" : "Force";
            assert xml.contains(prefix + "KnockbackX=\"2\"") && xml.contains(prefix + "KnockbackY=\"-30\"");
            assert xml.contains(prefix + "KBDamage=\"17\"");
        }
        assert MoveCatalog.parse("Test | Bug | Physical | 80 | 100 | orb | kbx=NaN").isEmpty();
        assert MoveCatalog.parse("Test | Bug | Physical | 80 | 100 | orb | kbdamage=-5").isEmpty();
        String actions = MoveCatalog.actionsXml(specs, colors);
        assert actions.contains("MoveProjectile") && (actions.contains("/orb_fire_2.png") || actions.contains("/fire3.png"));
        assert actions.contains("BeamAttack") && actions.contains("BeamColor=\"#112233\"") && actions.contains("BeamHitPower=\"90\"");
        assert MoveCatalog.behaviorsXml(specs).contains("Name=\"Zap\"");

        // The shipped catalog has the four starter moves, their sprites exist, and a shared move resolves to MoveInfo.
        var shipped = MoveCatalog.parse(BattleData.read("moves.txt"));
        assert shipped.stream().map(MoveCatalog.Spec::name).toList().containsAll(List.of("Ember", "Tackle", "Water Gun", "Thunderbolt"));
        var shippedColors = MoveCatalog.parseColors(BattleData.read("type-colors.txt"));
        com.group_finity.mascot.image.SpriteTint.setColors(shippedColors);
        for (var spec : shipped)
            if (!spec.style().equals("beam") && !spec.style().equals("substitute"))
                for (int frame = 0; frame < 3; frame++)
                {
                    String stem = MoveCatalog.orbStem(spec, shippedColors) + "_" + frame;
                    assert java.nio.file.Files.isRegularFile(java.nio.file.Path.of("img", "moves", stem + ".png"))
                        || com.group_finity.mascot.image.SpriteTint.virtual(stem) != null : spec;
                }
        var seen = new java.util.HashSet<String>();
        for (var spec : shipped)
        {
            assert seen.add(spec.name().toLowerCase(java.util.Locale.ROOT)) : "duplicate move " + spec.name();
            assert BattleData.chart().names().stream().anyMatch(t -> t.equalsIgnoreCase(spec.type())) : "unknown type on " + spec.name();
            assert (spec.power() == 0) == spec.category().equals("Status") : spec.name();
            assert MoveEffect.valid(spec.options().get("effect")) : spec.name();
            for (String key : List.of("sprite", "tailsprite")) {
                if (spec.options().containsKey(key))
                    assert !MoveCatalog.spritesFor(spec.options().get(key)).isEmpty()
                        || com.group_finity.mascot.image.SpriteTint.virtual(spec.options().get(key) + "_0") != null : spec;
            }
            assert !spec.style().equals("self") || spec.options().get("effect").contains("self.") : spec.name();
        }
        assert shipped.size() == java.nio.file.Files.readAllLines(java.nio.file.Path.of("img", "moves", "conf", "moves.txt")).stream()
            .filter(l -> !l.isBlank() && !l.startsWith("#")).count() : "a moves.txt line was skipped";
        assert shipped.stream().filter(sp -> sp.name().equals("Ember")).findFirst().get().options().get("effect").equals("burn:10");
        assert shipped.stream().anyMatch(sp -> sp.name().equals("Double Hit") && sp.options().get("effect").equals("hits+2"));
        assert shipped.stream().anyMatch(sp -> sp.name().equals("Bullet Seed") && sp.options().get("effect").equals("multihit"));
        assert shipped.stream().anyMatch(sp -> sp.name().equals("Flare Blitz") && sp.options().get("effect").equals("burn:10/recoil+3"));
        assert MoveCatalog.parse("Bad | Fire | Status | 0 | 100 | orb | effect=multihit").isEmpty();
        assert MoveInfo.from("Double Hit", Map.of("ForceEffects", "hits+2/recoil+3")).effectText()
            .equals("Hits 2 times; User takes 1/3 of damage dealt as recoil");
        assert shipped.stream().anyMatch(sp -> sp.name().equals("Surf") && sp.style().equals("area"));
        assert MoveCatalog.actionsXml(shipped, shippedColors).contains("ForceTarget=\"Area\" ForceRange=\"150\"");
        assert MoveCatalog.parse("Bad | Water | Special | 90 | 100 | area | radius=0").isEmpty();
        var edge = new java.awt.Rectangle(3, 4, 8, 8);
        assert ForcedInteractions.withinRadius(edge, 0, 0, 5);
        assert !ForcedInteractions.withinRadius(edge, 0, 0, 4);
        var substitute = shipped.stream().filter(sp -> sp.name().equals("Substitute")).findFirst().orElseThrow();
        String substituteXml = MoveCatalog.actionsXml(List.of(substitute), shippedColors);
        assert substituteXml.contains("ForceSubstitute=\"true\"") && !substituteXml.contains("ForceSelf=");
        assert SubstituteRetreat.away(100, 200, -1) == -1;
        assert SubstituteRetreat.away(200, 100, 1) == 1;
        var wave = shipped.stream().filter(sp -> sp.name().equals("Thunder Wave")).findFirst().get();
        assert wave.category().equals("Status") && wave.options().get("effect").equals("paralysis");
        var actionsXml = MoveCatalog.actionsXml(shipped, shippedColors);
        assert actionsXml.contains("ForceEffects=\"paralysis\"") && actionsXml.contains("ForceSelf=\"true\"") && actionsXml.contains("BeamHitEffects=\"paralysis:10\"");
        var ranged = MoveCatalog.parse("A | Fire | Special | 40 | 100 | orb | range=300\nB | Normal | Physical | 40 | 100 | contact\nC | Water | Special | 90 | 100 | area | radius=150\nD | Fire | Special | 40 | 100 | beam");
        assert MoveCatalog.rangeOf(ranged.get(0)) == 300 && MoveCatalog.rangeOf(ranged.get(1)) == 300 && MoveCatalog.rangeOf(ranged.get(2)) == 500 && MoveCatalog.rangeOf(ranged.get(3)) == 1000;
        var priority = MoveCatalog.parse("""
            Quick | Normal | Physical | 40 | 100 | contact | priority=+1
            Bowling | Normal | Physical | 40 | 100 | orb | range=200,priority=2
            Flash | Normal | Special | 40 | 100 | beam | range=0,priority=3
            Slow | Normal | Physical | 40 | 100 | contact | priority=-1
            """);
        assert priority.size() == 4;
        assert MoveCatalog.rangeOf(priority.get(0)) == 600;
        assert MoveCatalog.rangeOf(priority.get(1)) == 600;
        assert MoveCatalog.rangeOf(priority.get(2)) == 0;
        assert MoveCatalog.rangeOf(priority.get(3)) == 300;
        assert MoveCatalog.parse("Bad | Fire | Physical | 40 | 100 | contact | priority=fast").isEmpty();
        assert shipped.stream().anyMatch(sp -> sp.name().equals("Extreme Speed") && MoveCatalog.rangeOf(sp) == 900);
        assert MoveCatalog.parse("Bad | Fire | Special | 40 | 100 | orb | range=9000").isEmpty();
        String rangedXml = MoveCatalog.actionsXml(ranged, shippedColors);
        assert rangedXml.contains("MoveRange=\"300\"") && rangedXml.contains("ForceFollow=\"true\"");
        assert rangedXml.contains("MoveRange=\"1000\" MoveStyle=\"beam\"");
        assert rangedXml.contains("MoveBurst=\"C#burst\"") && rangedXml.contains("Name=\"C#burst\"") && rangedXml.contains("/ring_water_5.png");
        assert MoveCatalog.behaviorsXml(ranged).contains("Name=\"C#burst\"");
        for (var spec : shipped) if (spec.style().equals("area"))
            for (int frame = 0; frame < 6; frame++)
                assert com.group_finity.mascot.image.SpriteTint.virtual(MoveCatalog.ringStem(spec, shippedColors) + "_" + frame) != null : spec;
        var bolts = MoveCatalog.parse("Bolt | Electric | Special | 90 | 100 | beam | beam=lightning\nStrike | Electric | Special | 110 | 70 | beam | beam=lightning,from=sky\nRod | Normal | Status | 0 | 100 | orb | effect=pass,sprite=baton");
        assert bolts.size() == 3;
        String boltXml = MoveCatalog.actionsXml(bolts, shippedColors);
        assert boltXml.contains("BeamStyle=\"Lightning\"") && boltXml.contains("BeamOrigin=\"Sky\" BeamHitZone=\"Impact\"");
        assert boltXml.contains("Image=\"/baton.png\"");
        assert MoveCatalog.parse("Bad | Fire | Special | 40 | 100 | orb | beam=lightning").isEmpty();
        assert MoveCatalog.parse("Bad | Fire | Special | 40 | 100 | beam | from=moon").isEmpty();
        assert MoveCatalog.parse("Bad | Water | Special | 40 | 100 | orb | from=sky,reverse=yes").isEmpty();
        assert MoveCatalog.parse("Bad | Water | Special | 40 | 100 | orb | center=self").isEmpty();
        assert MoveCatalog.parse("Bad | Fire | Special | 40 | 100 | area | from=sky,center=self").isEmpty();
        var byName = new java.util.HashMap<String, MoveCatalog.Spec>();
        shipped.forEach(spec -> byName.put(spec.name(), spec));
        assert byName.get("Aura Sphere").style().equals("orb");
        assert byName.get("Water Gun").options().get("stream").equals("0.6");
        assert byName.get("Ice Beam").style().equals("beam");
        assert byName.get("Earthquake").options().get("center").equals("self");
        assert byName.get("Rock Slide").options().get("from").equals("sky");
        assert byName.get("Draining Kiss").options().get("reverse").equals("yes");
        assert byName.get("Thunder Punch").options().get("sprite").equals("hit_fist");
        var slash = List.of(byName.get("Slash"));
        var slashXml = MoveCatalog.actionsXml(slash, shippedColors);
        assert slashXml.contains("MoveImpact=\"#impact-slash\"") && slashXml.contains("/impact_slash_7.png");
        assert MoveCatalog.behaviorsXml(slash).contains("Name=\"#impact-slash\"");
        var twisterXml = MoveCatalog.actionsXml(List.of(byName.get("Twister")), shippedColors);
        assert twisterXml.contains("Name=\"Twister#burst\"") && twisterXml.contains("/impact_twister_11.png");
        assert twisterXml.contains("ForceTarget=\"Area\"") && !twisterXml.contains("/ring_dragon_0.png");
        assert MoveCatalog.parse("Bad | Fire | Special | 40 | 100 | beam | impact=slash").isEmpty();
        assert byName.get("Bonemerang").options().get("sprite").equals("shot_bone");
        assert MoveCatalog.actionsXml(List.of(byName.get("Bonemerang")), shippedColors).contains("MoveReturn=\"true\"");
        assert MoveCatalog.actionsXml(List.of(byName.get("Earthquake")), shippedColors).contains("MoveCenterSelf=\"true\"");
        assert MoveCatalog.actionsXml(List.of(byName.get("Rock Slide")), shippedColors).contains("MoveFromSky=\"true\"");
        assert shipped.stream().anyMatch(sp -> sp.name().equals("Baton Pass") && sp.options().get("effect").equals("pass"));
        assert MoveCatalog.parse("Bad | Fire | Status | 0 | 100 | orb | effect=wobble\nBad2 | Fire | Special | 0 | 100 | orb\nBad3 | Fire | Special | 40 | 100 | self | effect=self.atk+1\n").isEmpty();
        for (String type : BattleData.chart().names())
            assert shippedColors.containsKey(type.toLowerCase(java.util.Locale.ROOT)) : "no colour for type " + type;
        System.out.println("MoveCatalogTest OK");
    }
}
