package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.geom.*;

/**
 * A rippling ribbon along the locked target ray for water and psychic moves: two interleaved sine waves with a soft glow,
 * ripple rings while charging and where it lands. Paint coordinates are rotated and scaled by {@link BeamEffect}: the ray
 * runs from 0 to {@code length} on the x axis. A pure function of the geometry, tick and colour, so it is testable.
 */
public final class WavyBeamStyle {
    private WavyBeamStyle() { }

    public static final double WAVELENGTH = 58;

    private static Color alpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(255 * Math.max(0, Math.min(1, a))));
    }

    private static Color mixWhite(Color c, double t) {
        return new Color((int) Math.round(c.getRed() + (255 - c.getRed()) * t), (int) Math.round(c.getGreen() + (255 - c.getGreen()) * t),
            (int) Math.round(c.getBlue() + (255 - c.getBlue()) * t));
    }

    /** Height of the wave at distance {@code x} along a ray of {@code length}: tapers to nothing at both ends. */
    public static double offset(double x, double length, int tick, double amplitude, double phase) {
        double taper = Math.min(1, Math.min(x / 36, (length - x) / 36));
        if (taper <= 0) return 0;
        return Math.sin(x / WAVELENGTH * Math.PI * 2 - tick * .55 + phase) * amplitude * taper;
    }

    /** Vertices of one ribbon from (0,0) to (length,0). */
    public static double[][] ribbon(double length, int tick, double amplitude, double phase) {
        int segments = Math.max(4, (int) Math.ceil(length / 5));
        double[][] points = new double[segments + 1][2];
        for (int i = 0; i <= segments; i++) {
            points[i][0] = length * i / segments;
            points[i][1] = offset(points[i][0], length, tick, amplitude, phase);
        }
        return points;
    }

    private static Path2D.Double path(double[][] points) {
        var path = new Path2D.Double();
        path.moveTo(points[0][0], points[0][1]);
        for (int i = 1; i < points.length; i++) path.lineTo(points[i][0], points[i][1]);
        return path;
    }

    private static void stroke(Graphics2D g, Shape shape, double width, Color c) {
        g.setStroke(new BasicStroke((float) Math.max(.5, width), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c);
        g.draw(shape);
    }

    private static void rings(Graphics2D g, double x, double progress, double maxRadius, Color c, double a) {
        var center = new Point2D.Double(x, 0);
        double halo = maxRadius * (.5 + .5 * progress);
        g.setPaint(new RadialGradientPaint(center, (float) Math.max(2, halo), new float[] { 0, 1 },
            new Color[] { alpha(mixWhite(c, .8), .5 * a), alpha(c, 0) }));
        g.fill(new Ellipse2D.Double(x - halo, -halo, 2 * halo, 2 * halo));
        for (int i = 0; i < 3; i++) {
            double p = (progress + i / 3.0) % 1.0, r = 4 + maxRadius * p;
            stroke(g, new Ellipse2D.Double(x - r, -r, 2 * r, 2 * r), 2.4 * (1 - p) + .8, alpha(mixWhite(c, .5), a * (1 - p) * .8));
        }
    }

    public static void paint(Graphics2D g, double length, int tick, Color c, BeamProfile profile, boolean fromSky) {
        if (tick < 4 || tick >= 47 || length < .5) return;
        if (tick < BeamEffect.CHARGE_TICKS) {
            double progress = (tick - 4) / (double) (BeamEffect.CHARGE_TICKS - 4);
            rings(g, fromSky ? length : 0, progress, 14 + 34 * progress, c, .35 + .6 * progress);
            return;
        }
        int age = tick - BeamEffect.CHARGE_TICKS;
        if (tick < BeamEffect.END_TICKS) {
            double a = BeamEffect.shaftOpacity(true, age);
            double amplitude = Math.min(22, 9 + profile.thickness() * .8 + length * .01);
            double thickness = Math.max(1.5, profile.thickness());
            var first = path(ribbon(length, tick, amplitude, 0));
            var second = path(ribbon(length, tick, amplitude, Math.PI));
            stroke(g, first, thickness * 4.2, alpha(c, .09 * a));
            stroke(g, second, thickness * 4.2, alpha(c, .09 * a));
            stroke(g, second, thickness * 1.5, alpha(c, .5 * a));
            stroke(g, second, thickness * .55, alpha(mixWhite(c, .7), .8 * a));
            stroke(g, first, thickness * 1.9, alpha(c, .6 * a));
            stroke(g, first, thickness * .8, alpha(mixWhite(c, .85), a));
        }
        double a = BeamEffect.contactOpacity(true, age);
        if (a > 0) rings(g, length, Math.min(1, age / 17.0), profile.impactRadius() + 10, c, a);
    }
}
