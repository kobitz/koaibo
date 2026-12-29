package com.group_finity.mascot.image;

import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.geom.Path2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Optional mascot LED-face layer. The animation still owns the body, visor,
 * anchors and movement; this rebuilds a clean visor beneath independent LEDs.
 * No extra windows or per-tick bitmap creation: variants are shared by clones.
 */
public final class DynamicFace {
    public enum Expression {
        ORIGINAL, NEUTRAL, HAPPY, SQUINT, SLEEPY, ANGRY,
        SAD, RELAXED, SURPRISED, WARNING
    }

    private static final int HEAT_STEPS = FaceColorProfile.STEPS;
    private static final int CACHE_LIMIT = 320;
    // Detection runs at original sprite resolution, once per frame (including misses).
    private static final Map<MascotImage, java.util.Optional<PaintedEyes.Pair>> PAINTED_EYES =
        new java.util.WeakHashMap<>();
    private static final Map<Key, MascotImage> CACHE = new LinkedHashMap<>( 128, .75f, true ) {
        @Override protected boolean removeEldestEntry( Map.Entry<Key, MascotImage> e ) {
            return size() > CACHE_LIMIT;
        }
    };

    private record Key(MascotImage source, String expression, int rgb,
                       int orientation, long templateVersion, FaceDefinition definition, String disguiseStyle) { }

    private DynamicFace() { }

    /** Case-insensitive XML name; null/blank/default inherits the menu choice. */
    public static Expression parseExpression(String value) {
        if(value == null || value.isBlank() || value.equalsIgnoreCase("DEFAULT")) return null;
        if(value.equalsIgnoreCase("EXCLAMATION")) return Expression.WARNING;
        try { return Expression.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT)); }
        catch(IllegalArgumentException ignored) { return null; }
    }

    /** Normalize an XML/menu expression name; unknown custom names are valid IDs. */
    public static String normalizeExpressionId(String value) {
        if(value==null || value.isBlank() || "DEFAULT".equalsIgnoreCase(value.trim())) return null;
        String id=value.trim().toLowerCase(java.util.Locale.ROOT);
        if(id.equals("exclamation")) return "WARNING";
        Expression builtin=parseExpression(id);
        if(builtin!=null) return builtin.name();
        return FaceExpressionLibrary.idFor(id+".png")==null ? null : id;
    }

    public static boolean supports(String set, MascotImage source) {
        if( source == null || FaceDefinition.forSet(set)==null ) return false;
        Path path = source.getSourcePath();
        if( path == null ) return false;
        return path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png");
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
        return FaceColorProfile.DEFAULT.colorAt(step);
    }

    private static FaceColorProfile profile(FaceDefinition definition) {
        return definition==null ? FaceColorProfile.DEFAULT : definition.colorProfile();
    }

    private static int lerp(int a, int b, double t) { return (int)Math.round(a + (b - a) * t); }

    public static MascotImage variant(MascotImage source, Expression expression, int heatStep,
                                      int orientationDegrees) {
        return variant(source,source,expression.name(),heatStep,orientationDegrees);
    }

    public static MascotImage variant(MascotImage source, MascotImage original,
                                      String expressionId, int heatStep,
                                      int orientationDegrees) {
        return variant(source,original,expressionId,heatStep,orientationDegrees,null);
    }

    /** Explicit colors use the same bounded cache as sensor palette colors. */
    public static MascotImage variant(MascotImage source, MascotImage original,
                                      String expressionId, int heatStep,
                                      int orientationDegrees,Color override) {
        if( source == null || source.getBufferedImage() == null ) return source;
        FaceDefinition definition=original==null ? null : FaceDefinition.forImage(original.getSourcePath());
        if(definition==null) return source;
        String id=normalizeExpressionId(expressionId);
        if(id==null) id="ORIGINAL";
        Expression builtin=parseExpression(id);
        // Prefer editable PNGs for both built-in and user-defined expressions.
        // Missing built-in PNGs still fall back to their original Java drawing.
        FaceExpressionLibrary.Template template=builtin==Expression.ORIGINAL ? null
            : FaceExpressionLibrary.find(original==null ? null : original.getSourcePath(),
                id.toLowerCase(java.util.Locale.ROOT));
        if(builtin==null && template==null) builtin=Expression.ORIGINAL;
        int step = Math.max(0, Math.min(HEAT_STEPS, heatStep));
        Color color=override!=null ? override : profile(definition).colorAt(step);
        Key key = new Key(source, id, color.getRGB(), orientationDegrees,
            template==null ? 0 : template.version(),definition,null);
        synchronized(CACHE) {
            MascotImage cached = CACHE.get(key);
            if( cached != null ) return cached;
            BufferedImage changed = builtin == Expression.ORIGINAL
                ? recolorOriginal(source.getBufferedImage(), color,
                    definition,original,orientationDegrees)
                : recolorOriented(source.getBufferedImage(), builtin, template,
                    color, orientationDegrees,definition,original);
            if( changed == null || changed == source.getBufferedImage() ) {
                CACHE.put(key,source);
                return source;
            }
            MascotImage result = new MascotImage(changed, new Point(source.getCenter()), source.getLightRgb());
            CACHE.put(key, result);
            return result;
        }
    }

    /** Carry the original pack's LEDs onto another pack's frames. */
    public static MascotImage disguise(MascotImage source, MascotImage original, String style,
                                       String expression, Color color) {
        if (source == null || source.getBufferedImage() == null || original == null) return source;
        String id = normalizeExpressionId(expression);
        if (id == null || id.equals("ORIGINAL")) id = "NEUTRAL";
        var template = FaceExpressionLibrary.find(Path.of("img", style, "shime1.png"),
            id.toLowerCase(java.util.Locale.ROOT));
        Expression builtin = parseExpression(id);
        if (builtin == null) builtin = Expression.NEUTRAL;
        int orientation = orientationHint(original);
        FaceDefinition geometry = FaceDefinition.forImage(original.getSourcePath());
        Key key = new Key(source, id, color.getRGB(), orientation,
            template == null ? 0 : template.version(), geometry, style);
        synchronized (CACHE) {
            MascotImage cached = CACHE.get(key);
            if (cached != null) return cached;
            BufferedImage image = source.getBufferedImage();
            EyeLayout layout = EyeLayout.manual(image, geometry, original, orientation);
            if (layout == null && geometry != null && geometry.detectOriginalEyes())
                layout = EyeLayout.detect(image, orientation, geometry.colorProfile());
            if (layout == null && original.getBufferedImage() != null) {
                var eyes = PAINTED_EYES.computeIfAbsent(original, frame ->
                    java.util.Optional.ofNullable(PaintedEyes.find(frame.getBufferedImage())));
                if (eyes.isPresent()) layout = alignDisguiseEyes(image, original.getBufferedImage(), eyes.get());
            }
            if (layout == null) layout = estimateDisguiseEyes(image);
            BufferedImage painted = recolorWithLayout(image, builtin, template, color, layout,
                FaceDefinition.forSet(style), true);
            MascotImage result = painted == image ? source :
                new MascotImage(painted, new Point(source.getCenter()), source.getLightRgb());
            CACHE.put(key, result);
            return result;
        }
    }

    private static EyeLayout alignDisguiseEyes(BufferedImage image, BufferedImage original,
                                                PaintedEyes.Pair pair) {
        double sx = (double) image.getWidth() / original.getWidth();
        double sy = (double) image.getHeight() / original.getHeight();
        double dx = (pair.right().x() - pair.left().x()) * sx;
        double dy = (pair.right().y() - pair.left().y()) * sy;
        double spacing = Math.hypot(dx, dy);
        EyeBounds[] bounds = {new EyeBounds(), new EyeBounds()};
        PaintedEyes.Eye[] eyes = {pair.left(), pair.right()};
        for (int i = 0; i < bounds.length; i++) {
            double center = (i == 0 ? -.5 : .5) * spacing;
            double halfWidth = Math.max(1, eyes[i].width() * sx / 2);
            double halfHeight = Math.max(1, eyes[i].height() * sy / 2);
            bounds[i].add(center - halfWidth, -halfHeight);
            bounds[i].add(center + halfWidth, halfHeight);
        }
        return new EyeLayout((pair.left().x() + pair.right().x() + 1) * sx / 2 - .5,
            (pair.left().y() + pair.right().y() + 1) * sy / 2 - .5, Math.atan2(dy, dx), bounds);
    }

    private static EyeLayout estimateDisguiseEyes(BufferedImage image) {
        int top = image.getHeight(), bottom = -1;
        for (int y = 0; y < image.getHeight(); y++)
            for (int x = 0; x < image.getWidth(); x++)
                if ((image.getRGB(x, y) >>> 24) >= 128) {
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                }
        if (bottom - top < 6) return null;
        int row = top + (bottom - top) * 3 / 10;
        int left = image.getWidth(), right = -1;
        for (int x = 0; x < image.getWidth(); x++)
            if ((image.getRGB(x, row) >>> 24) >= 128) {
                left = Math.min(left, x);
                right = x;
            }
        if (right - left < 5) return null;
        double spacing = (right - left) * .32;
        EyeBounds[] eyes = {new EyeBounds(), new EyeBounds()};
        for (int i = 0; i < eyes.length; i++) {
            double center = (i == 0 ? -.5 : .5) * spacing;
            eyes[i].add(center - spacing * .22, -spacing * .28);
            eyes[i].add(center + spacing * .22, spacing * .28);
        }
        return new EyeLayout((left + right) * .5, row, 0, eyes);
    }

    public static MascotImage variant(MascotImage source, Expression expression, int heatStep) {
        return variant(source,expression,heatStep,Integer.MIN_VALUE);
    }

    /** Orientation overrides in face.xml disambiguate reversed or rolling poses. */
    public static int orientationHint(MascotImage original) {
        if(original == null || original.getSourcePath() == null) return Integer.MIN_VALUE;
        FaceDefinition definition=FaceDefinition.forImage(original.getSourcePath());
        return orientationHintForFrame(definition,original.getSourcePath().getFileName().toString(),original.isSourceFlipped());
    }

    static int orientationHintForFrame(FaceDefinition definition,String frameName,boolean flipped) {
        FaceDefinition.Frame frame=definition==null ? null : definition.frame(frameName);
        int angle=frame==null ? Integer.MIN_VALUE : frame.rotation();
        return angle==Integer.MIN_VALUE ? angle : flipped ? -angle : angle;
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

    /** Preserve the source frame's expression (blinks, smiles, slits, etc.)
     * while recoloring both the bright LEDs and their dim antialiased glow. */
    static BufferedImage recolorOriginal(BufferedImage src, Color target) {
        return recolorOriginal(src,target,FaceColorProfile.DEFAULT);
    }

    private static BufferedImage recolorOriginal(BufferedImage src,Color target,FaceColorProfile colors) {
        return recolorPixels(src, target, colors, null);
    }

    private static BufferedImage recolorPixels(BufferedImage src, Color target, FaceColorProfile colors, EyeLayout layout) {
        int width = src.getWidth(), height = src.getHeight();
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            src.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                int p = row[x];
                int a = p >>> 24, r = (p >>> 16)&255, g = (p >>> 8)&255, b = p&255;
                if (!colors.recolors(a,r,g,b)) continue;
                if (layout != null) {
                    double dx=x-layout.cx, dy=y-layout.cy;
                    double u=dx*layout.cos+dy*layout.sin, v=-dx*layout.sin+dy*layout.cos;
                    boolean inEyes=false;
                    for (EyeBounds eye : layout.eyes) {
                        if (u>=eye.minU-2 && u<=eye.maxU+2 && v>=eye.minV-2 && v<=eye.maxV+2) {
                            inEyes=true;
                            break;
                        }
                    }
                    if (!inEyes) continue;
                }
                double brightness = colors.brightness(r,g,b);
                row[x] = (a << 24) | ((int)(target.getRed()*brightness) << 16)
                    | ((int)(target.getGreen()*brightness) << 8)
                    | (int)(target.getBlue()*brightness);
            }
            result.setRGB(0, y, width, 1, row, 0, width);
        }
        return result;
    }

    /** Pack-safe original recoloring. Never use global cyan detection unless
     * the author explicitly opted in; clothes and decorations are not eyes. */
    static BufferedImage recolorOriginal(BufferedImage src,Color target,
                                         FaceDefinition definition,MascotImage original,
                                         int orientation) {
        if(definition==null) return src;
        EyeLayout layout=EyeLayout.manual(src,definition,original,orientation);
        if(layout==null && definition.detectOriginalEyes())
            layout=EyeLayout.detect(src,orientation,profile(definition));
        if(layout==null) return src;
        return recolorPixels(src, target, profile(definition), layout);
    }

    /** General face mapping for climbing, rolling and tilted sprites. The two
     * LED clusters define a local face coordinate system which follows the art. */
    static BufferedImage recolorOriented(BufferedImage src, Expression expression, Color target) {
        return recolorOriented(src,expression,target,Integer.MIN_VALUE);
    }

    static BufferedImage recolorOriented(BufferedImage src, Expression expression,
                                        Color target, int orientationDegrees) {
        return recolorOriented(src,expression,null,target,orientationDegrees);
    }

    static BufferedImage recolorOriented(BufferedImage src, Expression expression,
                                        FaceExpressionLibrary.Template template,
                                        Color target, int orientationDegrees) {
        return recolorOriented(src,expression,template,target,orientationDegrees,null,null);
    }

    private static BufferedImage recolorOriented(BufferedImage src, Expression expression,
                                        FaceExpressionLibrary.Template template,Color target,
                                        int orientationDegrees,FaceDefinition definition,
                                        MascotImage originalImage) {
        EyeLayout layout=EyeLayout.manual(src,definition,originalImage,orientationDegrees);
        if(layout==null && (definition==null || definition.detectOriginalEyes()))
            layout=EyeLayout.detect(src,orientationDegrees,profile(definition));
        return recolorWithLayout(src,expression,template,target,layout,definition,false);
    }

    private static BufferedImage recolorWithLayout(BufferedImage src,Expression expression,
                                        FaceExpressionLibrary.Template template,Color target,
                                        EyeLayout layout,FaceDefinition definition,boolean disguise) {
        // No configured eye region: do not tint unrelated parts of opted-in packs.
        if(layout == null) return definition==null ? recolorOriginal(src,target) : src;
        final FaceColorProfile colors=profile(definition);
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D copy = out.createGraphics();
        try { copy.drawImage(src, 0, 0, null); }
        finally { copy.dispose(); }
        if(!disguise && (definition==null || definition.eraseOriginalEyes()))
            for(EyeBounds eye : layout.eyes) eraseOrientedEye(src, out, layout, eye,colors);

        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(layout.cx, layout.cy);
            g.rotate(layout.theta);
            if(template!=null) drawTemplate(g,template,target,layout,definition);
            for(int i = 0; i < 2; i++) {
                if(template!=null) break;
                EyeBounds eye = layout.eyes[i];
                float u = (float)((eye.minU+eye.maxU)*.5);
                float v = (float)((eye.minV+eye.maxV)*.5);
                float height = (float)Math.max(2, eye.maxV-eye.minV+1);
                float width = (float)Math.max(2, eye.maxU-eye.minU+1);
                float centerSpacing=(float)Math.abs((layout.eyes[1].minU+layout.eyes[1].maxU
                    -layout.eyes[0].minU-layout.eyes[0].maxU)*.5);
                drawExpression(g,expression,target,i,u,v,width,height,centerSpacing);
            }
        } finally { g.dispose(); }
        // Tilted visors can place LED arcs near the silhouette. Do not create
        // any pixel outside the original sprite's alpha outline.
        for(int y=0;y<src.getHeight();y++) for(int x=0;x<src.getWidth();x++) {
            int original=src.getRGB(x,y),originalAlpha=original>>>24;
            int painted=out.getRGB(x,y),paintedAlpha=painted>>>24;
            int r=(original>>>16)&255,gr=(original>>>8)&255,b=original&255;
            // Preserve the pale, relatively neutral shell/rim, but never
            // restore cyan LED pixels that overlap that brightness range.
            // In particular, the prepainted 'glass' can still contain some
            // original glow, so its brightness is not a reliable mask.
            boolean shell=!disguise && colors.preserveBrightRim() && originalAlpha>0 && r>130 && gr>110 && b>130
                && gr-r<65 && b-gr<80;
            double dx=x-layout.cx,dy=y-layout.cy;
            double u=dx*layout.cos+dy*layout.sin;
            double v=-dx*layout.sin+dy*layout.cos;
            boolean originalEye=false;
            for(EyeBounds eye:layout.eyes)
                if(u>=eye.minU-1.5 && u<=eye.maxU+1.5
                    && v>=eye.minV-1.5 && v<=eye.maxV+1.5)
                    originalEye=true;
            if(shell && !originalEye)
                out.setRGB(x,y,original);
            else if(paintedAlpha>originalAlpha)
                out.setRGB(x,y,(originalAlpha<<24)|(painted&0x00ffffff));
        }
        return out;
    }

    /** Testable and useful for offscreen pack previews without native windows. */
    static BufferedImage renderConfigured(BufferedImage src,Expression expression,
                                         Color target,FaceDefinition definition,
                                         String frameName,int baseWidth,int baseHeight,
                                         boolean flipped) {
        FaceDefinition.Frame frame=definition.frame(frameName);
        int angle=frame==null ? Integer.MIN_VALUE : frame.rotation();
        if(angle!=Integer.MIN_VALUE && flipped) angle=-angle;
        EyeLayout layout=EyeLayout.manual(src,frame,baseWidth,baseHeight,flipped,angle);
        if(layout==null && definition.detectOriginalEyes())
            layout=EyeLayout.detect(src,angle,profile(definition));
        return recolorWithLayout(src,expression,null,target,layout,definition,false);
    }

    /** White/gray template brightness controls LED brightness; alpha controls coverage. */
    private static void drawTemplate(Graphics2D g,FaceExpressionLibrary.Template template,
                                     Color color,EyeLayout layout,FaceDefinition definition) {
        BufferedImage mask=template.image();
        int width=mask.getWidth(),height=mask.getHeight();
        BufferedImage tinted=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<height;y++) for(int x=0;x<width;x++) {
            int p=mask.getRGB(x,y),a=p>>>24;
            int brightness=(((p>>>16)&255)+((p>>>8)&255)+(p&255))/3;
            tinted.setRGB(x,y,((a*brightness/255)<<24)|
                (color.getRed()<<16)|(color.getGreen()<<8)|color.getBlue());
        }
        double spacing=Math.abs((layout.eyes[1].minU+layout.eyes[1].maxU
            -layout.eyes[0].minU-layout.eyes[0].maxU)*.5);
        double referenceSpacing=definition==null ? 48 : definition.templateEyeSpacing();
        double scale=spacing/referenceSpacing;
        AffineTransform transform=AffineTransform.getScaleInstance(scale,scale);
        transform.translate(-width/2.0,-height/2.0);
        java.awt.Composite prior=g.getComposite();
        g.setComposite(AlphaComposite.SrcOver.derive(.22f));
        for(int dx=-2;dx<=2;dx+=2) for(int dy=-2;dy<=2;dy+=2) {
            if(dx==0 && dy==0) continue;
            AffineTransform glow=new AffineTransform(transform);
            glow.translate(dx,dy);
            g.drawImage(tinted,glow,null);
        }
        g.setComposite(prior);
        g.drawImage(tinted,transform,null);
    }

    private static void drawExpression(Graphics2D g,Expression expression,Color color,
                                       int eye,float u,float v,float width,float height,
                                       float spacing) {
        float half=Math.min(width*.72f,spacing*.36f);
        float stroke=Math.max(1.4f,Math.min(width*.30f,spacing*.13f));
        g.setColor(color);
        switch(expression) {
            case HAPPY -> {
                paintGlow(g,new QuadCurve2D.Float(u-half,v+height*.27f,
                    u,v-height*.69f,u+half,v+height*.27f),color,stroke);
            }
            case SQUINT -> {
                Path2D.Float chevron=new Path2D.Float();
                float tip=eye==0 ? half*.43f : -half*.43f;
                float tail=eye==0 ? -half : half;
                chevron.moveTo(u+tail,v-height*.39f);
                chevron.lineTo(u+tip,v);
                chevron.lineTo(u+tail,v+height*.39f);
                paintGlow(g,chevron,color,Math.max(1.9f,stroke));
            }
            case SLEEPY -> {
                Path2D.Float slit=new Path2D.Float();
                slit.moveTo(u-half,v+height*.05f);
                slit.lineTo(u+half,v+height*.05f);
                paintGlow(g,slit,color,Math.max(2f,stroke));
            }
            case ANGRY -> {
                // Rounded crescent wedges, broad at the outside and narrowing
                // toward the nose. Curve both ends rather than using points.
                // Fall poses have a tight visor: stay close to the source LEDs.
                half*=.76f;
                height*=.82f;
                float direction=eye==0 ? 1 : -1;
                float outside=u-direction*half,inside=u+direction*half;
                float radius=Math.min(half*.30f,height*.20f);
                Path2D.Float wedge=new Path2D.Float();
                wedge.moveTo(outside+direction*radius,v-height*.42f);
                wedge.quadTo(outside,v-height*.43f,outside,v-height*.30f);
                wedge.lineTo(outside,v-height*.04f);
                wedge.quadTo(outside,v+height*.08f,outside+direction*radius,v+height*.10f);
                wedge.quadTo(u,v+height*.22f,inside-direction*radius,v+height*.28f);
                wedge.quadTo(inside,v+height*.30f,inside,v+height*.21f);
                wedge.quadTo(inside,v+height*.13f,inside-direction*radius,v+height*.08f);
                wedge.quadTo(u,v-height*.25f,outside+direction*radius,v-height*.42f);
                wedge.closePath();
                paintFilledGlow(g,wedge,color);
            }
            case SAD -> {
                paintGlow(g,new QuadCurve2D.Float(u-half,v-height*.31f,
                    u,v+height*.63f,u+half,v-height*.31f),color,stroke);
            }
            case RELAXED -> {
                paintGlow(g,new QuadCurve2D.Float(u-half,v-height*.06f,
                    u,v+height*.45f,u+half,v-height*.06f),color,Math.max(1.8f,stroke));
            }
            case SURPRISED -> {
                float r=Math.max(2.3f,Math.min(width,height)*.41f);
                g.fill(new java.awt.geom.Ellipse2D.Float(u-r*.5f,v-r*.5f,r,r));
            }
            case WARNING -> {
                if(eye==0) {
                    Path2D.Float mark=new Path2D.Float();
                    mark.moveTo(u,v-height*.48f);
                    mark.lineTo(u,v+height*.12f);
                    paintGlow(g,mark,color,Math.max(1.6f,stroke));
                    g.setColor(color);
                    g.fill(new java.awt.geom.Ellipse2D.Float(u-1.1f,v+height*.32f,2.2f,2.2f));
                } else g.fill(new RoundRectangle2D.Float(u-width*.5f,v-height*.5f,
                    width,height,width,width));
            }
            case ORIGINAL, NEUTRAL -> g.fill(new RoundRectangle2D.Float(u-width*.5f,v-height*.5f,
                width,height,width,width));
        }
    }

    /** One-time asset generator: bake the current Java expressions into 128x64
     * PNG masks, keeping a procedural fallback for missing/corrupt assets. */
    static BufferedImage builtInTemplate(Expression expression) {
        BufferedImage image=new BufferedImage(128,64,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            for(int i=0;i<2;i++)
                drawExpression(g,expression,Color.WHITE,i,i==0?40:88,32,20,40,48);
        } finally {g.dispose();}
        return image;
    }

    private static void paintGlow(Graphics2D g,java.awt.Shape shape,Color color,float stroke) {
        g.setColor(new Color(color.getRed(),color.getGreen(),color.getBlue(),75));
        g.setStroke(new BasicStroke(stroke+2,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(shape);
        g.setColor(color);
        g.setStroke(new BasicStroke(stroke,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }

    private static void paintFilledGlow(Graphics2D g,java.awt.Shape shape,Color color) {
        for(int layer=0;layer<3;layer++) {
            float width=layer==0 ? 6f : layer==1 ? 3.8f : 2f;
            int alpha=layer==0 ? 24 : layer==1 ? 48 : 85;
            g.setColor(new Color(color.getRed(),color.getGreen(),color.getBlue(),alpha));
            g.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.draw(shape);
        }
        g.setColor(color);
        g.fill(shape);
    }

    private static void eraseOrientedEye(BufferedImage src, BufferedImage out,
                                         EyeLayout layout, EyeBounds eye,FaceColorProfile colors) {
        final double margin = 4;
        int darkGlass=sample(src,layout,0,0);
        for(int y = 0; y < src.getHeight(); y++) for(int x = 0; x < src.getWidth(); x++) {
            double dx = x-layout.cx, dy = y-layout.cy;
            double u = dx*layout.cos + dy*layout.sin;
            double v = -dx*layout.sin + dy*layout.cos;
            if(u < eye.minU-margin || u > eye.maxU+margin
                || v < eye.minV-margin || v > eye.maxV+margin) continue;
            int original = src.getRGB(x,y), alpha = original >>> 24;
            if(alpha == 0) continue;
            int l = sample(src,layout,eye.minU-margin,v);
            int r = sample(src,layout,eye.maxU+margin,v);
            // Near the falling visor's rim the edge samples can hit the white
            // bezel; importing those colors leaves bright isolated flecks.
            if(Math.max((l>>>16)&255,Math.max((l>>>8)&255,l&255))>colors.eraseMaxBrightness()) l=darkGlass;
            if(Math.max((r>>>16)&255,Math.max((r>>>8)&255,r&255))>colors.eraseMaxBrightness()) r=darkGlass;
            double t = (u-eye.minU+margin)/(eye.maxU-eye.minU+2*margin);
            double fade = Math.max(0, Math.min(1,
                Math.min((v-eye.minV+margin)/3, (eye.maxV+margin-v)/3)));
            int red = blend((original >>> 16)&255, lerp((l >>> 16)&255,(r >>> 16)&255,t),fade);
            int green = blend((original >>> 8)&255,lerp((l >>> 8)&255,(r >>> 8)&255,t),fade);
            int blue = blend(original&255,lerp(l&255,r&255,t),fade);
            out.setRGB(x,y,(alpha<<24)|(red<<16)|(green<<8)|blue);
        }
    }

    private static int sample(BufferedImage src,EyeLayout layout,double u,double v) {
        int x = (int)Math.round(layout.cx+u*layout.cos-v*layout.sin);
        int y = (int)Math.round(layout.cy+u*layout.sin+v*layout.cos);
        x = Math.max(0,Math.min(src.getWidth()-1,x));
        y = Math.max(0,Math.min(src.getHeight()-1,y));
        return src.getRGB(x,y);
    }

    private static final class EyeBounds {
        double minU=Double.POSITIVE_INFINITY,maxU=Double.NEGATIVE_INFINITY;
        double minV=Double.POSITIVE_INFINITY,maxV=Double.NEGATIVE_INFINITY;
        void add(double u,double v) {
            minU=Math.min(minU,u);maxU=Math.max(maxU,u);
            minV=Math.min(minV,v);maxV=Math.max(maxV,v);
        }
        boolean present() { return minU <= maxU && minV <= maxV; }
    }

    private record LedPixel(int x,int y) { }

    private static final class EyeLayout {
        final double cx,cy,theta,cos,sin;
        final EyeBounds[] eyes;
        EyeLayout(double cx,double cy,double theta,EyeBounds[] eyes) {
            this.cx=cx;this.cy=cy;this.theta=theta;
            this.cos=Math.cos(theta);this.sin=Math.sin(theta);this.eyes=eyes;
        }
        static EyeLayout manual(BufferedImage image,FaceDefinition definition,
                                MascotImage original,int orientationDegrees) {
            if(definition==null || original==null || original.getSourcePath()==null
                || original.getBufferedImage()==null) return null;
            FaceDefinition.Frame frame=definition.frame(original.getSourcePath().getFileName().toString());
            return manual(image,frame,original.getBufferedImage().getWidth(),
                original.getBufferedImage().getHeight(),original.isSourceFlipped(),orientationDegrees);
        }
        static EyeLayout manual(BufferedImage image,FaceDefinition.Frame frame,
                                int baseWidth,int baseHeight,boolean flipped,int orientationDegrees) {
            if(frame==null || !frame.hasAnchors() || baseWidth<1 || baseHeight<1) return null;
            double sx=image.getWidth()/(double)baseWidth;
            double sy=image.getHeight()/(double)baseHeight;
            double lx=frame.leftX()*sx,rx=frame.rightX()*sx;
            double ly=frame.leftY()*sy,ry=frame.rightY()*sy;
            if(flipped) { lx=image.getWidth()-1-lx;rx=image.getWidth()-1-rx; }
            double cx=(lx+rx)/2,cy=(ly+ry)/2;
            double theta=orientationDegrees==Integer.MIN_VALUE
                ? Math.atan2(ry-ly,rx-lx) : Math.toRadians(orientationDegrees);
            double cos=Math.cos(theta),sin=Math.sin(theta);
            EyeBounds[] bounds={new EyeBounds(),new EyeBounds()};
            double[][] centers={{lx,ly},{rx,ry}};
            for(double[] center:centers) {
                double dx=center[0]-cx,dy=center[1]-cy;
                double u=dx*cos+dy*sin,v=-dx*sin+dy*cos;
                int index=u<0 ? 0 : 1;
                double width=frame.eyeWidth()*sx,height=frame.eyeHeight()*sy;
                bounds[index].add(u-width/2,v-height/2);
                bounds[index].add(u+width/2,v+height/2);
            }
            if(!bounds[0].present() || !bounds[1].present()) return null;
            return new EyeLayout(cx,cy,theta,bounds);
        }
        static EyeLayout detect(BufferedImage src,int orientationDegrees,FaceColorProfile colors) {
            ArrayList<LedPixel> leds = new ArrayList<>();
            double sx=0,sy=0;
            for(int y=0;y<src.getHeight();y++) for(int x=0;x<src.getWidth();x++) {
                int p=src.getRGB(x,y),a=p>>>24;
                int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
                if(colors.detects(a,r,g,b)) {
                    leds.add(new LedPixel(x,y));sx+=x;sy+=y;
                }
            }
            if(leds.size()<8) return null;
            double cx=sx/leds.size(),cy=sy/leds.size();
            double xx=0,xy=0,yy=0;
            for(LedPixel p:leds) {
                double dx=p.x-cx,dy=p.y-cy;
                xx+=dx*dx;xy+=dx*dy;yy+=dy*dy;
            }
            double angle=orientationDegrees==Integer.MIN_VALUE
                ? .5*Math.atan2(2*xy,xx-yy)
                : Math.toRadians(orientationDegrees);
            double cos=Math.cos(angle),sin=Math.sin(angle);
            double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
            for(LedPixel p:leds) {
                double u=(p.x-cx)*cos+(p.y-cy)*sin;
                min=Math.min(min,u);max=Math.max(max,u);
            }
            if(max-min<4) return null;
            double left=min,right=max;
            for(int iteration=0;iteration<8;iteration++) {
                double s0=0,s1=0,n0=0,n1=0;
                for(LedPixel p:leds) {
                    double u=(p.x-cx)*cos+(p.y-cy)*sin;
                    if(Math.abs(u-left)<=Math.abs(u-right)) {s0+=u;n0++;}
                    else {s1+=u;n1++;}
                }
                if(n0>0) left=s0/n0;
                if(n1>0) right=s1/n1;
            }
            if(right-left<3) return null;
            double middle=(left+right)*.5;
            EyeBounds[] eyes={new EyeBounds(),new EyeBounds()};
            for(LedPixel p:leds) {
                double dx=p.x-cx,dy=p.y-cy;
                double u=dx*cos+dy*sin,v=-dx*sin+dy*cos;
                eyes[u<middle?0:1].add(u,v);
            }
            if(!eyes[0].present() || !eyes[1].present()) return null;
            return new EyeLayout(cx,cy,angle,eyes);
        }
    }
}
