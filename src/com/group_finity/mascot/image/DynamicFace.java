package com.group_finity.mascot.image;

import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Experimental Koaibo LED-face layer. The animation still owns the body, visor,
 * anchors and movement; this rebuilds a clean visor beneath independent LEDs.
 * No extra windows or per-tick bitmap creation: variants are shared by clones.
 */
public final class DynamicFace {
    public enum Expression { NEUTRAL, HAPPY, WARNING }

    private static final int[] FRAMES = { 1, 2, 3, 4, 25, 26, 27, 28, 29, 30, 31 };
    private static final Color[] HEAT_STOPS = {
        new Color( 96, 237, 255 ), new Color( 77, 225, 122 ),
        new Color( 245, 222, 71 ), new Color( 255, 142, 51 ),
        new Color( 255, 64, 64 )
    };
    private static final int HEAT_STEPS = 28;
    private static final int CACHE_LIMIT = 320;
    private static final Map<Key, MascotImage> CACHE = new LinkedHashMap<>( 128, .75f, true ) {
        @Override protected boolean removeEldestEntry( Map.Entry<Key, MascotImage> e ) {
            return size() > CACHE_LIMIT;
        }
    };

    private record Key(MascotImage source, Expression expression, int heatStep) { }

    private DynamicFace() { }

    public static boolean supports(String set, MascotImage source) {
        if( !"koaibo".equalsIgnoreCase(set) || source == null ) return false;
        Path path = source.getSourcePath();
        if( path == null ) return false;
        String name = path.getFileName().toString();
        for( int number : FRAMES ) if( name.equalsIgnoreCase("shime" + number + ".png") ) return true;
        return false;
    }

    /** 0..28 gives approximately 1°C steps between 50 and 78°C. */
    public static int heatStep(double celsius) {
        if( !Double.isFinite(celsius) || celsius < 0 ) return 0;
        return Math.max(0, Math.min(HEAT_STEPS, (int) Math.round(celsius - 50)));
    }

    /** Generic percentage tracking: the same five-color ramp over 0..100%. */
    public static int usageStep(double percentage) {
        if( !Double.isFinite(percentage) || percentage < 0 ) return 0;
        return Math.max(0, Math.min(HEAT_STEPS,
            (int) Math.round(percentage * HEAT_STEPS / 100.0)));
    }

    public static Color heatColor(int step) {
        double t = Math.max(0, Math.min(HEAT_STEPS, step)) / (double)HEAT_STEPS * 4;
        int first = Math.min(3, (int)t);
        double f = t - first;
        Color a = HEAT_STOPS[first], b = HEAT_STOPS[first + 1];
        return new Color( lerp(a.getRed(), b.getRed(), f),
                          lerp(a.getGreen(), b.getGreen(), f),
                          lerp(a.getBlue(), b.getBlue(), f) );
    }

    private static int lerp(int a, int b, double t) { return (int)Math.round(a + (b - a) * t); }

    public static MascotImage variant(MascotImage source, Expression expression, int heatStep) {
        if( source == null || source.getBufferedImage() == null ) return source;
        int step = Math.max(0, Math.min(HEAT_STEPS, heatStep));
        Key key = new Key(source, expression, step);
        synchronized(CACHE) {
            MascotImage cached = CACHE.get(key);
            if( cached != null ) return cached;
            BufferedImage changed = recolor(source.getBufferedImage(), expression, heatColor(step));
            if( changed == null ) return source;
            MascotImage result = new MascotImage(changed, new Point(source.getCenter()));
            CACHE.put(key, result);
            return result;
        }
    }

    /** Package-visible pixel operation, also testable without a native window. */
    static BufferedImage recolor(BufferedImage source, Expression expression, Color target) {
        int w = source.getWidth(), h = source.getHeight();
        int[] columns = new int[w];
        int minY = h, maxY = -1;
        // Cyan emissive pixels are unique to Koaibo's eyes; shell purple and
        // visor glints are deliberately excluded. Preserve native pixel alpha.
        for( int y = 0; y < h; y++ ) for( int x = 0; x < w; x++ ) {
            int rgb = source.getRGB(x, y), a = rgb >>> 24;
            int r = (rgb >>> 16) & 255, g = (rgb >>> 8) & 255, b = rgb & 255;
            if( a > 80 && g > 115 && b > 140 && g > r * 1.35 && b > r * 1.4 ) {
                columns[x]++;
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
        }
        // Split at the valley BETWEEN the two detected eyes, not at the
        // image midpoint: Koaibo's face is off-center in several hop frames.
        // Weighted 1D k-means is stable even when LED glow bridges columns.
        double firstCenter = -1, secondCenter = -1;
        for(int x = 0; x < w; x++) if(columns[x] > 0) {
            if(firstCenter < 0) firstCenter = x;
            secondCenter = x;
        }
        if(firstCenter < 0 || firstCenter == secondCenter) return null;
        for(int iteration = 0; iteration < 8; iteration++) {
            double leftSum = 0, rightSum = 0, leftWeight = 0, rightWeight = 0;
            for(int x = 0; x < w; x++) if(columns[x] > 0) {
                if(Math.abs(x-firstCenter) <= Math.abs(x-secondCenter)) {
                    leftSum += x * columns[x]; leftWeight += columns[x];
                } else { rightSum += x * columns[x]; rightWeight += columns[x]; }
            }
            if(leftWeight > 0) firstCenter = leftSum/leftWeight;
            if(rightWeight > 0) secondCenter = rightSum/rightWeight;
        }
        int mid = (int)Math.round((firstCenter + secondCenter) / 2);
        int leftMin = w, leftMax = -1, rightMin = w, rightMax = -1;
        for( int x = 0; x < w; x++ ) if( columns[x] > 0 ) {
            if( x < mid ) { leftMin = Math.min(leftMin, x); leftMax = x; }
            else { rightMin = Math.min(rightMin, x); rightMax = x; }
        }
        if( leftMax < leftMin || rightMax < rightMin || maxY < minY ) return null;
        // Reconstruct the visor FIRST. Recoloring only saturated cyan leaves a
        // turquoise antialias halo; replacing a whole eye region removes that
        // halo and restores an uninterrupted dark glass surface.
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D copy = out.createGraphics();
        try { copy.drawImage(source, 0, 0, null); }
        finally { copy.dispose(); }
        eraseEye(source, out, leftMin, leftMax, minY, maxY);
        eraseEye(source, out, rightMin, rightMax, minY, maxY);

        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(target);
            for( int eye = 0; eye < 2; eye++ ) {
                int lo = eye == 0 ? leftMin : rightMin;
                int hi = eye == 0 ? leftMax : rightMax;
                float centerX = (lo + hi) * .5f;
                float eyeHeight = maxY - minY;
                if( expression == Expression.HAPPY ) {
                    // Match the wider, rounded ^-shaped eyes in shime86.png.
                    // A soft glow and a thicker stroke read better at native
                    // mascot size while the detected centers keep them separate.
                    float spread = Math.max(1.5f, (hi-lo+1)*.22f);
                    float width = Math.max(1.8f, (hi-lo+1)*.30f);
                    QuadCurve2D.Float arc = new QuadCurve2D.Float(
                        lo - spread, minY + eyeHeight*.79f,
                        centerX, minY - eyeHeight*.18f,
                        hi + spread, minY + eyeHeight*.79f);
                    g.setColor(new Color(target.getRed(), target.getGreen(),
                        target.getBlue(), 75));
                    g.setStroke(new BasicStroke(width+2.0f, BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                    g.draw(arc);
                    g.setColor(target);
                    g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                    g.draw(arc);
                } else if( expression == Expression.WARNING && eye == 0 ) {
                    float width = Math.max(1.5f, (hi-lo)*.24f);
                    g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                    g.drawLine(Math.round(centerX), minY+1,
                        Math.round(centerX), minY + Math.round(eyeHeight*.55f));
                    g.drawLine(Math.round(centerX), maxY-1,
                        Math.round(centerX), maxY-1);
                } else {
                    // Normal pill LEDs are composed independently of the body.
                    float width = Math.max(2.0f, hi - lo + 1f);
                    float height = Math.max(3.0f, maxY - minY + 1f);
                    g.fill(new RoundRectangle2D.Float(centerX-width*.5f, minY,
                        width, height, width, width));
                }
            }
        } finally { g.dispose(); }
        return out;
    }

    private static void eraseEye(BufferedImage src, BufferedImage dest,
                                 int eyeMinX, int eyeMaxX, int eyeMinY, int eyeMaxY) {
        int left = Math.max(0, eyeMinX - 4);
        int right = Math.min(src.getWidth()-1, eyeMaxX + 4);
        int top = Math.max(0, eyeMinY - 4);
        int bottom = Math.min(src.getHeight()-1, eyeMaxY + 4);
        for(int y = top; y <= bottom; y++) {
            int lc = src.getRGB(left, y), rc = src.getRGB(right, y);
            double fy = Math.min(1, Math.min((y-top)/3.0, (bottom-y)/3.0));
            for(int x = left; x <= right; x++) {
                double t = (x-left)/(double)Math.max(1, right-left);
                int original = src.getRGB(x, y);
                int a = original >>> 24;
                if(a == 0) continue;
                // Horizontal inpainting follows the visor's own shading and
                // feathers into untouched pixels at the top/bottom boundaries.
                double opacity = fy;
                int red = blend((original >>> 16)&255,
                    lerp((lc >>> 16)&255, (rc >>> 16)&255, t), opacity);
                int green = blend((original >>> 8)&255,
                    lerp((lc >>> 8)&255, (rc >>> 8)&255, t), opacity);
                int blue = blend(original&255, lerp(lc&255, rc&255, t), opacity);
                dest.setRGB(x, y, (a << 24) | (red << 16) | (green << 8) | blue);
            }
        }
    }

    private static int blend(int a, int b, double t) { return lerp(a, b, t); }
}
