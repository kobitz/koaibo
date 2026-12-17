package com.group_finity.mascot;

import java.awt.Rectangle;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import com.group_finity.mascot.effect.FieldOverlay;
import com.group_finity.mascot.effect.FieldPainter;

public class BattleFieldTest
{
    private static final long S = 1_000_000_000L;

    public static void main(String[] args)
    {
        FieldBook book = BattleData.field();
        assert book.all().size() == 8 : "all eight shipped fields parse";
        assert book.get("rain").weather() && !book.get("electricterrain").weather();
        assert book.get("sandstorm").chip().percent() == 6 && book.get("sandstorm").chip().exempt().contains("Rock");
        assert FieldBook.keyOf("Electric Terrain").equals("electricterrain");
        assert FieldBook.parse("Bad | sky | seconds: 5").all().isEmpty();

        // Moves reference them as effects.
        var effect = MoveEffect.parse("self.rain").get(0);
        assert effect.isField() && effect.describe().startsWith("Brings Rain for 30 seconds");
        assert MoveEffect.valid("self.mistyterrain") && !MoveEffect.valid("self.hurricane");

        BattleField field = new BattleField(book);
        assert field.idle(0) && field.damageScale("Water", 0) == 1;
        assert field.set("rain", 0) && !field.set("nonsense", 0);
        assert field.damageScale("Water", 10 * S) == 1.5 && field.damageScale("Fire", 10 * S) == 0.5;
        assert field.damageScale("Water", 30 * S) == 1 && field.idle(30 * S) : "expires after 30 seconds";

        // Replacement within a slot, coexistence across slots.
        field.set("rain", 0);
        field.set("sun", 5 * S);
        assert field.damageScale("Fire", 6 * S) == 1.5 && field.weather(6 * S).field().key().equals("sun");
        field.set("electricterrain", 6 * S);
        assert field.damageScale("Electric", 7 * S) == 1.3 && field.damageScale("Fire", 7 * S) == 1.5;
        assert field.blocks("freeze", 7 * S) && field.blocks("sleep", 7 * S) && !field.blocks("burn", 7 * S);
        field.set("mistyterrain", 8 * S);
        assert field.blocks("burn", 9 * S) && field.damageScale("Dragon", 9 * S) == 0.5 && field.damageScale("Electric", 9 * S) == 1;

        // Chip, heal and defense.
        field.clear();
        field.set("sandstorm", 0);
        assert field.chipPercent("Fire", "", S) == 6 && field.chipPercent("Rock", "", S) == 0
            && field.chipPercent("Fire", "Steel", S) == 0;
        field.set("snow", 0);
        assert field.defenseScale("Ice", "", S) == 1.5 && field.defenseScale("Fire", "", S) == 1 && field.chipPercent("Fire", "", S) == 0;
        field.set("grassyterrain", 0);
        assert field.healPercent(S) == 6;

        // Damage through the real formula uses the shared field.
        var attacker = new BattleMath.Stats(100, 100, "Normal");
        var defender = new BattleMath.Stats(100, 100, "Normal");
        var water = new BattleMath.Move(80, "Water", 100, true);
        BattleField.SHARED.clear();
        int plain = BattleMath.damage(attacker, defender, water, 0, 0.5);
        BattleField.SHARED.set("rain", System.nanoTime());
        int rainy = BattleMath.damage(attacker, defender, water, 0, 0.5);
        BattleField.SHARED.clear();
        assert rainy > plain && rainy <= plain * 1.5 + 1 : plain + " -> " + rainy;

        // Terrain line placement: beside the taskbar, or on the screen edge without one.
        Rectangle screen = new Rectangle(0, 0, 1920, 1080);
        assert FieldOverlay.terrainLine(screen, new Insets(0, 0, 40, 0)).equals(new Rectangle(0, 1038, 1920, FieldOverlay.LINE));
        assert FieldOverlay.terrainLine(screen, new Insets(0, 60, 0, 0)).equals(new Rectangle(60, 0, FieldOverlay.LINE, 1080));
        assert FieldOverlay.terrainLine(screen, new Insets(0, 0, 0, 0)).equals(new Rectangle(0, 1078, 1920, FieldOverlay.LINE));

        // Painters draw something and never throw.
        for (String visual : new String[] { "rain", "snow", "sand", "sun", "none" })
        {
            BufferedImage image = new BufferedImage(320, 200, BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            FieldPainter.paintWeather(g, 320, 200, 1234, 0x3A6FB0, visual);
            g.dispose();
            boolean any = false;
            for (int y = 0; y < 200 && !any; y++) for (int x = 0; x < 320 && !any; x++) any = (image.getRGB(x, y) >>> 24) != 0;
            assert any == !visual.equals("none") : visual;
        }
        BufferedImage strip = new BufferedImage(200, 40, BufferedImage.TYPE_INT_ARGB);
        var g = strip.createGraphics();
        FieldPainter.paintTerrain(g, 200, 40, 0, 0xF5D030);
        g.dispose();
        assert (strip.getRGB(5, 5) >>> 24) >= 70;
        BufferedImage line = new BufferedImage(200, 2, BufferedImage.TYPE_INT_ARGB);
        g = line.createGraphics();
        FieldPainter.paintTerrain(g, 200, 2, 0, 0xF5D030);
        g.dispose();
        assert (line.getRGB(5, 1) >>> 24) >= 170 : "a thin line is stronger than the tint";
        // Every shipped terrain effect reads its sprite from img/moves and draws something at some point in time.
        for (String key : new String[] { "electricterrain", "grassyterrain", "mistyterrain", "psychicterrain" })
        {
            var fx = BattleData.field().get(key).effect();
            var sprite = BattleData.icon(fx.sprite());
            assert fx != null && sprite != null : key;
            boolean drew = false;
            for (long t = 0; t < 20000 && !drew; t += 500)
            {
                BufferedImage image = new BufferedImage(400, 240, BufferedImage.TYPE_INT_ARGB);
                var eg = image.createGraphics();
                FieldPainter.paintTerrainEffect(eg, 400, 240, t, fx, sprite, java.util.List.of(new java.awt.Point(200, 120)));
                eg.dispose();
                for (int y = 0; y < 240 && !drew; y++) for (int x = 0; x < 400 && !drew; x++) drew = (image.getRGB(x, y) >>> 24) != 0;
            }
            assert drew : key;
        }
        var blink = BattleData.field().get("psychicterrain").effect();
        BufferedImage empty = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        var eg = empty.createGraphics();
        FieldPainter.paintTerrainEffect(eg, 100, 100, 1000, blink, BattleData.icon(blink.sprite()), java.util.List.of());
        eg.dispose();
        assert (empty.getRGB(50, 50) >>> 24) == 0 : "mascot-anchored effects need a mascot";
        var custom = FieldBook.parse("Dust | terrain | sprite: a.png | motion: travel | rate: 3 | life: 2 | size: 50 20 | alpha: 40 | frames: 3 | speed: 90 | range: 10 30").get("dust").effect();
        assert custom.motion().equals("travel") && custom.rate() == 3 && custom.life() == 2 && custom.minSize() == 20
            && custom.maxSize() == 50 && custom.alpha() == 40 && custom.frames() == 3 && custom.speed() == 90 && custom.maxRange() == 30;
        assert FieldBook.parse("Plain | terrain | color: #112233").get("plain").effect() == null;
        assert FieldBook.parse("Odd | terrain | sprite: a.png | motion: warp").get("odd").effect().motion().equals("grow");
        var tinted = FieldBook.parse("Fog | weather | color: #102030 | tint: #A0B0C0 | screen: 7 | mascots: 15").get("fog");
        assert tinted.tint() == 0xA0B0C0 && tinted.screen() == 7 && tinted.mascots() == 15;
        var hazy = FieldBook.parse("Haze | weather | color: #102030").get("haze");
        assert hazy.tint() == 0x102030 && hazy.screen() == 0 && hazy.mascots() == 0 : "no tint unless asked";
        var wash = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        var wg = wash.createGraphics();
        FieldPainter.paintWash(wg, 10, 10, 0xB08850, 0);
        assert (wash.getRGB(1, 1) >>> 24) == 0;
        FieldPainter.paintWash(wg, 10, 10, 0xB08850, 6);
        wg.dispose();
        assert (wash.getRGB(1, 1) >>> 24) == 15;
        var shipped = BattleData.field();
        assert shipped.get("rain").mascots() > 0 && shipped.get("sandstorm").screen() > 0;
        assert shipped.get("psychicterrain").effect().motion().equals("blink");
        // Grass sways in waves: close neighbours move together, distant ones need not, and everything stays in range.
        double closest = 0, spread = 0;
        for (long t = 0; t < 20000; t += 137)
            for (int x = 0; x < 1900; x += 97)
            {
                double a = FieldPainter.wave(x, t, 0.5), b = FieldPainter.wave(x + 3, t, 0.5);
                assert Math.abs(a) <= 1 && Math.abs(b) <= 1;
                closest = Math.max(closest, Math.abs(a - b));
                spread = Math.max(spread, Math.abs(a - FieldPainter.wave(x + 400, t, 0.5)));
            }
        assert closest < 0.25 : "neighbouring blades sway together: " + closest;
        assert spread > 0.8 : "far apart blades differ, so there are visible waves: " + spread;
        // Floor effects get a thin strip of window, not the whole monitor.
        var grassFx = BattleData.field().get("grassyterrain").effect();
        assert FieldPainter.stripHeight(grassFx, 1000) < 80 && FieldPainter.stripHeight(grassFx, 30) == 30;
        var mistFx = BattleData.field().get("mistyterrain").effect();
        assert mistFx.maxSize() == 570 && mistFx.alpha() == 36;
        assert FieldPainter.stripHeight(mistFx, 1000) == 10 + FieldPainter.MIST_BAND + mistFx.maxSize() + 6;
        assert FieldPainter.stripHeight(BattleData.field().get("psychicterrain").effect(), 1000) == 1000;
        // Per-field frame rate and the "anything drawn" report that lets empty frames be skipped.
        assert FieldBook.parse("Fast | weather | color: #102030 | fps: 30").get("fast").fps() == 30;
        assert FieldBook.parse("Slow | weather | color: #102030 | fps: 99").get("slow").fps() == 30 : "clamped";
        assert FieldBook.parse("Calm | weather | color: #102030").get("calm").fps() == 0 : "0 means use the setting";
        var quiet = new BufferedImage(100, 60, BufferedImage.TYPE_INT_ARGB);
        var qg = quiet.createGraphics();
        var eyes = BattleData.field().get("psychicterrain").effect();
        boolean everDrew = false, everBlank = false;
        for (long t = 0; t < 20000; t += 50)
        {
            everDrew |= FieldPainter.paintTerrainEffect(qg, 100, 60, t, eyes, BattleData.icon(eyes.sprite()), java.util.List.of(new java.awt.Point(50, 30)));
            everBlank |= !FieldPainter.paintTerrainEffect(qg, 100, 60, t, eyes, BattleData.icon(eyes.sprite()), java.util.List.of());
        }
        qg.dispose();
        assert everDrew && everBlank : "no mascots means nothing to draw, so empty frames can be skipped";
        System.out.println("BattleFieldTest OK");
    }
}
