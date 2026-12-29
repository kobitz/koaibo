package com.group_finity.mascot;

/** Per-instance launch bonus. Independent of HP, movement speed and mouse gestures. */
public final class Knockback {
    /** Velocities at scale 1, before applying the target's accumulated percentage. */
    public record Profile(double x, double y, int gain) {
        public static final Profile NONE = new Profile(0, 0, 0);
        public static final Profile HOP = new Profile(15, -15, 5);
        public static final Profile STUMBLE = new Profile(8, -6, 3);

        public Profile {
            x = Double.isFinite(x) ? Math.max(-256, Math.min(256, x)) : 0;
            y = Double.isFinite(y) ? Math.max(-256, Math.min(256, y)) : 0;
            gain = Math.max(0, Math.min(MAX, gain));
        }

        static Profile forMove(int power, boolean status) {
            if (status) return NONE;
            if (power <= 0) return HOP;
            double speed = HOP.x * power / 50.0;
            return new Profile(speed, -speed, power);
        }

        public boolean launches() { return x != 0 || y != 0; }
    }

    static final int MAX = 999;
    private volatile int percent;

    int percent() { return percent; }
    double multiplier() { return 1.0 + Math.min(200, percent) / 100.0; }

    void add(int points) {
        percent += Math.max(0, Math.min(MAX - percent, points));
    }

    void reset() { percent = 0; }

    void restore(String saved) {
        if (saved == null) return;
        try { percent = Math.max(0, Math.min(MAX, Integer.parseInt(saved))); }
        catch (NumberFormatException ignored) { percent = 0; }
    }

    // Bound the per-pixel collision sweep even for extreme pack expressions and scales.
    double velocity(double base, double scale) {
        double value = base * scale * multiplier();
        return Double.isFinite(value) ? Math.max(-256, Math.min(256, value)) : 0;
    }
}
