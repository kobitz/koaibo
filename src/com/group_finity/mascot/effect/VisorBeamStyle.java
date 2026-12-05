package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.geom.*;

/** A horizontal visor aperture swept along the locked target ray.
 * Paint coordinates are rotated and scaled by BeamEffect. */
public final class VisorBeamStyle {
    private VisorBeamStyle() { }

    public static String expression(int tick) {
        return BeamProfile.DEFAULT.expression(tick);
    }

    private static Color alpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(),
            (int)Math.round(255 * Math.max(0, Math.min(1, a))));
    }
    private static Color mixWhite(Color c, double t) {
        return new Color((int)Math.round(c.getRed()+(255-c.getRed())*t),
            (int)Math.round(c.getGreen()+(255-c.getGreen())*t),
            (int)Math.round(c.getBlue()+(255-c.getBlue())*t));
    }
    // Legacy preset constants remain available to existing callers and tests.
    public static final double APERTURE = BeamProfile.DEFAULT.aperture();
    public static final double MIN_THICKNESS = BeamProfile.DEFAULT.thickness();
    public static final double IMPACT_RADIUS = BeamProfile.DEFAULT.impactRadius();

    /** In the ray's local coordinates, a screen-horizontal vector is
     * (cos(angle), -sin(angle)). Both caps stay parallel to the visor. */
    public static Path2D.Double aperture(double len, double angle, double width) {
        double u = Math.cos(angle) * width * .5;
        double v = -Math.sin(angle) * width * .5;
        Path2D.Double shape = new Path2D.Double();
        shape.moveTo(-u,-v);
        shape.lineTo(u,v);
        shape.lineTo(len+u,v);
        shape.lineTo(len-u,-v);
        shape.closePath();
        return shape;
    }
    private static void sweep(Graphics2D g, double len, double angle, double width,
                              double thickness, Color c) {
        Path2D.Double shape=aperture(len,angle,width);
        g.setColor(c);
        g.fill(shape);
        // Even at exactly zero angle (zero polygon area) retain a thin LED ray.
        g.setStroke(new BasicStroke((float)thickness,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }
    /** Circular, palette-matched contact effect. Keep its opaque silhouette
     * fixed while the beam exists, then fade it after the beam disappears.
     * In local coordinates the circle is invariant under ray rotation. */
    static void impact(Graphics2D g, double x, int age, Color c) {
        impact(g,x,age,c,BeamProfile.DEFAULT);
    }
    static void impact(Graphics2D g, double x, int age, Color c, BeamProfile profile) {
        int firingTicks = BeamEffect.END_TICKS - BeamEffect.CHARGE_TICKS;
        double a = age < firingTicks ? 1.0 : Math.max(0, (21.0-age)/4.0);
        if (a <= 0) return;
        double r = profile.impactRadius();
        double pulse = .5 + .5*Math.sin(age*.85);
        double haloRadius = r + 12 + 3*pulse;
        Point2D center = new Point2D.Double(x, 0);
        g.setPaint(new RadialGradientPaint(center,(float)haloRadius,
            new float[]{0,.65f,1},new Color[]{alpha(c,.6*a),alpha(c,.36*a),alpha(c,0)}));
        g.fill(new Ellipse2D.Double(x-haloRadius,-haloRadius,2*haloRadius,2*haloRadius));
        // All stops are opaque during the shot: the trapezoid end cannot
        // show through the sphere, even at maximum vertical width.
        g.setPaint(new RadialGradientPaint(center,(float)r,
            new float[]{0,.36f,.70f,.91f,1},new Color[]{
                alpha(mixWhite(c,.94),a),alpha(mixWhite(c,.78),a),
                alpha(mixWhite(c,.40+.12*pulse),a),alpha(c,a),alpha(mixWhite(c,.20),a)}));
        g.fill(new Ellipse2D.Double(x-r,-r,2*r,2*r));
        // A restrained pulse around the contact, like the spell impact,
        // rather than an elongated ring that changes with the aim angle.
        double ringRadius=r+3+3*pulse;
        g.setColor(alpha(mixWhite(c,.55),(.18+.14*pulse)*a));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(new Ellipse2D.Double(x-ringRadius,-ringRadius,2*ringRadius,2*ringRadius));
    }
    public static void paint(Graphics2D g, double length, int tick, Color c, double angle) {
        paint(g,length,tick,c,angle,BeamProfile.DEFAULT);
    }
    public static void paint(Graphics2D g, double length, int tick, Color c, double angle, BeamProfile profile) {
        if (tick < BeamEffect.CHARGE_TICKS || tick >= 47 || length < .5) return;
        int age = tick - BeamEffect.CHARGE_TICKS;
        if (tick < BeamEffect.END_TICKS) {
            double a = age < 11 ? 1 : Math.max(.12,1-(age-11)*.16);
            // The aperture remains a horizontal line, even on diagonal shots.
            // Width is a projection of the slit, not an independent fat stroke.
            double width = profile.aperture(), thickness = profile.thickness();
            sweep(g,length,angle,width,Math.max(10,thickness*2),alpha(c,.07*a));
            sweep(g,length,angle,width,thickness*1.4,alpha(c,.13*a));
            sweep(g,length,angle,width,thickness,alpha(c,.94*a));
            sweep(g,length,angle,width*.72,thickness*.52,alpha(mixWhite(c,.58),a));
        }
        impact(g,length,age,c,profile);
    }
}
