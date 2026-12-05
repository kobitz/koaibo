package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.geom.*;

/** A horizontal visor aperture swept along the locked target ray.
 * Paint coordinates are rotated and scaled by BeamEffect. */
public final class VisorBeamStyle {
    private VisorBeamStyle() { }

    public static String expression(int tick) {
        if (tick >= 46) return "NEUTRAL";
        if (tick >= 43 || tick < 8) return "visor_beam_dim";
        if (tick >= 18 && tick < 39) return "visor_beam_fire";
        return "visor_beam_charge";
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
    // The native slit is about 62 pixels wide on the 128px shime1.png.
    public static final double APERTURE = 62.0;

    /** Convert native, left-facing anchor offsets to actual drawn screen coordinates.
     * Koaibo's standing casting pose is 128x128, with a (64,128) anchor. */
    public static Point2D.Double origin(Rectangle rendered, boolean right, double ox, double oy) {
        double nativeX = 64 + ox;
        if (right) nativeX = 128 - nativeX;
        return new Point2D.Double(rendered.x + nativeX * rendered.width / 128.0,
            rendered.y + (128 + oy) * rendered.height / 128.0);
    }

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
    private static void glow(Graphics2D g, double x, double radius, Color c, double opacity) {
        if (radius <= 0 || opacity <= 0) return;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, 0), (float)radius,
            new float[]{0,.3f,1}, new Color[]{alpha(mixWhite(c,.5),opacity), alpha(c,opacity*.7),alpha(c,0)}));
        g.fill(new Ellipse2D.Double(x-radius,-radius,2*radius,2*radius));
    }
    public static void paint(Graphics2D g, double length, int tick, Color c, double angle) {
        if (tick < BeamEffect.CHARGE_TICKS || tick >= 47 || length < .5) return;
        int age = tick - BeamEffect.CHARGE_TICKS;
        if (tick < BeamEffect.END_TICKS) {
            double a = age < 11 ? 1 : Math.max(.12,1-(age-11)*.16);
            // The aperture remains a horizontal line, even on diagonal shots.
            // Width is a projection of the slit, not an independent fat stroke.
            double width = APERTURE;
            sweep(g,length,angle,width,7.0,alpha(c,.07*a));
            sweep(g,length,angle,width,4.0,alpha(c,.13*a));
            sweep(g,length,angle,width,1.8,alpha(c,.94*a));
            sweep(g,length,angle,width*.72,1.1,alpha(mixWhite(c,.58),a));
        }
        // Small colored contact flash at the locked target.
        double p = age / 20.0;
        glow(g,length,5+14*p,c,(1-p)*.75);
        if (age<10) {
            double r=3+age*1.1;
            g.setStroke(new BasicStroke(1.1f));g.setColor(alpha(c,(1-age/10.0)*.7));
            g.draw(new Ellipse2D.Double(length-r*.32,-r,r*.64,r*2));
        }
    }
}
