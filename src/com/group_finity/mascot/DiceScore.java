package com.group_finity.mascot;

import java.util.Properties;

/** How the faces of a finished roll are scored and worded, including advantage and a saved bonus. */
final class DiceScore {
    enum Mode { SUM, ADVANTAGE, DISADVANTAGE }

    static final int MAX_BONUS = 10;

    private DiceScore() { }

    static String bonusKey(String imageSet) {
        return "DiceBonus.set." + imageSet;
    }

    static int bonus(Properties settings, String imageSet) {
        try {
            int value = Integer.parseInt(settings.getProperty(bonusKey(imageSet), "0").trim());
            return Math.max(-MAX_BONUS, Math.min(MAX_BONUS, value));
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    static String text(int[] faces, Mode mode, int bonus, int sides) {
        if (mode != Mode.SUM) {
            int kept = faces[0];
            StringBuilder rolled = new StringBuilder();
            for (int face : faces) {
                kept = mode == Mode.ADVANTAGE ? Math.max(kept, face) : Math.min(kept, face);
                rolled.append(rolled.length() == 0 ? "" : ", ").append(face);
            }
            String label = natural(kept, sides);
            if (label == null) label = mode == Mode.ADVANTAGE ? "Advantage" : "Disadvantage";
            return label + " " + (kept + bonus) + " (" + rolled + (bonus == 0 ? ")" : "; " + signed(bonus) + ")");
        }
        int total = 0;
        for (int face : faces) total += face;
        String added = bonus == 0 ? "" : " (" + total + " " + signed(bonus) + ")";
        if (faces.length > 1) return "Total " + (total + bonus) + added;
        String natural = natural(total, sides);
        if (natural == null) return (total + bonus) + added;
        if (bonus != 0) return natural + " " + (total + bonus) + added;
        return total == 20 ? natural : natural + "..";
    }

    /** The d20 call-out for a natural 20 or 1, otherwise null. */
    private static String natural(int face, int sides) {
        if (sides != 20) return null;
        if (face == 20) return "Natural 20!";
        return face == 1 ? "Natural 1." : null;
    }
}
