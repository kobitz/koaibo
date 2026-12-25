package com.group_finity.mascot.dice;

import java.awt.Color;

/**
 * How a die looks. A null colour means "use the die's own" (face) or "pick one that reads" (edge, number).
 * The texture is fixed to the faces; the effect is animated on top of it.
 */
public record DiceTheme(String id, String name, Color color, Color accent, Color edge, double edgeWidth,
                        Color number, Color outline, Color glow, String texture, Effect effect) {

    public enum Effect { NONE, COSMIC, BLACKHOLE, DEMONIC, DIVINE, MYSTIC }

    public boolean animated() { return effect != Effect.NONE; }
}
