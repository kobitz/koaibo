package com.group_finity.mascot.dice;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.Properties;

public final class DiceThemeTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        var s = new Properties();
        check(DiceThemes.select(s, "dice-d20", 20, 20) == null, "no settings, no theme");
        s.setProperty("DiceTheme", "dragon");
        s.setProperty("DiceTheme.roll.max", "divine");
        s.setProperty("DiceTheme.roll.1", "demonic");
        check("dragon".equals(DiceThemes.select(s, "dice-d20", 20, 0)), "moving die wears the set");
        check("dragon".equals(DiceThemes.select(s, "dice-d20", 20, 7)), "ordinary roll keeps it");
        check("divine".equals(DiceThemes.select(s, "dice-d20", 20, 20)), "highest roll swaps");
        check("divine".equals(DiceThemes.select(s, "dice-d6", 6, 6)), "highest follows the die");
        check("demonic".equals(DiceThemes.select(s, "dice-d20", 20, 1)), "a 1 swaps");
        s.setProperty("DiceTheme.set.dice-d6", "cosmic");
        s.setProperty("DiceTheme.set.dice-d6.roll.3", "mystic");
        check("cosmic".equals(DiceThemes.select(s, "dice-d6", 6, 2)), "die type beats all dice");
        check("mystic".equals(DiceThemes.select(s, "dice-d6", 6, 3)), "single number");
        check("demonic".equals(DiceThemes.select(s, "dice-d6", 6, 1)), "roll choice beats everyday theme");

        var user = new Properties();
        user.setProperty("shop.color", "#C8102E");
        user.setProperty("shop.edgeWidth", "99");
        user.setProperty("shop.effect", "nonsense");
        user.setProperty("dragon.color", "#00FF00");
        var themes = DiceThemes.load(user);
        check(themes.get("shop").color().equals(new Color(0xC8102E)) && themes.get("shop").edgeWidth() == 3,
            "user theme parsed and clamped");
        check(themes.get("shop").effect() == DiceTheme.Effect.NONE, "bad effect ignored");
        check(themes.get("dragon").color().equals(Color.GREEN) && themes.get("dragon").texture().equals("scales"),
            "one line overrides one value");

        for (int sides : new int[] {4, 6, 8, 10, 12, 20}) {
            var solid = Polyhedron.of(sides);
            double[] r = {1, 0, 0, 0, 0.92, -0.39, 0, 0.39, 0.92};
            Color base = DieRenderer.defaultColor(sides);
            BufferedImage plain = DieRenderer.render(solid, r, 64, base, 1);
            check(same(plain, DieRenderer.render(solid, r, 64, base, 1, false, null, 5)), "null theme unchanged");
            for (DiceTheme theme : themes.values()) {
                BufferedImage a = DieRenderer.render(solid, r, 64, base, 1, false, theme, 0);
                BufferedImage b = DieRenderer.render(solid, r, 64, base, 1, false, theme, 0.7);
                check(theme.animated() != same(a, b), theme.id() + " d" + sides + " animates only with an effect");
                check(covered(a) > covered(plain) * 0.95, theme.id() + " d" + sides + " draws a die");
            }
        }
    }

    private static boolean same(BufferedImage a, BufferedImage b) {
        for (int y = 0; y < a.getHeight(); y++)
            for (int x = 0; x < a.getWidth(); x++)
                if (a.getRGB(x, y) != b.getRGB(x, y)) return false;
        return true;
    }

    private static int covered(BufferedImage a) {
        int n = 0;
        for (int y = 0; y < a.getHeight(); y++)
            for (int x = 0; x < a.getWidth(); x++)
                if ((a.getRGB(x, y) >>> 24) > 200) n++;
        return n;
    }
}
