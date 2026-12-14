package com.group_finity.mascot.dice;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import javax.xml.parsers.DocumentBuilderFactory;

import com.group_finity.mascot.action.BallPhysics;
import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.environment.WindowSurface;

public final class DiceTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        for (int sides : List.of(4, 6, 8, 10, 12, 20)) {
            var s = Polyhedron.of(sides);
            check(s.faces.length == sides, "d" + sides + " has " + sides + " faces");
            // numbers: each 1..n exactly once, opposite faces sum to n+1 (except the tetrahedron)
            boolean[] seen = new boolean[sides + 1];
            for (int n : s.numbers) { check(n >= 1 && n <= sides && !seen[n], "d" + sides + " number " + n); seen[n] = true; }
            for (int i = 0; i < sides; i++) {
                for (int j = 0; j < sides; j++)
                    if (i != j && Polyhedron.dot(s.normals[i], s.normals[j]) < -0.97)
                        check(s.numbers[i] + s.numbers[j] == sides + 1, "d" + sides + " opposite faces sum to n+1");
                // flat, outward, convex: every vertex of the loop lies on the face plane, every vertex is behind it
                for (int v : s.faces[i])
                    check(Math.abs(Polyhedron.dot(s.verts[v], s.normals[i]) - Polyhedron.dot(s.centers[i], s.normals[i])) < 1e-6,
                        "d" + sides + " face " + i + " is flat");
                for (double[] v : s.verts)
                    check(Polyhedron.dot(v, s.normals[i]) <= Polyhedron.dot(s.centers[i], s.normals[i]) + 1e-6, "d" + sides + " convex");
                check(Math.abs(Polyhedron.dot(s.ups[i], s.normals[i])) < 1e-6 && Math.abs(Polyhedron.dot(s.ups[i], s.ups[i]) - 1) < 1e-6,
                    "up is a unit tangent");
            }

            BufferedImage img = DieRenderer.render(s, new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}, 64, DieRenderer.defaultColor(sides), 0);
            int opaque = 0;
            for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) if ((img.getRGB(x, y) >>> 24) > 0) opaque++;
            check(opaque > 300, "d" + sides + " draws something substantial");

            // the pack loads
            var config = new Configuration();
            var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            for (String file : List.of("actions.xml", "behaviors.xml"))
                config.load(new Entry(parser.parse(Path.of("img", "dice-d" + sides, "conf", file).toFile()).getDocumentElement()), "dice-d" + sides);
            check(config.isItemMascot(), "dice are item mascots");
            check(Path.of("img", "dice-d" + sides, "shime1.png").toFile().isFile(), "thumbnail exists");
        }
        // Dropped and thrown dice behave as rigid bodies: they come to rest, flat on a face, within a few seconds.
        DieBody.Arena arena = new DieBody.Arena() {
            public int floor(int x, int lo, int hi) { return 600 >= lo && 600 <= hi ? 600 : com.group_finity.mascot.action.BallPhysics.NO_FLOOR; }
            public int left() { return 0; }
            public int right() { return 100000; }
            public int ceiling() { return -100000; }
        };
        for (int sides : List.of(4, 6, 8, 10, 12, 20)) {
            var solid = Polyhedron.of(sides);
            int worst = 0;
            var results = new HashSet<Integer>();
            for (int seed = 0; seed < 25; seed++) {
                var rnd = new Random(seed * 131L + sides);
                var body = new DieBody(solid, 32, rnd);
                body.p[0] = 300; body.p[1] = 100 + rnd.nextInt(200);
                body.v[0] = rnd.nextGaussian() * 8; body.v[1] = -rnd.nextInt(10);
                body.spinUp(Math.hypot(body.v[0], body.v[1]) + 4, rnd);
                int rested = -1, restedCount = 0;
                for (int t = 0; t < 1500; t++) if (body.step(arena)) { rested = t; restedCount++; break; }
                check(rested >= 0, "d" + sides + " seed " + seed + " comes to rest");
                worst = Math.max(worst, rested);
                double bestDown = -2;
                for (double[] n : solid.normals) bestDown = Math.max(bestDown, body.r[3] * n[0] + body.r[4] * n[1] + body.r[5] * n[2]);
                check(bestDown > 0.998, "d" + sides + " seed " + seed + " rests flat on a face, not a corner or edge (" + bestDown + ")");
                check(body.p[1] < 600 + 1 && body.p[1] > 600 - 33, "d" + sides + " rests on the floor");
                check(Math.abs(det(body.r) - 1) < 1e-6, "rotation stays proper");
                int result = DieRenderer.largestVisibleFace(solid, body.r);
                results.add(solid.numbers[result]);
                double area = visibleArea(solid, body.r, result);
                check(area > 0, "d" + sides + " result faces the viewer");
                for (int f = 0; f < sides; f++) {
                    check(area + 1e-9 >= visibleArea(solid, body.r, f), "d" + sides + " result is the largest visible face");
                }
                double[] restingPose = body.r.clone();
                for (int t = 0; t < 3; t++) {
                    check(!body.step(arena) && body.asleep && java.util.Arrays.equals(restingPose, body.r),
                        "d" + sides + " holds its resting orientation without another result");
                }
            }
            check(results.size() > 1, "d" + sides + " reports different faces across rolls");
            System.out.println("d" + sides + " slowest rest " + worst + " ticks");
        }
        // Side walls hold a fast die in.
        var solid = Polyhedron.of(6);
        var thrown = new DieBody(solid, 32, new Random(3));
        thrown.p[0] = 100; thrown.p[1] = 500; thrown.v[0] = -40;
        DieBody.Arena walled = new DieBody.Arena() {
            public int floor(int x, int lo, int hi) { return 600 >= lo && 600 <= hi ? 600 : com.group_finity.mascot.action.BallPhysics.NO_FLOOR; }
            public int left() { return 50; }
            public int right() { return 1000; }
            public int ceiling() { return -100000; }
        };
        for (int t = 0; t < 200; t++) { thrown.step(walled); check(thrown.p[0] > 50 - 1, "wall holds the die"); }
        checkWindowContacts();
        checkStacking();
        System.out.println("DiceTest fail=0");
    }

    private static void checkStacking() {
        var supports = new ArrayList<Rectangle>();
        DieBody.Arena stack = new DieBody.Arena() {
            public int floor(int x, int lo, int hi) {
                int floor = lo <= 600 && 600 <= hi ? 600 : BallPhysics.NO_FLOOR;
                for (Rectangle bounds : supports) {
                    if (bounds.x <= x && x < bounds.x + bounds.width && lo <= bounds.y && bounds.y <= hi) {
                        floor = Math.min(floor, bounds.y);
                    }
                }
                return floor;
            }
            public int left() { return 0; }
            public int right() { return 1000; }
            public int ceiling() { return 0; }
        };
        var lower = new DieBody(Polyhedron.of(20), 32, new Random(30));
        lower.p[0] = 500;
        lower.p[1] = 530;
        for (int t = 0; !lower.asleep && t < 1500; t++) lower.step(stack);
        check(lower.asleep, "bottom die settles");
        var bodies = new ArrayList<DieBody>();
        bodies.add(lower);
        for (int sides : List.of(6, 4, 8, 12)) {
            Rectangle bounds = collisionBounds(lower);
            supports.add(bounds);
            var upper = new DieBody(Polyhedron.of(sides), 32, new Random(sides));
            upper.p[0] = lower.p[0] + 3;
            upper.p[1] = bounds.y - 52;
            boolean seated = false;
            for (int t = 0; t < 100 && !upper.asleep; t++) {
                seated = upper.tryStackOn(stack, lower, bounds);
                if (!seated) upper.step(stack);
            }
            check(seated && upper.asleep && Math.abs(upper.p[0] - lower.p[0]) < 8, "centered d" + sides + " seats on the stack");
            bodies.add(upper);
            lower = upper;
        }
        for (int t = 0; t < 60; t++) {
            for (DieBody body : bodies) {
                check(!body.step(stack) && body.asleep, "five-die stack holds without repeating roll results");
            }
        }
        // A corner of the top die still overlaps this strip, but its center has lost support.
        Rectangle last = supports.remove(supports.size() - 1);
        int shiftedX = (int) Math.round(lower.p[0]) + 3;
        supports.add(new Rectangle(shiftedX, last.y, last.width, last.height));
        double oldY = lower.p[1];
        var unassisted = new DieBody(lower.solid, lower.radius, new Random(123));
        System.arraycopy(lower.p, 0, unassisted.p, 0, lower.p.length);
        System.arraycopy(lower.r, 0, unassisted.r, 0, lower.r.length);
        unassisted.asleep = true;
        unassisted.step(stack);
        lower.step(stack);
        check(!lower.asleep && !unassisted.asleep, "a die wakes when support recedes to one side");
        var missed = new DieBody(Polyhedron.of(6), 32, new Random(42));
        missed.p[0] = lower.p[0] + 30;
        missed.p[1] = oldY;
        check(!missed.tryStackOn(stack, bodies.get(bodies.size() - 2), last), "off-center drop does not snap to stack");
    }

    private static Rectangle collisionBounds(DieBody body) {
        int size = (int) (body.radius * 2);
        var image = DieRenderer.render(body.solid, body.r, size, DieRenderer.defaultColor(body.solid.sides), 0);
        Rectangle bounds = CollisionRegistry.opaqueBounds(image, CollisionRegistry.ALPHA_MIN);
        bounds.translate((int) Math.round(body.p[0]) - size / 2, (int) Math.round(body.p[1]) - size / 2);
        return bounds;
    }

    private static void checkWindowContacts() {
        var strip = surface(new Rectangle(100, 40, 3, 200));
        var wideRight = surface(new Rectangle(100, 40, 100, 200));
        var wideLeft = surface(new Rectangle(3, 40, 100, 200));
        var thinHit = strike(List.of(strip), 76, 130, 80, 0);
        var wideHit = strike(List.of(wideRight), 76, 130, 80, 0);
        check(thinHit.touched() && thinHit.v[0] < -15, "fast die bounces off a narrow video wall");
        check(Math.abs(thinHit.v[0] - wideHit.v[0]) < 1e-9, "narrow and wide walls give the same bounce");

        var inside = strike(List.of(strip), 127, 130, -80, 0);
        var wideInside = strike(List.of(wideLeft), 127, 130, -80, 0);
        check(inside.touched() && inside.v[0] > 15, "video wall bounces from inside the player");
        check(Math.abs(inside.v[0] - wideInside.v[0]) < 1e-9, "inside bounce matches a wide wall");

        var secondStrip = surface(new Rectangle(104, 40, 3, 200));
        var two = strike(List.of(secondStrip, strip), 76, 130, 80, 0);
        check(Math.abs(two.v[0] - thinHit.v[0]) < 1e-9, "only the first visible wall crossed by a corner responds");

        var covered = surface(new Rectangle(100, 40, 100, 200), new Rectangle(85, 100, 55, 70));
        var nearCoveredSide = strike(List.of(covered), 76, 130, 80, 0);
        check(!nearCoveredSide.touched() && nearCoveredSide.v[0] > 75, "covered wall cannot bounce the die");
        var nearExposedSide = strike(List.of(covered), 76, 200, 80, 0);
        check(nearExposedSide.touched() && nearExposedSide.v[0] < -15, "exposed part of the same wall still bounces");

        var underside = new Rectangle(100, 100, 150, 50);
        var coveredBottom = surface(underside, new Rectangle(135, 130, 90, 55));
        var belowCovered = strike(List.of(coveredBottom), 180, 176, 0, -80);
        check(!belowCovered.touched() && belowCovered.v[1] < -75, "covered underside cannot bounce the die");
        var belowExposed = strike(List.of(surface(underside)), 180, 176, 0, -80);
        check(belowExposed.touched() && belowExposed.v[1] > 15, "an exposed underside still bounces");

        var ceiling = surface(new Rectangle(100, 147, 150, 3));
        var belowThinCeiling = strike(List.of(ceiling), 180, 176, 0, -80);
        check(Math.abs(belowThinCeiling.v[1] - belowExposed.v[1]) < 1e-9, "narrow ledge underside bounces like a full window");
    }

    private static WindowSurface surface(Rectangle bounds, Rectangle... covers) {
        var surface = new WindowSurface();
        surface.update(bounds, List.of(covers), covers.length);
        return surface;
    }

    private static DieBody strike(List<Area> windows, double x, double y, double vx, double vy) {
        var body = new DieBody(Polyhedron.of(6), 32, new Random(3));
        System.arraycopy(new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}, 0, body.r, 0, body.r.length);
        body.p[0] = x;
        body.p[1] = y;
        body.v[0] = vx;
        body.v[1] = vy;
        body.step(new DieBody.Arena() {
            public int floor(int x, int lo, int hi) { return BallPhysics.NO_FLOOR; }
            public int left() { return -1000; }
            public int right() { return 1000; }
            public int ceiling() { return -1000; }
            public List<Area> windows() { return windows; }
        });
        return body;
    }

    // Project the model-space area of each triangle in the face along the camera axis.
    private static double visibleArea(Polyhedron solid, double[] r, int f) {
        double[] viewAxis = {r[6], r[7], r[8]};
        double facing = Polyhedron.dot(solid.normals[f], viewAxis);
        if (facing < 0.02) return 0;
        int[] loop = solid.faces[f];
        double[] origin = solid.verts[loop[0]];
        double area = 0;
        for (int i = 1; i < loop.length - 1; i++) {
            double[] a = Polyhedron.sub(solid.verts[loop[i]], origin);
            double[] b = Polyhedron.sub(solid.verts[loop[i + 1]], origin);
            double[] cross = Polyhedron.cross(a, b);
            area += Math.sqrt(Polyhedron.dot(cross, cross)) / 2;
        }
        return area * facing;
    }

    static double det(double[] m) {
        return m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]);
    }
}
