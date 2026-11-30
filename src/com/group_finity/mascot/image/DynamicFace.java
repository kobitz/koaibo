package com.group_finity.mascot.image;

import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.QuadCurve2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Experimental Koaibo LED-face layer. The animation still owns the body, visor,
 * anchors and movement; this replaces only the eye pixels in eligible frames.
 * No extra windows or per-tick bitmap creation: variants are shared by clones.
 */
public final class DynamicFace {
    public enum Expression { NEUTRAL, HAPPY, WARNING }

    private static final int[] FRAMES = { 1, 2, 3, 4, 25, 26, 27, 28, 29, 30, 31 };
    private static final Color[] HEAT_STOPS = {
        new Color( 96, 237, 255 ), new Color( 255, 225, 77 ),
        new Color( 255, 139, 44 ), new Color( 255, 64, 64 )
    };
    private static final int CACHE_LIMIT = 192;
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

    /** 0..12 quantized for a bounded cache. Sensor-unavailable is the default blue. */
    public static int heatStep(double celsius) {
        if( !Double.isFinite(celsius) || celsius < 0 ) return 0;
        return Math.max(0, Math.min(12, (int) Math.round((celsius - 45) * 12 / 45)));
    }

    public static Expression heatExpression(double celsius) {
        return celsius >= 90 ? Expression.WARNING : Expression.NEUTRAL;
    }

    public static Color heatColor(int step) {
        double t = Math.max(0, Math.min(12, step)) / 12.0 * 3;
        int first = Math.min(2, (int)t);
        double f = t - first;
        Color a = HEAT_STOPS[first], b = HEAT_STOPS[first + 1];
        return new Color( lerp(a.getRed(), b.getRed(), f),
                          lerp(a.getGreen(), b.getGreen(), f),
                          lerp(a.getBlue(), b.getBlue(), f) );
    }

    private static int lerp(int a, int b, double t) { return (int)Math.round(a + (b - a) * t); }

    public static MascotImage variant(MascotImage source, Expression expression, int heatStep) {
        if( source == null || source.getBufferedImage() == null ) return source;
        int step = Math.max(0, Math.min(12, heatStep));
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
        int mid = w / 2;
        int leftMin = w, leftMax = -1, rightMin = w, rightMax = -1;
        for( int x = 0; x < w; x++ ) if( columns[x] > 0 ) {
            if( x < mid ) { leftMin = Math.min(leftMin, x); leftMax = x; }
            else { rightMin = Math.min(rightMin, x); rightMax = x; }
        }
        if( leftMax < leftMin || rightMax < rightMin || maxY < minY ) return null;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        for( int y = 0; y < h; y++ ) for( int x = 0; x < w; x++ ) {
            int rgb = source.getRGB(x, y);
            int alpha = rgb >>> 24;
            int r = (rgb >>> 16) & 255, g = (rgb >>> 8) & 255, b = rgb & 255;
            if( alpha > 80 && g > 115 && b > 140 && g > r * 1.35 && b > r * 1.4 ) {
                double light = Math.max(g, b) / 255.0;
                if( expression == Expression.HAPPY || expression == Expression.WARNING ) {
                    boolean lit;
                    if( expression == Expression.HAPPY ) lit = false;
                    else if( x < mid ) lit = false; // Draw a crisp ! in its place below.
                    else lit = true;
                    if( !lit ) {
                        out.setRGB(x, y, (alpha << 24) | 0x080f1e);
                        continue;
                    }
                }
                int tr = (int)Math.round(target.getRed() * light);
                int tg = (int)Math.round(target.getGreen() * light);
                int tb = (int)Math.round(target.getBlue() * light);
                rgb = (alpha << 24) | (Math.min(255,tr) << 16)
                    | (Math.min(255,tg) << 8) | Math.min(255,tb);
            }
            out.setRGB(x, y, rgb);
        }
        if( expression == Expression.HAPPY || expression == Expression.WARNING ) {
            Graphics2D g = out.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(target);
                for( int eye = 0; eye < 2; eye++ ) {
                    int lo = eye == 0 ? leftMin : rightMin;
                    int hi = eye == 0 ? leftMax : rightMax;
                    float size = Math.max(1.5f, (hi - lo + 1) * .22f);
                    g.setStroke(new BasicStroke(size, BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                    float centerX = (lo + hi) * .5f;
                    if( expression == Expression.HAPPY ) {
                        // Two closed-eye smiles (inverted U), one on each side.
                        g.draw(new QuadCurve2D.Float(lo, minY + (maxY-minY)*.70f,
                            centerX, minY - (maxY-minY)*.12f,
                            hi, minY + (maxY-minY)*.70f));
                    } else if( eye == 0 ) {
                        g.drawLine(Math.round(centerX), minY + 1,
                            Math.round(centerX), minY + Math.round((maxY-minY)*.57f));
                        g.drawLine(Math.round(centerX), maxY - 1,
                            Math.round(centerX), maxY - 1);
                    }
                }
            } finally { g.dispose(); }
        }
        return out;
    }
}
