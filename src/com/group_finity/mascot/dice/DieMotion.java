package com.group_finity.mascot.dice;

import java.util.Random;

/**
 * Orientation of a tumbling die. Row-major 3x3 rotation r maps model to screen (x right, y down, z toward the viewer).
 * Rolling spins it about a changing axis; settling turns the face nearest the viewer square-on and upright.
 */
public final class DieMotion {
    public final Polyhedron solid;
    public final double[] r = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    public final double[] w = new double[3];      // angular velocity, radians per tick, screen axes
    private final Random random;

    private double[] from;
    private double[] axis;
    private double angle;
    private int settleTick = -1;
    public static final int SETTLE_TICKS = 14;

    public DieMotion(Polyhedron solid, Random random) {
        this.solid = solid;
        this.random = random;
        scramble();
    }

    /** A uniformly random orientation. */
    public void scramble() {
        double[] q = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
        double l = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        fromQuat(q[0] / l, q[1] / l, q[2] / l, q[3] / l, r);
    }

    /** Tumbling kick from an impact or throw: a random axis, faster for harder hits. */
    public void kick(double speed, double radius) {
        double[] a = Polyhedron.norm(new double[] {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()});
        double mag = Math.min(0.9, 0.08 + speed / Math.max(1, radius) * 0.7);
        for (int i = 0; i < 3; i++) w[i] = a[i] * mag;
    }

    public boolean settling() { return settleTick >= 0; }

    /** 0 while tumbling, rising to 1 as the die comes to rest: how far the numbers have turned upright. */
    public double uprightBlend() { return settleTick < 0 ? 0 : Math.min(1, settleTick / (double) SETTLE_TICKS); }

    public void cancelSettle() { settleTick = -1; }

    /** Free tumbling for one tick; damping is per tick. A roll along the floor adds spin about the view axis. */
    public void tumble(double damping, double rollSpin) {
        w[2] += rollSpin;
        for (int i = 0; i < 3; i++) w[i] *= damping;
        double m = Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]);
        if (m > 1e-9) apply(rot(new double[] {w[0] / m, w[1] / m, w[2] / m}, m), r);
        orthonormalize(r);
    }

    public double spinSpeed() { return Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]); }

    /** Camera pitch: we look slightly down on the die so its top face shows. */
    public static final double PITCH = Math.toRadians(-20);

    /** The orientation as the camera sees it (what the renderer draws). */
    public double[] view() { return mul(rot(new double[] {1, 0, 0}, PITCH), r); }

    /** The face that ended up on the floor, from the current orientation. */
    public int faceOnFloor() {
        int best = 0;
        double by = -2;
        for (int i = 0; i < solid.faces.length; i++) {
            double y = rotated(solid.normals[i])[1];   // +y is down
            if (y > by) { by = y; best = i; }
        }
        return best;
    }

    /**
     * Begins coming to rest on the face that is lowest now, the way a real die would, turned about the vertical so the
     * best side face looks toward the viewer with its number as upright as it can be. Returns the face that reads as
     * the result.
     */
    public int settleResting() {
        int floor = faceOnFloor();
        double[] down = {0, 1, 0};
        double[] r1 = mul(between(rotated(solid.normals[floor]), down), r);
        double[] pitch = rot(new double[] {1, 0, 0}, PITCH);
        double[] best = null;
        int bestFace = -1;
        double bestScore = -1e9;
        for (int f = 0; f < solid.faces.length; f++) {
            if (f == floor) continue;
            double[] n1 = mul3(r1, solid.normals[f]);
            double hx = n1[0], hz = n1[2];
            if (Math.hypot(hx, hz) < 0.3) continue;       // a face lying nearly flat cannot face the viewer
            double[] r2 = mul(rot(new double[] {0, 1, 0}, -Math.atan2(hx, hz)), r1);
            double[] nv = mul3(mul(pitch, r2), solid.normals[f]);
            double score = nv[2];                          // faces the viewer
            if (score > bestScore) { bestScore = score; best = r2; bestFace = f; }
        }
        double[] rel = mul(best, transpose(r));
        double[] q = toQuat(rel);
        if (q[0] < 0) for (int i = 0; i < 4; i++) q[i] = -q[i];
        double sin = Math.sqrt(q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        angle = 2 * Math.atan2(sin, q[0]);
        axis = sin < 1e-9 ? new double[] {0, 0, 1} : new double[] {q[1] / sin, q[2] / sin, q[3] / sin};
        from = r.clone();
        settleTick = 0;
        java.util.Arrays.fill(w, 0);
        return bestFace;
    }

    /** Shortest rotation taking unit vector a to unit vector b. */
    static double[] between(double[] a, double[] b) {
        double[] ax = Polyhedron.cross(a, b);
        double len = Math.sqrt(Polyhedron.dot(ax, ax)), d = Polyhedron.dot(a, b);
        if (len < 1e-9) {
            if (d > 0) return new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1};
            double[] p = Polyhedron.norm(Polyhedron.cross(a, Math.abs(a[0]) < 0.9 ? new double[] {1, 0, 0} : new double[] {0, 1, 0}));
            return rot(p, Math.PI);
        }
        return rot(Polyhedron.scale(ax, 1 / len), Math.atan2(len, d));
    }

    static double[] mul3(double[] m, double[] p) {
        return new double[] {m[0] * p[0] + m[1] * p[1] + m[2] * p[2], m[3] * p[0] + m[4] * p[1] + m[5] * p[2],
            m[6] * p[0] + m[7] * p[1] + m[8] * p[2]};
    }

    /** One step of the settle; returns true on the tick it lands. */
    public boolean settleStep() {
        if (settleTick < 0) return false;
        settleTick++;
        double t = Math.min(1, settleTick / (double) SETTLE_TICKS);
        double eased = t * t * (3 - 2 * t);
        System.arraycopy(mul(rot(axis, angle * eased), from), 0, r, 0, 9);
        orthonormalize(r);
        return settleTick >= SETTLE_TICKS;
    }

    public double[] rotated(double[] p) {
        return new double[] {r[0] * p[0] + r[1] * p[1] + r[2] * p[2], r[3] * p[0] + r[4] * p[1] + r[5] * p[2],
            r[6] * p[0] + r[7] * p[1] + r[8] * p[2]};
    }

    // --- 3x3 helpers (row-major) ---

    static double[] rot(double[] a, double th) {
        double c = Math.cos(th), s = Math.sin(th), t = 1 - c, x = a[0], y = a[1], z = a[2];
        return new double[] {t * x * x + c, t * x * y - s * z, t * x * z + s * y,
            t * x * y + s * z, t * y * y + c, t * y * z - s * x,
            t * x * z - s * y, t * y * z + s * x, t * z * z + c};
    }

    static double[] mul(double[] a, double[] b) {
        double[] o = new double[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++)
            o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
        return o;
    }

    static double[] transpose(double[] a) { return new double[] {a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8]}; }

    private static void apply(double[] rotation, double[] target) { System.arraycopy(mul(rotation, target), 0, target, 0, 9); }

    static void orthonormalize(double[] m) {
        double[] a = Polyhedron.norm(new double[] {m[0], m[1], m[2]});
        double[] b = {m[3], m[4], m[5]};
        b = Polyhedron.norm(Polyhedron.sub(b, Polyhedron.scale(a, Polyhedron.dot(a, b))));
        double[] c = Polyhedron.cross(a, b);
        System.arraycopy(a, 0, m, 0, 3);
        System.arraycopy(b, 0, m, 3, 3);
        System.arraycopy(c, 0, m, 6, 3);
    }

    static double[] toQuat(double[] m) {
        double tr = m[0] + m[4] + m[8];
        double w, x, y, z;
        if (tr > 0) {
            double s = Math.sqrt(tr + 1) * 2;
            w = s / 4; x = (m[7] - m[5]) / s; y = (m[2] - m[6]) / s; z = (m[3] - m[1]) / s;
        } else if (m[0] > m[4] && m[0] > m[8]) {
            double s = Math.sqrt(1 + m[0] - m[4] - m[8]) * 2;
            w = (m[7] - m[5]) / s; x = s / 4; y = (m[1] + m[3]) / s; z = (m[2] + m[6]) / s;
        } else if (m[4] > m[8]) {
            double s = Math.sqrt(1 + m[4] - m[0] - m[8]) * 2;
            w = (m[2] - m[6]) / s; x = (m[1] + m[3]) / s; y = s / 4; z = (m[5] + m[7]) / s;
        } else {
            double s = Math.sqrt(1 + m[8] - m[0] - m[4]) * 2;
            w = (m[3] - m[1]) / s; x = (m[2] + m[6]) / s; y = (m[5] + m[7]) / s; z = s / 4;
        }
        return new double[] {w, x, y, z};
    }

    static void fromQuat(double w, double x, double y, double z, double[] m) {
        m[0] = 1 - 2 * (y * y + z * z); m[1] = 2 * (x * y - z * w); m[2] = 2 * (x * z + y * w);
        m[3] = 2 * (x * y + z * w); m[4] = 1 - 2 * (x * x + z * z); m[5] = 2 * (y * z - x * w);
        m[6] = 2 * (x * z - y * w); m[7] = 2 * (y * z + x * w); m[8] = 1 - 2 * (x * x + y * y);
    }
}
