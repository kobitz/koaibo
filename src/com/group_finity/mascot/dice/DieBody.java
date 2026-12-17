package com.group_finity.mascot.dice;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import com.group_finity.mascot.action.BallPhysics;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.WindowSurface;

/**
 * A rigid polyhedron under gravity in 3D, seen side-on: x is right, y is down, z is toward the viewer. Its corners
 * collide with the floor, walls, ceiling and window boxes, with restitution and friction, so it tumbles, topples off
 * corners and edges, and comes to rest on a face by itself. Nothing here steers it toward a result.
 * Units are pixels and ticks.
 */
public final class DieBody {
    /** What the die can hit. Floors come from the environment's landing rule (visibility and all). */
    public interface Arena {
        int floor(int x, int lowY, int highY);
        int left();
        int right();
        int ceiling();
        /** Window sides and undersides are solid where exposed. Their tops come from floor(). */
        default List<Area> windows() { return List.of(); }
    }

    private static final int SUBSTEPS = 8;
    private static final double DT = 1.0 / SUBSTEPS;
    private static final double MAX_STACK_FALL_SPEED = 16;

    public final Polyhedron solid;
    public final double radius;            // circumradius in pixels
    public final double[] p = new double[3];
    public final double[] v = new double[3];
    public final double[] w = new double[3];
    public final double[] r = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    public double gravity = 2, restitution = 0.45, friction = 0.55;
    public boolean asleep;
    private int quiet;
    private boolean touched;
    private boolean screenGravity;
    private DieBody stackSupport;
    private volatile boolean retiredSupport;
    private final double inertia;
    private final Point edgeProbe = new Point();
    private final double[] previousRotation = new double[9];
    private final DieSideProfile sideProfile;
    private double spriteRadius;
    private double spriteCenter;
    private double outline;
    private record SideRange(double min, double max) { }

    public DieBody(Polyhedron solid, double radius, Random random) {
        this.solid = solid;
        this.radius = radius;
        this.spriteRadius = radius;
        this.sideProfile = new DieSideProfile(solid);
        this.inertia = 0.4 * (0.75 * radius) * (0.75 * radius);
        double[] q = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
        double l = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        fromQuat(q[0] / l, q[1] / l, q[2] / l, q[3] / l);
    }

    /** A throw's tumble: spin about a random axis, scaled by how hard it was thrown. */
    public void spinUp(double speed, Random random) {
        double[] a = Polyhedron.norm(new double[] {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()});
        double mag = Math.min(0.8, speed / radius * 0.6);
        for (int i = 0; i < 3; i++) w[i] = a[i] * mag;
        asleep = false;
    }

    public void setSpriteSize(int size) {
        setSpriteSize(size, 2 * radius / size);
    }

    public void setSpriteSize(int size, double scale) {
        int pixels = Math.max(1, (int) Math.round(size * scale));
        double ratio = (double) pixels / size;
        spriteRadius = (size / 2.0 - 1.5) * ratio;
        spriteCenter = pixels / 2.0 - size / 2;
        outline = ratio * Math.max(1.0, size / 48.0) / 2;
    }

    public void wake() {
        asleep = false;
        quiet = 0;
        stackSupport = null;
    }

    public void endStackSupport() {
        retiredSupport = true;
    }

    public boolean seatedOn(DieBody support) {
        return support != null && asleep && stackSupport == support && !support.retiredSupport;
    }

    /** Circular motion tilts into the view, while an off-center hit adds spin in the screen plane. */
    public double[] dragRotation(double turn, double torque) {
        double[] axis = {turn * 0.5, turn * 0.65, turn + torque};
        double travel = Math.sqrt(dot3(axis, axis));
        if (travel == 0) return r;
        return mul(rot(Polyhedron.scale(axis, 1 / travel), Math.min(0.7, travel / radius)), r);
    }

    public void setScreenGravity(boolean enabled, boolean launch) {
        if (screenGravity == enabled && !launch) return;
        screenGravity = enabled;
        p[2] = enabled ? radius : 0;
        v[2] = 0;
        wake();
    }

    public boolean screenGrounded() {
        if (!screenGravity) return false;
        for (double[] vertex : solid.verts) {
            if (p[2] + radius * (r[6] * vertex[0] + r[7] * vertex[1] + r[8] * vertex[2]) <= 0.75)
                return v[2] <= 0.35;
        }
        return false;
    }

    /** True when the last step touched something. */
    public boolean touched() { return touched; }

    /** The face pointing most nearly up, which is how a die is normally read. */
    public int faceUp() {
        int best = 0;
        double by = 2;
        for (int i = 0; i < solid.faces.length; i++) {
            double y = r[3] * solid.normals[i][0] + r[4] * solid.normals[i][1] + r[5] * solid.normals[i][2];
            if (y < by) { by = y; best = i; }
        }
        return best;
    }

    /** Face supplying the screen roll's number. A tetrahedron reads the tip opposite its support face. */
    public int screenResultFace() {
        int direction = solid.sides == 4 ? -1 : 1;
        int face = 0;
        double highest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < solid.normals.length; i++) {
            double height = direction * (r[6] * solid.normals[i][0] + r[7] * solid.normals[i][1] + r[8] * solid.normals[i][2]);
            if (height > highest) {
                highest = height;
                face = i;
            }
        }
        return face;
    }

    /** One tick. Returns true on the tick the die comes to rest. */
    public boolean step(Arena arena) {
        touched = false;
        if (asleep) {
            if (hasStableSupport(arena)) return false;
            wake();
        }
        int contactsTick = 0;
        for (int s = 0; s < SUBSTEPS; s++) contactsTick += substep(arena);
        touched = contactsTick > 0;
        double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        double spin = Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]) * radius;
        if (contactsTick > 0 && speed < 0.35 && spin < 0.35 && hasStableSupport(arena)) quiet++; else quiet = 0;
        if (quiet < 10) return false;
        sleep();
        return true;
    }

    /** Seat a gentle, centered drop on the highest part of a settled die. */
    public boolean tryStackOn(Arena arena, DieBody support, Rectangle bounds) {
        if (screenGravity || support.screenGravity) return false;
        int x = support.crownX();
        double tolerance = Math.min(bounds.width * 0.25, radius * 0.4);
        double bottom = p[1] + bottomOffset(r);
        if (support.retiredSupport || !support.asleep || Math.abs(p[0] - x) > tolerance || v[1] < 0 || v[1] > MAX_STACK_FALL_SPEED
            || bottom > bounds.y + 3 || bottom + Math.max(3, v[1] + gravity) < bounds.y
            || arena.floor(x, (int) Math.floor(bottom) - 3, bounds.y) != bounds.y) return false;

        double[] flat = flatRotation();
        double bottomOffset = bottomOffset(flat);
        for (double[] vertex : solid.verts) {
            double offsetX = radius * dot3(flat, vertex);
            double offsetY = radius * (flat[3] * vertex[0] + flat[4] * vertex[1] + flat[5] * vertex[2]);
            double pointX = x + offsetX, pointY = bounds.y + offsetY - bottomOffset;
            if (pointX < arena.left() || pointX > arena.right() || pointY < arena.ceiling()) return false;
        }

        // A deliberate placement balances over the crown even when the lower die comes to a point.
        stackSupport = support;
        p[0] = x;
        p[1] = bounds.y - bottomOffset;
        System.arraycopy(flat, 0, r, 0, r.length);
        sleep();
        touched = true;
        return true;
    }

    private double[] flatRotation() {
        double[] down = solid.normals[0];
        double best = -2;
        for (double[] normal : solid.normals) {
            double y = r[3] * normal[0] + r[4] * normal[1] + r[5] * normal[2];
            if (y > best) { best = y; down = normal; }
        }
        double[] n = rel(down);
        double tilt = Math.hypot(n[0], n[2]);
        if (tilt < 1e-9) return r;
        return mul(rot(new double[] {-n[2] / tilt, 0, n[0] / tilt}, Math.atan2(tilt, n[1])), r);
    }

    private int crownX() {
        double[][] corners = corners();
        double top = Double.POSITIVE_INFINITY;
        for (double[] c : corners) top = Math.min(top, c[1]);
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        for (double[] c : corners) {
            if (c[1] - top >= 1.5) continue;
            left = Math.min(left, c[0]);
            right = Math.max(right, c[0]);
        }
        return (int) Math.round((left + right) / 2);
    }

    private double bottomOffset(double[] rotation) {
        double bottom = Double.NEGATIVE_INFINITY;
        for (double[] vertex : solid.verts) {
            bottom = Math.max(bottom, rotation[3] * vertex[0] + rotation[4] * vertex[1] + rotation[5] * vertex[2]);
        }
        return radius * bottom;
    }

    private void sleep() {
        asleep = true;
        Arrays.fill(v, 0);
        Arrays.fill(w, 0);
    }

    /** Free rolls rest on a supported face. A seated stack balances on the lower die's crown. */
    private boolean hasStableSupport(Arena arena) {
        if (screenGravity) {
            int feet = 0;
            for (double[] vertex : solid.verts) {
                if (p[2] + radius * (r[6] * vertex[0] + r[7] * vertex[1] + r[8] * vertex[2]) < 1.5
                    && ++feet == 3) return true;
            }
            return false;
        }
        double bottom = p[1] + bottomOffset(r);
        int y = arena.floor((int) Math.round(p[0]), (int) Math.floor(bottom) - 2, (int) Math.ceil(bottom) + 2);
        if (y == BallPhysics.NO_FLOOR || Math.abs(bottom - y) >= 1.5) return false;
        if (stackSupport != null) return stackSupport.asleep && !stackSupport.retiredSupport;
        int feet = 0;
        for (double[] vertex : solid.verts) {
            double cornerY = p[1] + radius * (r[3] * vertex[0] + r[4] * vertex[1] + r[5] * vertex[2]);
            if (Math.abs(cornerY - y) >= 1.5) continue;
            int x = (int) Math.round(p[0] + radius * dot3(r, vertex));
            if (arena.floor(x, y, y) == y && ++feet == 3) return true;
        }
        return false;
    }

    private double[][] corners() {
        double[][] out = new double[solid.verts.length][];
        for (int i = 0; i < out.length; i++) {
            double[] q = rel(solid.verts[i]);
            out[i] = new double[] {p[0] + q[0], p[1] + q[1], p[2] + q[2]};
        }
        return out;
    }

    private double[] rel(double[] m) {
        return new double[] {radius * (r[0] * m[0] + r[1] * m[1] + r[2] * m[2]),
            radius * (r[3] * m[0] + r[4] * m[1] + r[5] * m[2]), radius * (r[6] * m[0] + r[7] * m[1] + r[8] * m[2])};
    }

    private int substep(Arena arena) {
        double oldX = p[0];
        double[][] before = corners();
        List<Area> windows = arena.windows();
        v[screenGravity ? 2 : 1] += (screenGravity ? -gravity : gravity) * DT;
        for (int i = 0; i < 3; i++) p[i] += v[i] * DT;
        double wm = Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]);
        if (wm > 1e-9) {
            if (!windows.isEmpty()) System.arraycopy(r, 0, previousRotation, 0, r.length);
            double[] rot = rot(new double[] {w[0] / wm, w[1] / wm, w[2] / wm}, wm * DT);
            System.arraycopy(mul(rot, r), 0, r, 0, 9);
            orthonormalize();
        }
        int left = arena.left(), right = arena.right(), ceiling = arena.ceiling();
        // Remove blocked horizontal speed before solving floor friction, which would turn it into spin.
        boolean sideContact = constrainMascotSides(windows, oldX, left, right, wm > 1e-9);
        // contacts: {nx, ny, nz, rx, ry, rz, depth}
        List<double[]> contacts = new ArrayList<>();
        double[][] now = corners();
        for (int i = 0; i < now.length; i++) {
            double[] c = now[i], c0 = before[i];
            double[] rr = {c[0] - p[0], c[1] - p[1], c[2] - p[2]};
            int floor = arena.floor((int) Math.round(c[0]), (int) Math.floor(c0[1]) - 3, (int) Math.ceil(c[1]));
            if (floor != BallPhysics.NO_FLOOR && c[1] >= floor) contacts.add(contact(0, -1, 0, rr, c[1] - floor));
            if (screenGravity && c[2] <= 0) contacts.add(contact(0, 0, 1, rr, -c[2]));
            if (c[0] < left) contacts.add(contact(1, 0, 0, rr, left - c[0]));
            else if (c[0] > right) contacts.add(contact(-1, 0, 0, rr, c[0] - right));
            if (c[1] < ceiling) contacts.add(contact(0, 1, 0, rr, ceiling - c[1]));
            if (!windows.isEmpty()) addWindowContact(windows, c0, c, rr, contacts);
        }
        if (contacts.isEmpty()) {
            double drag = Math.pow(0.998, DT);
            for (int i = 0; i < 3; i++) { v[i] *= drag; w[i] *= drag; }
            return sideContact ? 1 : 0;
        }
        // push out along each plane by its deepest corner
        double[][] push = new double[5][];
        for (double[] c : contacts) {
            int key = c[0] > 0 ? 0 : c[0] < 0 ? 1 : c[1] > 0 ? 2 : c[1] < 0 ? 3 : 4;
            if (push[key] == null || push[key][3] < c[6]) push[key] = new double[] {c[0], c[1], c[2], c[6]};
        }
        for (double[] k : push) if (k != null) for (int i = 0; i < 3; i++) p[i] += k[i] * k[3];
        double[] startNormal = new double[contacts.size()];
        for (int i = 0; i < contacts.size(); i++) {
            double[] c = contacts.get(i);
            startNormal[i] = dot3(velocityAt(c), c);
        }
        for (int pass = 0; pass < 8; pass++) {
            for (int i = 0; i < contacts.size(); i++) {
                double[] c = contacts.get(i);
                double[] n = {c[0], c[1], c[2]}, rr = {c[3], c[4], c[5]};
                double[] vc = velocityAt(c);
                double vn = dot3(vc, n);
                double bounce = startNormal[i] < -1.2 ? -restitution * startNormal[i] : 0;
                double[] rxn = cross3(rr, n);
                double denom = 1 + dot3(rxn, rxn) / inertia;
                double j = (bounce - vn) / denom;
                if (j > 0) impulse(n, rr, j);
                vc = velocityAt(c);
                double vn2 = dot3(vc, n);
                double[] vt = {vc[0] - vn2 * n[0], vc[1] - vn2 * n[1], vc[2] - vn2 * n[2]};
                double vtl = Math.sqrt(dot3(vt, vt));
                if (vtl > 1e-9) {
                    double[] t = {vt[0] / vtl, vt[1] / vtl, vt[2] / vtl};
                    double[] rxt = cross3(rr, t);
                    double jt = vtl / (1 + dot3(rxt, rxt) / inertia);
                    double limit = friction * Math.max(j, gravity * DT);
                    jt = Math.min(jt, limit);
                    impulse(new double[] {-t[0], -t[1], -t[2]}, rr, jt);
                }
            }
        }
        double lin = Math.pow(0.99, DT), ang = Math.pow(0.995, DT);
        for (int i = 0; i < 3; i++) { v[i] *= lin; w[i] *= ang; }
        constrainMascotSides(windows, oldX, left, right, wm > 1e-9);
        return contacts.size();
    }

    /** A side contact constrains the whole silhouette, including corners already across an edge.
     *  Applying one horizontal constraint avoids corner-by-corner friction lifting packed dice. */
    private boolean constrainMascotSides(List<Area> surfaces, double oldX, int left, int right, boolean rotated) {
        SideRange range = sideRange(surfaces, oldX, left, right, r);
        if (range == null) return false;
        double minX = range.min(), maxX = range.max();
        if (minX > maxX && rotated) {
            SideRange prior = sideRange(surfaces, oldX, left, right, previousRotation);
            if (prior != null && prior.max() - prior.min() > maxX - minX) {
                System.arraycopy(previousRotation, 0, r, 0, r.length);
                w[0] = w[1] = w[2] = 0;
                minX = prior.min();
                maxX = prior.max();
            }
        }
        if (minX > maxX) {
            p[0] = (minX + maxX) / 2;
            v[0] = 0;
            return true;
        }
        if (p[0] < minX) {
            p[0] = minX;
            v[0] = Math.max(0, v[0]);
            return true;
        }
        if (p[0] > maxX) {
            p[0] = maxX;
            v[0] = Math.min(0, v[0]);
            return true;
        }
        return false;
    }

    private SideRange sideRange(List<Area> surfaces, double oldX, int left, int right, double[] rotation) {
        double reach = spriteRadius + outline + Math.abs(spriteCenter) + 1;
        double start = Math.min(oldX, p[0]) - reach, end = Math.max(oldX, p[0]) + reach;
        double min = Double.NEGATIVE_INFINITY, max = Double.POSITIVE_INFINITY;
        int anchorY = (int) Math.round(p[1]);
        for (Area area : surfaces) {
            if (!isMascotSide(area) || area.getRight() < start || area.getLeft() > end) continue;
            boolean onLeft = oldX >= ((double) area.getLeft() + area.getRight()) / 2;
            if (area instanceof WindowSurface window && window.outline() != null) {
                sideProfile.update(rotation, spriteRadius, outline, spriteCenter);
                double limit = sideProfile.limit(window, anchorY, onLeft);
                if (onLeft) min = Math.max(min, limit);
                else max = Math.min(max, limit);
            } else if (onLeft) {
                min = Math.max(min, Math.ceil(area.getRight() - horizontalOffset(rotation, false)));
            } else {
                max = Math.min(max, Math.floor(area.getLeft() - horizontalOffset(rotation, true)));
            }
        }
        if (!Double.isFinite(min) && !Double.isFinite(max)) return null;
        return new SideRange(Math.max(min, Math.ceil(left - horizontalOffset(rotation, false))),
            Math.min(max, Math.floor(right - horizontalOffset(rotation, true))));
    }

    private boolean isMascotSide(Area area) {
        return area.isVisible() && area.isMascotSurface() && area.getTop() <= p[1] && p[1] < area.getBottom();
    }

    private double horizontalOffset(double[] rotation, boolean right) {
        double direction = right ? 1 : -1;
        double extent = Double.NEGATIVE_INFINITY;
        for (double[] vertex : solid.verts) extent = Math.max(extent, direction * dot3(rotation, vertex));
        return spriteCenter + direction * (extent * spriteRadius + outline);
    }

    private void addWindowContact(List<Area> windows, double[] before, double[] after, double[] arm, List<double[]> contacts) {
        double oldX = before[0], oldY = before[1];
        double dx = after[0] - oldX, dy = after[1] - oldY;
        double direction = dx > 0 ? 1 : -1;
        double first = Double.POSITIVE_INFINITY;
        double nx = 0, ny = 0, depth = 0;
        for (int i = 0; i < windows.size(); i++) {
            Area area = windows.get(i);
            if (isMascotSide(area)) continue;
            // A corner can cross a thin wall completely within one substep. Test the exposed edge it crossed first.
            var wall = dx > 0 ? area.getLeftBorder() : area.getRightBorder();
            double gap = (wall.getX() - oldX) * direction;
            if (gap >= 0 && gap < dx * direction) {
                double time = gap / (dx * direction);
                if (time < first) {
                    edgeProbe.setLocation(wall.getX(), Math.round(oldY + dy * time));
                    if (wall.isOn(edgeProbe)) {
                        first = time;
                        nx = -direction;
                        ny = 0;
                        depth = dx * direction - gap;
                    }
                }
            }

            var bottom = area.getBottomBorder();
            double rise = oldY - bottom.getY();
            if (rise >= 0 && rise < -dy) {
                double time = rise / -dy;
                if (time < first) {
                    edgeProbe.setLocation(Math.round(oldX + dx * time), bottom.getY());
                    if (bottom.isOn(edgeProbe)) {
                        first = time;
                        nx = 0;
                        ny = 1;
                        depth = -dy - rise;
                    }
                }
            }
        }
        if (first < Double.POSITIVE_INFINITY) contacts.add(contact(nx, ny, 0, arm, depth));
    }

    private static double[] contact(double nx, double ny, double nz, double[] rr, double depth) {
        return new double[] {nx, ny, nz, rr[0], rr[1], rr[2], depth};
    }

    private double[] velocityAt(double[] c) {
        double[] rr = {c[3], c[4], c[5]};
        double[] wr = cross3(w, rr);
        return new double[] {v[0] + wr[0], v[1] + wr[1], v[2] + wr[2]};
    }

    private void impulse(double[] n, double[] rr, double j) {
        for (int i = 0; i < 3; i++) v[i] += n[i] * j;
        double[] torque = cross3(rr, n);
        for (int i = 0; i < 3; i++) w[i] += torque[i] * j / inertia;
    }

    // --- small 3D helpers ---

    static double dot3(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    static double[] cross3(double[] a, double[] b) { return Polyhedron.cross(a, b); }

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

    private void orthonormalize() {
        double[] a = Polyhedron.norm(new double[] {r[0], r[1], r[2]});
        double[] b = {r[3], r[4], r[5]};
        b = Polyhedron.norm(Polyhedron.sub(b, Polyhedron.scale(a, Polyhedron.dot(a, b))));
        double[] c = Polyhedron.cross(a, b);
        System.arraycopy(a, 0, r, 0, 3);
        System.arraycopy(b, 0, r, 3, 3);
        System.arraycopy(c, 0, r, 6, 3);
    }

    private void fromQuat(double w, double x, double y, double z) {
        r[0] = 1 - 2 * (y * y + z * z); r[1] = 2 * (x * y - z * w); r[2] = 2 * (x * z + y * w);
        r[3] = 2 * (x * y + z * w); r[4] = 1 - 2 * (x * x + z * z); r[5] = 2 * (y * z - x * w);
        r[6] = 2 * (x * z - y * w); r[7] = 2 * (y * z + x * w); r[8] = 1 - 2 * (x * x + y * y);
    }
}
