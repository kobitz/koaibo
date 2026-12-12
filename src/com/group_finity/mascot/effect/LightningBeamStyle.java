package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.geom.*;
import java.util.Random;

/**
 * A jagged lightning bolt along the locked target ray, with charge sparks, side branches and an impact flash.
 * Paint coordinates are rotated and scaled by {@link BeamEffect}: the ray runs from 0 to {@code length} on the x axis.
 * The bolt shape changes every second tick and is a pure function of the geometry, tick and colour, so it is testable.
 */
public final class LightningBeamStyle {
    private LightningBeamStyle() { }

    private static Color alpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(255 * Math.max(0, Math.min(1, a))));
    }

    private static Color mixWhite(Color c, double t) {
        return new Color((int) Math.round(c.getRed() + (255 - c.getRed()) * t), (int) Math.round(c.getGreen() + (255 - c.getGreen()) * t),
            (int) Math.round(c.getBlue() + (255 - c.getBlue()) * t));
    }

    /** Vertices of the bolt from (0,0) to (length,0): evenly spaced along the ray, pushed sideways at random, ends pinned. */
    public static double[][] bolt(double length, long seed, double spacing, double amplitude)
    {
        int segments = Math.max(2, (int) Math.round(length / Math.max(4, spacing)));
        var random = new Random(seed);
        double[][] points = new double[segments + 1][2];
        for (int i = 0; i <= segments; i++)
        {
            points[i][0] = length * i / segments;
            points[i][1] = i == 0 || i == segments ? 0 : (random.nextDouble() * 2 - 1) * amplitude;
        }
        return points;
    }

    private static Path2D.Double path(double[][] points)
    {
        var path = new Path2D.Double();
        path.moveTo(points[0][0], points[0][1]);
        for (int i = 1; i < points.length; i++) path.lineTo(points[i][0], points[i][1]);
        return path;
    }

    private static void stroke(Graphics2D g, Shape shape, double width, Color c)
    {
        g.setStroke(new BasicStroke((float) Math.max(.5, width), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c);
        g.draw(shape);
    }

    /** Short crackling arcs around a point, growing with charge progress 0..1. */
    private static void sparks(Graphics2D g, double x, double progress, Color c, long seed)
    {
        var random = new Random(seed);
        double reach = 10 + 44 * progress;
        int arcs = 4 + (int) (6 * progress);
        for (int i = 0; i < arcs; i++)
        {
            double angle = random.nextDouble() * Math.PI * 2, length = reach * (.4 + random.nextDouble() * .6);
            double[][] arc = bolt(length, random.nextLong(), 8, 5);
            var shape = new AffineTransform();
            shape.translate(x, 0);
            shape.rotate(angle);
            var transformed = shape.createTransformedShape(path(arc));
            stroke(g, transformed, 3.4, alpha(c, .22 * progress + .1));
            stroke(g, transformed, 1.2, alpha(mixWhite(c, .8), .55 + .4 * progress));
        }
        double r = 4 + 10 * progress;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, 0), (float) (r * 2.2), new float[] { 0, 1 },
            new Color[] { alpha(mixWhite(c, .85), .55 * progress + .15), alpha(c, 0) }));
        g.fill(new Ellipse2D.Double(x - r * 2.2, -r * 2.2, r * 4.4, r * 4.4));
    }

    static void impact(Graphics2D g, double x, int age, Color c, BeamProfile profile, long seed)
    {
        double a = BeamEffect.contactOpacity(true, age);
        if (a <= 0) return;
        double r = profile.impactRadius();
        var center = new Point2D.Double(x, 0);
        double halo = r + 14 - Math.min(8, age);
        g.setPaint(new RadialGradientPaint(center, (float) halo, new float[] { 0, .55f, 1 },
            new Color[] { alpha(mixWhite(c, .9), .75 * a), alpha(c, .38 * a), alpha(c, 0) }));
        g.fill(new Ellipse2D.Double(x - halo, -halo, 2 * halo, 2 * halo));
        var random = new Random(seed);
        for (int i = 0; i < 9; i++)
        {
            double angle = random.nextDouble() * Math.PI * 2, length = r * (.5 + random.nextDouble() * .9);
            var transform = new AffineTransform();
            transform.translate(x, 0);
            transform.rotate(angle);
            var shape = transform.createTransformedShape(path(bolt(length, random.nextLong(), 7, 4)));
            stroke(g, shape, 2.6, alpha(c, .3 * a));
            stroke(g, shape, 1, alpha(mixWhite(c, .85), .9 * a));
        }
    }

    public static void paint(Graphics2D g, double length, int tick, Color c, double angle, BeamProfile profile, boolean fromSky)
    {
        if (tick < 4 || tick >= 47 || length < .5) return;
        long seed = Double.hashCode(length) * 31L + (tick / 2) * 7919L + c.getRGB();
        if (tick < BeamEffect.CHARGE_TICKS)
        {
            double progress = (tick - 4) / (double) (BeamEffect.CHARGE_TICKS - 4);
            sparks(g, fromSky ? length : 0, progress, c, seed);
            return;
        }
        int age = tick - BeamEffect.CHARGE_TICKS;
        if (tick < BeamEffect.END_TICKS)
        {
            double a = BeamEffect.shaftOpacity(true, age) * (tick % 2 == 0 ? 1 : .82);
            double amplitude = Math.min(30, 8 + length * .05);
            double[][] points = bolt(length, seed, 26, amplitude);
            var shape = path(points);
            double thickness = Math.max(1.5, profile.thickness() * .8);
            stroke(g, shape, thickness * 5, alpha(c, .10 * a));
            stroke(g, shape, thickness * 2.4, alpha(c, .45 * a));
            stroke(g, shape, thickness * .9, alpha(mixWhite(c, .9), a));
            var random = new Random(seed ^ 0x5DEECE66DL);
            for (int i = 0; i < 3; i++)
            {
                int from = 1 + random.nextInt(Math.max(1, points.length - 2));
                if (from >= points.length - 1) continue;
                double side = random.nextBoolean() ? 1 : -1, branch = 34 + random.nextDouble() * 58;
                var transform = new AffineTransform();
                transform.translate(points[from][0], points[from][1]);
                transform.rotate(side * (.45 + random.nextDouble() * .5));
                var limb = transform.createTransformedShape(path(bolt(branch, random.nextLong(), 14, 8)));
                stroke(g, limb, thickness * 1.6, alpha(c, .35 * a));
                stroke(g, limb, thickness * .55, alpha(mixWhite(c, .85), .85 * a));
            }
        }
        impact(g, length, age, c, profile, seed + 17);
    }
}
