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

            // tumbling keeps a proper rotation; settling puts the chosen face square-on, upright
            var m = new DieMotion(s, new Random(sides));
            for (int k = 0; k < 500; k++) { if (k % 50 == 0) m.kick(8, 30); m.tumble(0.99, 0.01); }
            check(Math.abs(det(m.r) - 1) < 1e-9, "rotation stays proper");
            int floorFace = m.faceOnFloor();
            int face = m.settleResting();
            boolean landed = false;
            for (int k = 0; k < DieMotion.SETTLE_TICKS + 2; k++) landed |= m.settleStep();
            check(landed, "settle finishes");
            check(m.rotated(s.normals[floorFace])[1] > 0.9999, "d" + sides + " rests flat on the face it fell on");
            check(DieMotion.mul3(m.view(), s.normals[face])[2] > 0.7, "d" + sides + " result face looks toward the viewer");
            check(DieMotion.mul3(m.view(), DieRenderer.numberUp(s, face, m.view(), m.uprightBlend()))[1] < -0.1,
                "d" + sides + " result number reads upright");

            BufferedImage img = DieRenderer.render(s, m.view(), 64, DieRenderer.defaultColor(sides), 1);
            int opaque = 0;
            for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) if ((img.getRGB(x, y) >>> 24) > 0) opaque++;
            check(opaque > 600, "d" + sides + " draws something substantial");

            // the pack loads
            var config = new Configuration();
            var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            for (String file : List.of("actions.xml", "behaviors.xml"))
                config.load(new Entry(parser.parse(Path.of("img", "dice-d" + sides, "conf", file).toFile()).getDocumentElement()), "dice-d" + sides);
            check(config.isItemMascot(), "dice are item mascots");
            check(Path.of("img", "dice-d" + sides, "shime1.png").toFile().isFile(), "thumbnail exists");
        }
        // A thrown die tumbles, comes to rest, and reports exactly one face, which then faces the viewer.
        for (int sides : List.of(4, 6, 8, 10, 12, 20)) {
            var solid = Polyhedron.of(sides);
            var ball = new com.group_finity.mascot.action.BallPhysics(28);
            ball.x = 200; ball.y = 50; ball.vx = 14; ball.vy = -6; ball.restitution = 0.5; ball.rollDrag = 0.06;
            var roll = new DieRoll(new DieMotion(solid, new Random(sides)), ball);
            roll.motion.kick(15, 28);
            int reports = 0, face = -1;
            for (int t = 0; t < 4000; t++) {
                ball.step((x, lo, hi) -> 600 >= lo && 600 <= hi ? 600 : com.group_finity.mascot.action.BallPhysics.NO_FLOOR, 0, 100000, 0);
                int landed = roll.update(ball);
                if (landed >= 0) { reports++; face = landed; }
            }
            check(reports == 1 && roll.settled(), "d" + sides + " settles once");
            check(DieMotion.mul3(roll.motion.view(), solid.normals[face])[2] > 0.7, "d" + sides + " result faces the viewer");
            check(Math.abs(roll.motion.w[0]) + Math.abs(roll.motion.w[1]) + Math.abs(roll.motion.w[2]) == 0, "d" + sides + " stops spinning once settled");
        }
        System.out.println("DiceTest fail=0");
    }

    static double det(double[] m) {
        return m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]);
    }
}
