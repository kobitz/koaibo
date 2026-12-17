package com.group_finity.mascot.dice;

import java.util.ArrayList;
import java.util.List;

/**
 * The six standard dice as convex solids of unit circumradius. For every face: its vertex loop, outward unit normal,
 * centre, a unit "up" tangent for the number, an inradius for sizing the number, and the number printed on it.
 * Opposite faces of d6/d8/d10/d12/d20 sum to sides+1.
 */
public final class Polyhedron {
    public final int sides;
    public final double[][] verts;
    public final int[][] faces;
    public final double[][] normals, centers, ups;
    public final double[] inradius;
    public final int[] numbers;

    private static final double PHI = (1 + Math.sqrt(5)) / 2;

    public static boolean supports(int sides) {
        return sides == 4 || sides == 6 || sides == 8 || sides == 10 || sides == 12 || sides == 20;
    }

    public static Polyhedron of(int sides) {
        double[][] v;
        List<double[]> n = new ArrayList<>();
        int[][] loops = null;
        switch (sides) {
            case 4 -> {
                v = new double[][] {{1, 1, 1}, {1, -1, -1}, {-1, 1, -1}, {-1, -1, 1}};
                for (double[] p : v) n.add(new double[] {-p[0], -p[1], -p[2]});
            }
            case 6 -> {
                v = signs3(1, 1, 1);
                for (int a = 0; a < 3; a++) for (int s = -1; s <= 1; s += 2) { double[] p = new double[3]; p[a] = s; n.add(p); }
            }
            case 8 -> {
                v = new double[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                for (double[] p : signs3(1, 1, 1)) n.add(p);
            }
            case 12 -> {
                v = dodecahedron();
                for (double[] p : icosahedron()) n.add(p);
            }
            case 20 -> {
                v = icosahedron();
                for (double[] p : dodecahedron()) n.add(p);
            }
            case 10 -> {
                v = trapezohedron();
                loops = new int[10][];
                for (int k = 0; k < 5; k++) {
                    int k1 = (k + 1) % 5;
                    loops[k] = new int[] {0, 2 + k, 7 + k, 2 + k1};
                    loops[5 + k] = new int[] {1, 7 + k, 2 + k1, 7 + k1};
                }
            }
            default -> throw new IllegalArgumentException("no such die: d" + sides);
        }
        if (loops == null) loops = groupFaces(v, n);
        return new Polyhedron(sides, v, loops);
    }

    private Polyhedron(int sides, double[][] raw, int[][] loops) {
        this.sides = sides;
        double max = 0;
        for (double[] p : raw) max = Math.max(max, Math.sqrt(dot(p, p)));
        verts = new double[raw.length][];
        for (int i = 0; i < raw.length; i++) verts[i] = scale(raw[i], 1 / max);
        faces = loops;
        int f = faces.length;
        normals = new double[f][];
        centers = new double[f][];
        ups = new double[f][];
        inradius = new double[f];
        for (int i = 0; i < f; i++) {
            double[] c = new double[3];
            for (int vi : faces[i]) for (int a = 0; a < 3; a++) c[a] += verts[vi][a] / faces[i].length;
            centers[i] = c;
            double[] p0 = verts[faces[i][0]], p1 = verts[faces[i][1]], p2 = verts[faces[i][2]];
            double[] nrm = norm(cross(sub(p1, p0), sub(p2, p0)));
            if (dot(nrm, c) < 0) nrm = scale(nrm, -1);
            normals[i] = nrm;
            // Squares point an edge up, everything else a corner (a kite's corner is its pole).
            double[] ref = sides == 6 ? scale(add(p0, p1), 0.5) : p0;
            double[] toRef = sub(ref, c);
            ups[i] = norm(sub(toRef, scale(nrm, dot(toRef, nrm))));
            double in = Double.MAX_VALUE;
            for (int k = 0; k < faces[i].length; k++) {
                double[] a = verts[faces[i][k]], b = verts[faces[i][(k + 1) % faces[i].length]];
                double[] e = norm(sub(b, a));
                double[] r = sub(c, a);
                double[] perp = sub(r, scale(e, dot(r, e)));
                in = Math.min(in, Math.sqrt(dot(perp, perp)));
            }
            inradius[i] = in;
        }
        numbers = number(normals, sides);
    }

    int tetrahedronTipNumber(int vertex) {
        // Each tip takes the number of the face opposite it, where the die rests with that tip up.
        for (int face = 0; face < faces.length; face++) {
            int[] corners = faces[face];
            if (corners[0] != vertex && corners[1] != vertex && corners[2] != vertex) return numbers[face];
        }
        throw new IllegalArgumentException("No opposite face for tetrahedron tip " + vertex);
    }

    private static int[] number(double[][] normals, int sides) {
        int f = normals.length;
        int[] out = new int[f];
        int next = 1;
        for (int i = 0; i < f; i++) {
            if (out[i] != 0) continue;
            int opposite = -1;
            for (int j = 0; j < f && sides != 4; j++) if (j != i && dot(normals[i], normals[j]) < -0.97) opposite = j;
            out[i] = next;
            if (opposite >= 0) out[opposite] = sides + 1 - next;
            next++;
            while (next <= sides && contains(out, next)) next++;
        }
        return out;
    }

    private static boolean contains(int[] a, int v) { for (int x : a) if (x == v) return true; return false; }

    private static int[][] groupFaces(double[][] v, List<double[]> normals) {
        int[][] out = new int[normals.size()][];
        for (int i = 0; i < out.length; i++) {
            double[] n = norm(normals.get(i));
            double best = -Double.MAX_VALUE;
            for (double[] p : v) best = Math.max(best, dot(p, n));
            List<Integer> idx = new ArrayList<>();
            for (int k = 0; k < v.length; k++) if (dot(v[k], n) > best - 1e-6) idx.add(k);
            // order the loop by angle around the normal
            double[] a = norm(cross(n, Math.abs(n[0]) < 0.9 ? new double[] {1, 0, 0} : new double[] {0, 1, 0}));
            double[] b = cross(n, a);
            idx.sort((p, q) -> Double.compare(Math.atan2(dot(v[p], b), dot(v[p], a)), Math.atan2(dot(v[q], b), dot(v[q], a))));
            out[i] = idx.stream().mapToInt(Integer::intValue).toArray();
        }
        return out;
    }

    private static double[][] signs3(double x, double y, double z) {
        double[][] out = new double[8][];
        int i = 0;
        for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) for (int sz = -1; sz <= 1; sz += 2)
            out[i++] = new double[] {sx * x, sy * y, sz * z};
        return out;
    }

    private static double[][] icosahedron() {
        List<double[]> l = new ArrayList<>();
        for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) {
            l.add(new double[] {0, a, b * PHI});
            l.add(new double[] {a, b * PHI, 0});
            l.add(new double[] {b * PHI, 0, a});
        }
        return l.toArray(new double[0][]);
    }

    private static double[][] dodecahedron() {
        List<double[]> l = new ArrayList<>(List.of(signs3(1, 1, 1)));
        for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) {
            l.add(new double[] {0, a * PHI, b / PHI});
            l.add(new double[] {a / PHI, 0, b * PHI});
            l.add(new double[] {a * PHI, b / PHI, 0});
        }
        return l.toArray(new double[0][]);
    }

    /** Pentagonal trapezohedron: poles 0 and 1, upper ring 2..6, lower ring 7..11 (turned by 36 degrees). */
    private static double[][] trapezohedron() {
        double z0 = 0.25;
        double[] u0 = {1, 0, z0};
        double[] u1 = {Math.cos(Math.toRadians(72)), Math.sin(Math.toRadians(72)), z0};
        double[] l0 = {Math.cos(Math.toRadians(36)), Math.sin(Math.toRadians(36)), -z0};
        double[] n = cross(sub(u1, u0), sub(l0, u0));
        double h = z0 + n[0] / n[2]; // pole height that makes the kite flat
        double[][] v = new double[12][];
        v[0] = new double[] {0, 0, h};
        v[1] = new double[] {0, 0, -h};
        for (int k = 0; k < 5; k++) {
            v[2 + k] = new double[] {Math.cos(Math.toRadians(72 * k)), Math.sin(Math.toRadians(72 * k)), z0};
            v[7 + k] = new double[] {Math.cos(Math.toRadians(72 * k + 36)), Math.sin(Math.toRadians(72 * k + 36)), -z0};
        }
        return v;
    }

    public static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    public static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    public static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    public static double[] add(double[] a, double[] b) { return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]}; }
    public static double[] scale(double[] a, double s) { return new double[] {a[0] * s, a[1] * s, a[2] * s}; }
    public static double[] norm(double[] a) { double l = Math.sqrt(dot(a, a)); return l == 0 ? a : scale(a, 1 / l); }
}
