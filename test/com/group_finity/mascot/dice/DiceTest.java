package com.group_finity.mascot.dice;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import javax.xml.parsers.DocumentBuilderFactory;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;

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
            public List<int[]> boxes() { return List.of(); }
        };
        for (int sides : List.of(4, 6, 8, 10, 12, 20)) {
            var solid = Polyhedron.of(sides);
            int worst = 0;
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
                double maxZ = -2, resZ = body.r[6] * solid.normals[body.faceTowardViewer()][0] + body.r[7] * solid.normals[body.faceTowardViewer()][1]
                    + body.r[8] * solid.normals[body.faceTowardViewer()][2];
                for (double[] n : solid.normals) maxZ = Math.max(maxZ, body.r[6] * n[0] + body.r[7] * n[1] + body.r[8] * n[2]);
                check(resZ >= maxZ - 0.0201, "d" + sides + " result is the most visible face");
                check(body.p[1] < 600 + 1 && body.p[1] > 600 - 33, "d" + sides + " rests on the floor");
                check(Math.abs(det(body.r) - 1) < 1e-6, "rotation stays proper");
            }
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
            public List<int[]> boxes() { return List.of(); }
        };
        for (int t = 0; t < 200; t++) { thrown.step(walled); check(thrown.p[0] > 50 - 1, "wall holds the die"); }
        System.out.println("DiceTest fail=0");
    }

    static double det(double[] m) {
        return m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]);
    }
}
