package com.group_finity.mascot.effect;

import java.awt.Color;
import java.awt.geom.Point2D;

/** Immutable, per-cast visual parameters. Dimensions are native sprite pixels.
 * The default values preserve the original built-in visor preset. */
public record BeamProfile(double aperture, double thickness, double impactRadius,
                          int charge, int fire, int fade,
                          String dimExpression, String chargeExpression,
                          String fireExpression, String recoverExpression) {
    public static final BeamProfile DEFAULT = new BeamProfile(62, 5, 37, 26, 17, 5,
        "visor_beam_dim", "visor_beam_charge", "visor_beam_fire", "NEUTRAL");

    public BeamProfile {
        aperture = bounded(aperture, 62, 0, 512);
        thickness = bounded(thickness, 5, 0.5, 128);
        // The contact sphere must conceal both ends of the widest beam cap.
        double minimum = aperture * .5 + Math.max(10, thickness * 2) * .5 + 1;
        impactRadius = Math.max(minimum, bounded(impactRadius, minimum, 0, 512));
        charge = duration(charge, 26);
        fire = duration(fire, 17);
        fade = duration(fade, 5);
    }
    private static double bounded(double n,double fallback,double min,double max) {
        return Double.isFinite(n) ? Math.max(min,Math.min(max,n)) : fallback;
    }
    private static int duration(int n,int fallback) { return n <= 0 ? fallback : Math.min(n,10000); }

    /** Map authored animation progress onto the existing effect phases, preserving
     * every legacy tick at default timings. Values are relative phase weights. */
    public int effectTick(int time,int animationDuration) {
        long d=Math.max(1,animationDuration);
        long pos=(long)Math.max(0,time)*(charge+fire+fade);
        long chargeEnd=charge*d, fireEnd=(charge+fire)*d;
        if(pos<chargeEnd) return (int)(pos*26/chargeEnd);
        if(pos<fireEnd) return 26+(int)((pos-chargeEnd)*17/(fire*d));
        return 43+(int)Math.min(4,(pos-fireEnd)*5/(fade*d));
    }
    public String expression(int tick) {
        if(tick>=46) return recoverExpression;
        if(tick>=43 || tick<8) return dimExpression;
        if(tick>=18 && tick<39) return fireExpression;
        return chargeExpression;
    }
    /** A fixed RGB override or null for the existing face-color source. */
    public static Color fixedColor(String value) {
        if(value==null || !value.matches("#[0-9a-fA-F]{6}")) return null;
        return new Color(Integer.parseInt(value.substring(1),16));
    }
    public double padding() { return Math.max(100,impactRadius+22); }

    /** Screen anchor and actual native-to-screen scale of the displayed pose. */
    public record RenderPose(double anchorX,double anchorY,double scaleX,double scaleY) {
        public Point2D.Double origin(boolean right,double ox,double oy) {
            return new Point2D.Double(anchorX+(right?-ox:ox)*scaleX,anchorY+oy*scaleY);
        }
    }
}
