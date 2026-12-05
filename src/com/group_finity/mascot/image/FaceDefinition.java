package com.group_finity.mascot.image;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Optional, data-only face geometry for an image set. No face.xml means no overlay. */
public final class FaceDefinition {
    public record Frame(int rotation, double leftX, double leftY, double rightX,
                        double rightY, double eyeWidth, double eyeHeight) {
        public boolean hasAnchors() { return Double.isFinite(leftX); }
    }

    private record Snapshot(long modified, long checkedAt, FaceDefinition definition) { }
    private static final Map<Path,Snapshot> CACHE = new HashMap<>();
    private final int templateWidth, templateHeight;
    private final double templateEyeSpacing;
    private final boolean eraseOriginalEyes;
    private final boolean detectOriginalEyes;
    private final Map<String,Frame> frames;
    private final FaceColorProfile colorProfile;
    private final FaceControl.Defaults defaults;

    private FaceDefinition(int width,int height,double spacing,boolean erase,
                           boolean detectOriginalEyes,Map<String,Frame> frames,FaceColorProfile colorProfile,FaceControl.Defaults defaults) {
        templateWidth=width;templateHeight=height;templateEyeSpacing=spacing;
        eraseOriginalEyes=erase;this.detectOriginalEyes=detectOriginalEyes;
        this.frames=Map.copyOf(frames);
        this.colorProfile=colorProfile;
        this.defaults=defaults;
    }

    public int templateWidth() { return templateWidth; }
    public int templateHeight() { return templateHeight; }
    public double templateEyeSpacing() { return templateEyeSpacing; }
    public boolean eraseOriginalEyes() { return eraseOriginalEyes; }
    public boolean detectOriginalEyes() { return detectOriginalEyes; }
    public FaceColorProfile colorProfile() { return colorProfile; }
    public FaceControl.Defaults defaults() { return defaults; }
    public Frame frame(String name) { return frames.get(name.toLowerCase(java.util.Locale.ROOT)); }

    public static FaceDefinition forSet(String set) {
        if(set==null || set.isBlank() || set.equals(".") || set.equals("..")
            || set.indexOf('/')>=0 || set.indexOf('\\')>=0 || set.indexOf('\0')>=0) return null;
        return load(Path.of("img",set,"conf","face.xml"));
    }

    public static FaceDefinition forImage(Path source) {
        if(source==null || source.getParent()==null) return null;
        return load(source.getParent().resolve("conf").resolve("face.xml"));
    }

    public static synchronized FaceDefinition load(Path file) {
        file=file.toAbsolutePath().normalize();
        long now=System.currentTimeMillis();
        Snapshot cached=CACHE.get(file);
        // No filesystem stat or XML parse on the 40ms animation loop.
        if(cached!=null && now-cached.checkedAt<3000) return cached.definition;
        try {
            long modified=Files.isRegularFile(file) ? Files.getLastModifiedTime(file).toMillis() : -1;
            if(cached!=null && cached.modified==modified) {
                CACHE.put(file,new Snapshot(modified,now,cached.definition));
                return cached.definition;
            }
            FaceDefinition result=modified<0 ? null : parse(file);
            CACHE.put(file,new Snapshot(modified,now,result));
            return result;
        } catch(Exception e) {
            System.err.println("Invalid face definition " + file + ": " + e.getMessage());
            long modified=-1;
            try { modified=Files.getLastModifiedTime(file).toMillis(); }
            catch(Exception ignored) { }
            CACHE.put(file,new Snapshot(modified,now,null));
            return null;
        }
    }

    private static FaceDefinition parse(Path file) throws Exception {
        if(Files.size(file)>256*1024) throw new IllegalArgumentException("face.xml too large");
        var factory=DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities",false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        Element root=factory.newDocumentBuilder().parse(file.toFile()).getDocumentElement();
        if(!root.getTagName().equals("DynamicFace")) throw new IllegalArgumentException("expected DynamicFace");
        if(!Boolean.parseBoolean(root.getAttribute("Enabled"))) return null;
        int width=integer(root,"TemplateWidth",128,8,1024);
        int height=integer(root,"TemplateHeight",64,8,1024);
        double spacing=number(root,"TemplateEyeSpacing",48,1,1024);
        boolean erase=!"false".equalsIgnoreCase(root.getAttribute("EraseOriginalEyes"));
        boolean detectOriginal=Boolean.parseBoolean(root.getAttribute("DetectOriginalEyes"));
        Map<String,Frame> frames=new HashMap<>();
        var children=root.getChildNodes();
        for(int i=0;i<children.getLength();i++) {
            Node node=children.item(i);
            if(!(node instanceof Element element) || !element.getTagName().equals("Frame")) continue;
            String name=element.getAttribute("Image").toLowerCase(java.util.Locale.ROOT);
            if(!name.matches("[a-z0-9_-]+\\.png")) throw new IllegalArgumentException("invalid frame name");
            int rotation=integer(element,"Rotation",Integer.MIN_VALUE,-3600,3600);
            boolean anchors=element.hasAttribute("LeftX") || element.hasAttribute("LeftY")
                || element.hasAttribute("RightX") || element.hasAttribute("RightY");
            double lx=anchors ? number(element,"LeftX",Double.NaN,-4096,4096) : Double.NaN;
            double ly=anchors ? number(element,"LeftY",Double.NaN,-4096,4096) : Double.NaN;
            double rx=anchors ? number(element,"RightX",Double.NaN,-4096,4096) : Double.NaN;
            double ry=anchors ? number(element,"RightY",Double.NaN,-4096,4096) : Double.NaN;
            if(anchors && (!Double.isFinite(lx) || !Double.isFinite(ly)
                || !Double.isFinite(rx) || !Double.isFinite(ry)))
                throw new IllegalArgumentException("all four eye anchors required for " + name);
            double eyeWidth=number(element,"EyeWidth",12,1,512);
            double eyeHeight=number(element,"EyeHeight",9,1,512);
            frames.put(name,new Frame(rotation,lx,ly,rx,ry,eyeWidth,eyeHeight));
        }
        return new FaceDefinition(width,height,spacing,erase,detectOriginal,frames,FaceColorProfile.read(root),FaceControl.read(root));
    }

    private static int integer(Element e,String attr,int fallback,int min,int max) {
        if(!e.hasAttribute(attr)) return fallback;
        int value=Integer.parseInt(e.getAttribute(attr));
        if(value<min || value>max) throw new IllegalArgumentException("invalid " + attr);
        return value;
    }
    private static double number(Element e,String attr,double fallback,double min,double max) {
        if(!e.hasAttribute(attr)) return fallback;
        double value=Double.parseDouble(e.getAttribute(attr));
        if(!Double.isFinite(value) || value<min || value>max)
            throw new IllegalArgumentException("invalid " + attr);
        return value;
    }
}
