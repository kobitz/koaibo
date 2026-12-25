package com.group_finity.mascot.dice;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** Flat-shaded orthographic drawing of a die in a given orientation, numbers laid on its faces. */
public final class DieRenderer {
    private static final double MIN_VISIBLE_NORMAL_Z = 0.02;
    private static final double CLOSE_AREA = 0.8;
    /** Face centres this close in height (die radius = 1) count as level. */
    private static final double LEVEL_HEIGHT = 0.1;
    private static final double[] LIGHT = Polyhedron.norm(new double[] {-0.35, -0.55, 0.75});

    private DieRenderer() { }

    public static Color defaultColor(int sides) {
        return switch (sides) {
            case 4 -> new Color(0x4C9F70);
            case 6 -> new Color(0xC8503C);
            case 8 -> new Color(0x4A78B8);
            case 10 -> new Color(0x8A5AB0);
            case 12 -> new Color(0xD08A32);
            default -> new Color(0x2F9AA0);
        };
    }

    /** Square image of the given size; the die's circumscribed sphere fills it. */
    public static BufferedImage render(Polyhedron solid, double[] r, int size, Color base, double upright) {
        return render(solid, r, size, base, upright, false);
    }

    public static BufferedImage render(Polyhedron solid, double[] r, int size, Color base, double upright, boolean screenGravity) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double scale = size / 2.0 - 1.5, c = size / 2.0;
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, 100);
        Integer[] order = new Integer[solid.faces.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        double[] depth = new double[order.length];
        for (int i = 0; i < order.length; i++) depth[i] = project(r, solid.centers[i])[2];
        java.util.Arrays.sort(order, (a, b) -> Double.compare(depth[a], depth[b]));
        for (int f : order) {
            double[] n = project(r, solid.normals[f]);
            if (n[2] < MIN_VISIBLE_NORMAL_Z) continue;
            Path2D.Double poly = new Path2D.Double();
            for (int k = 0; k < solid.faces[f].length; k++) {
                double[] p = project(r, solid.verts[solid.faces[f][k]]);
                double px = c + p[0] * scale, py = c + p[1] * scale;
                if (k == 0) poly.moveTo(px, py); else poly.lineTo(px, py);
            }
            poly.closePath();
            double lit = 0.5 + 0.5 * Math.max(0, Polyhedron.dot(n, LIGHT));
            g.setColor(shade(base, lit));
            g.fill(poly);
            g.setColor(shade(base, 0.35));
            g.setStroke(new java.awt.BasicStroke(Math.max(1f, size / 48f), java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.draw(poly);
            var clip = g.getClip();
            g.clip(poly);
            numbers(g, solid, f, r, c, scale, font, upright, screenGravity, inkFor(shade(base, lit)), null);
            g.setClip(clip);
        }
        g.dispose();
        return out;
    }

    /**
     * As {@link #render(Polyhedron, double[], int, Color, double, boolean)}, dressed in a theme. A null theme is the
     * ordinary die. {@code time} (seconds) drives the animated effects.
     */
    public static BufferedImage render(Polyhedron solid, double[] r, int size, Color base, double upright,
                                       boolean screenGravity, DiceTheme theme, double time) {
        if (theme == null) return render(solid, r, size, base, upright, screenGravity);
        if (theme.color() != null) base = theme.color();
        Color accent = theme.accent() != null ? theme.accent() : shade(base, 1.2);
        Color glow = theme.glow() != null ? theme.glow() : Color.WHITE;
        Color edge = theme.edge() != null ? theme.edge() : shade(base, 0.35);
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        double scale = size / 2.0 - 1.5, c = size / 2.0;

        // Seen from outside a convex solid, its visible faces never overlap, so they can be painted in any order.
        Path2D.Double[] polys = new Path2D.Double[solid.faces.length];
        var silhouette = new java.awt.geom.Area();
        for (int f = 0; f < solid.faces.length; f++) {
            if (project(r, solid.normals[f])[2] < MIN_VISIBLE_NORMAL_Z) continue;
            polys[f] = outline(solid, f, r, c, scale);
            silhouette.add(new java.awt.geom.Area(polys[f]));
        }
        var clip = g.getClip();
        for (int f = 0; f < polys.length; f++) {
            if (polys[f] == null) continue;
            double lit = lit(r, solid.normals[f]);
            g.setColor(shade(base, lit));
            g.fill(polys[f]);
            g.clip(polys[f]);
            var local = (Graphics2D) g.create();
            local.transform(faceSpace(solid, f, r, c, scale));
            BufferedImage texture = DieThemePainter.texture(theme.texture(), base, accent, f);
            // Unlit faces show less of the pattern, so the die keeps its shading.
            if (texture != null) DieThemePainter.drawTexture(local, texture, (float) Math.min(1, 0.35 + 0.65 * lit));
            DieThemePainter.faceEffect(local, theme.effect(), glow, f, time);
            local.dispose();
            g.setClip(clip);
        }
        g.clip(silhouette);
        DieThemePainter.screenEffect(g, theme.effect(), glow, size, time);
        g.setClip(clip);

        if (theme.edgeWidth() > 0) {
            g.setColor(edge);
            g.setStroke(new java.awt.BasicStroke((float) (Math.max(1, size / 48.0) * theme.edgeWidth()),
                java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            for (Path2D.Double poly : polys) if (poly != null) g.draw(poly);
        }

        Font font = new Font(Font.SANS_SERIF, Font.BOLD, 100);
        for (int f = 0; f < polys.length; f++) {
            if (polys[f] == null) continue;
            g.clip(polys[f]);
            Color face = shade(base, lit(r, solid.normals[f]));
            Color ink = theme.number() != null ? theme.number() : inkFor(face);
            Color outline = theme.outline() != null ? theme.outline()
                : theme.animated() || !theme.texture().equals("none")
                    ? DieThemePainter.alpha(luminance(ink) > 0.5 ? Color.BLACK : Color.WHITE, 210) : null;
            numbers(g, solid, f, r, c, scale, font, upright, screenGravity, ink, outline);
            g.setClip(clip);
        }
        g.dispose();
        return out;
    }

    private static Path2D.Double outline(Polyhedron solid, int f, double[] r, double c, double scale) {
        Path2D.Double poly = new Path2D.Double();
        for (int k = 0; k < solid.faces[f].length; k++) {
            double[] p = project(r, solid.verts[solid.faces[f][k]]);
            double px = c + p[0] * scale, py = c + p[1] * scale;
            if (k == 0) poly.moveTo(px, py); else poly.lineTo(px, py);
        }
        poly.closePath();
        return poly;
    }

    /** Maps a flat drawing onto a face: origin at its centre, 1 = the farthest corner, turning with the die. */
    private static AffineTransform faceSpace(Polyhedron solid, int f, double[] r, double c, double scale) {
        double reach = 0;
        for (int vertex : solid.faces[f]) {
            double[] d = Polyhedron.sub(solid.verts[vertex], solid.centers[f]);
            reach = Math.max(reach, Math.sqrt(Polyhedron.dot(d, d)));
        }
        double[] pu = project(r, Polyhedron.cross(solid.normals[f], solid.ups[f]));
        double[] pv = project(r, solid.ups[f]), pc = project(r, solid.centers[f]);
        double k = reach * scale;
        return new AffineTransform(pu[0] * k, pu[1] * k, -pv[0] * k, -pv[1] * k,
            c + pc[0] * scale, c + pc[1] * scale);
    }

    private static double lit(double[] r, double[] normal) {
        return 0.5 + 0.5 * Math.max(0, Polyhedron.dot(project(r, normal), LIGHT));
    }

    private static void numbers(Graphics2D g, Polyhedron solid, int f, double[] r, double c, double scale, Font font,
                                double upright, boolean screenGravity, Color ink, Color outline) {
        if (screenGravity && solid.sides == 4) {
            for (int vertex : solid.faces[f]) {
                double[] toTip = Polyhedron.sub(solid.verts[vertex], solid.centers[f]);
                double[] position = Polyhedron.add(solid.centers[f], Polyhedron.scale(toTip, 0.54));
                drawNumber(g, solid.normals[f], Polyhedron.norm(toTip), position, r, c, scale, font,
                    ink, outline, solid.tetrahedronTipNumber(vertex), solid.inradius[f] * 0.72);
            }
        } else {
            drawNumber(g, solid.normals[f], numberUp(solid, f, r, upright), solid.centers[f], r, c, scale, font,
                ink, outline, solid.numbers[f], solid.inradius[f] * (solid.sides == 10 ? 1.25 : 0.95));
        }
    }

    /**
     * The face a resting die reports. Faces at least {@value #CLOSE_AREA} of the largest one's screen area look about
     * as big, so the highest of those wins; faces at about the same height are settled by size.
     */
    public static int rolledFace(Polyhedron solid, double[] r) {
        double[] area = new double[solid.faces.length], y = new double[solid.faces.length];
        double largest = 0;
        for (int f = 0; f < solid.faces.length; f++) {
            if (project(r, solid.normals[f])[2] < MIN_VISIBLE_NORMAL_Z) continue;
            int[] loop = solid.faces[f];
            double[] previous = project(r, solid.verts[loop[loop.length - 1]]);
            double twiceArea = 0;
            for (int vertex : loop) {
                double[] current = project(r, solid.verts[vertex]);
                twiceArea += previous[0] * current[1] - previous[1] * current[0];
                previous = current;
            }
            area[f] = Math.abs(twiceArea) / 2;
            y[f] = project(r, solid.centers[f])[1];
            largest = Math.max(largest, area[f]);
        }
        double highest = Double.POSITIVE_INFINITY;   // screen y grows downward
        for (int f = 0; f < area.length; f++) {
            if (area[f] >= largest * CLOSE_AREA) highest = Math.min(highest, y[f]);
        }
        int best = -1;
        for (int f = 0; f < area.length; f++) {
            if (area[f] < largest * CLOSE_AREA || y[f] > highest + LEVEL_HEIGHT) continue;
            if (best < 0 || area[f] > area[best] + 1e-9
                || (Math.abs(area[f] - area[best]) <= 1e-9 && y[f] < y[best])) best = f;
        }
        return best;
    }

    /**
     * The direction the number's top points, in model space. At rest (upright = 1) it is turned within its face so the
     * number reads upright on screen; while tumbling (0) it keeps its printed orientation.
     */
    public static double[] numberUp(Polyhedron solid, int f, double[] view, double upright) {
        double[] printed = solid.ups[f];
        if (upright <= 0) return printed;
        double[] n = solid.normals[f];
        // screen "up" (0,-1,0) expressed in model space: the transpose of the view rotation applied to it
        double[] screenUp = {-view[3], -view[4], -view[5]};
        double[] tangent = Polyhedron.sub(screenUp, Polyhedron.scale(n, Polyhedron.dot(n, screenUp)));
        if (Math.sqrt(Polyhedron.dot(tangent, tangent)) < 0.05) return printed;
        tangent = Polyhedron.norm(tangent);
        if (upright >= 1) return tangent;
        double[] mixed = Polyhedron.add(Polyhedron.scale(printed, 1 - upright), Polyhedron.scale(tangent, upright));
        return Math.sqrt(Polyhedron.dot(mixed, mixed)) < 0.05 ? tangent : Polyhedron.norm(mixed);
    }

    private static double luminance(Color color) {
        return (0.299 * color.getRed() + 0.587 * color.getGreen() + 0.114 * color.getBlue()) / 255;
    }

    private static Color inkFor(Color face) {
        return luminance(face) > 0.62 ? new Color(30, 30, 38, 235) : new Color(250, 250, 252, 240);
    }

    private static void drawNumber(Graphics2D g, double[] normal, double[] up, double[] center, double[] r,
                                   double c, double scale, Font font, Color ink, Color outline, int number,
                                   double glyphSize) {
        double[] u = Polyhedron.cross(normal, up);
        double[] pu = project(r, u), pv = project(r, up), pc = project(r, center);
        double cx = c + pc[0] * scale, cy = c + pc[1] * scale;
        String text = Integer.toString(number);
        if (number == 6 || number == 9) text += ".";
        double fontScale = glyphSize * scale / 100.0;
        AffineTransform at = new AffineTransform(pu[0] * fontScale, pu[1] * fontScale, -pv[0] * fontScale, -pv[1] * fontScale, cx, cy);
        var old = g.getTransform();
        g.transform(at);
        g.setFont(font);
        var fm = g.getFontMetrics();
        float tx = -fm.stringWidth(text) / 2f;
        float ty = (fm.getAscent() - fm.getDescent()) / 2f;
        if (outline != null) {
            var glyphs = font.createGlyphVector(g.getFontRenderContext(), text).getOutline(tx, ty);
            g.setColor(outline);
            g.setStroke(new java.awt.BasicStroke(16f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.draw(glyphs);
        }
        g.setColor(ink);
        g.drawString(text, tx, ty);
        g.setTransform(old);
    }

    private static double[] project(double[] r, double[] p) {
        return new double[] {r[0] * p[0] + r[1] * p[1] + r[2] * p[2], r[3] * p[0] + r[4] * p[1] + r[5] * p[2],
            r[6] * p[0] + r[7] * p[1] + r[8] * p[2]};
    }

    private static Color shade(Color base, double k) {
        int rr = (int) Math.min(255, base.getRed() * k * 1.25), gg = (int) Math.min(255, base.getGreen() * k * 1.25),
            bb = (int) Math.min(255, base.getBlue() * k * 1.25);
        return new Color(rr, gg, bb);
    }
}
