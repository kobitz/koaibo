package com.group_finity.mascot.image;

import java.awt.Color;
import org.w3c.dom.Element;

/** Immutable per-pack LED color matching and sensor palette. No mascot identity is required. */
public final class FaceColorProfile {
    public static final int STEPS=28;
    public static final FaceColorProfile DEFAULT=new FaceColorProfile(null,0.22,140,40,
        new Color[]{new Color(96,237,255),new Color(77,225,122),new Color(245,222,71),
                    new Color(255,142,51),new Color(255,64,64)},50,78,0,100,true,95);
    private final Color source;
    private final double tolerance;
    private final int detectMin,recolorMin;
    private final Color[] palette;
    private final Color[] steps=new Color[STEPS+1];
    private final double tempMin,tempMax,usageMin,usageMax;
    private final boolean preserveBrightRim;
    private final int eraseMaxBrightness;

    private FaceColorProfile(Color source,double tolerance,int detectMin,int recolorMin,
                             Color[] palette,double tempMin,double tempMax,double usageMin,double usageMax,
                             boolean preserveBrightRim,int eraseMaxBrightness) {
        this.source=source;this.tolerance=tolerance;this.detectMin=detectMin;this.recolorMin=recolorMin;
        this.palette=palette.clone();this.tempMin=tempMin;this.tempMax=tempMax;
        this.usageMin=usageMin;this.usageMax=usageMax;
        this.preserveBrightRim=preserveBrightRim;this.eraseMaxBrightness=eraseMaxBrightness;
        for(int i=0;i<=STEPS;i++) steps[i]=interpolatedColor(i);
    }

    static FaceColorProfile read(Element root) {
        String sourceText=root.getAttribute("SourceEyeColor").trim();
        Color source=sourceText.isEmpty() || sourceText.equalsIgnoreCase("LegacyCyan") ? null : color(sourceText);
        if(source!=null && Math.max(source.getRed(),Math.max(source.getGreen(),source.getBlue()))==0)
            throw new IllegalArgumentException("SourceEyeColor cannot be black");
        Color[] palette=DEFAULT.palette;
        if(root.hasAttribute("SensorPalette")) {
            String[] stops=root.getAttribute("SensorPalette").split(",",-1);
            if(stops.length<1 || stops.length>16) throw new IllegalArgumentException("SensorPalette needs 1..16 colors");
            palette=new Color[stops.length];
            for(int i=0;i<stops.length;i++) palette[i]=color(stops[i].trim());
        }
        double t0=number(root,"TemperatureMin",50,-100,250),t1=number(root,"TemperatureMax",78,-100,250);
        double u0=number(root,"UsageMin",0,0,100),u1=number(root,"UsageMax",100,0,100);
        if(t1<=t0 || u1<=u0) throw new IllegalArgumentException("face sensor range must increase");
        String rim=root.getAttribute("PreserveBrightRim").trim();
        if(!rim.isEmpty() && !rim.equalsIgnoreCase("true") && !rim.equalsIgnoreCase("false"))
            throw new IllegalArgumentException("invalid PreserveBrightRim");
        return new FaceColorProfile(source,number(root,"EyeColorTolerance",.22,0,1),
            integer(root,"EyeDetectMinBrightness",140,0,255),integer(root,"EyeRecolorMinBrightness",40,0,255),
            palette,t0,t1,u0,u1,!rim.equalsIgnoreCase("false"),integer(root,"EyeEraseMaxBrightness",95,0,255));
    }
    private static Color color(String value) {
        if(!value.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("expected #RRGGBB: "+value);
        return new Color(Integer.parseInt(value.substring(1),16));
    }
    private static double number(Element e,String attr,double fallback,double min,double max) {
        if(!e.hasAttribute(attr)) return fallback;
        double n=Double.parseDouble(e.getAttribute(attr));
        if(!Double.isFinite(n)||n<min||n>max) throw new IllegalArgumentException("invalid "+attr);
        return n;
    }
    private static int integer(Element e,String attr,int fallback,int min,int max) {
        double n=number(e,attr,fallback,min,max);
        if(n!=(int)n) throw new IllegalArgumentException("expected integer "+attr);
        return (int)n;
    }
    public boolean preserveBrightRim() {return preserveBrightRim;}
    public int eraseMaxBrightness() {return eraseMaxBrightness;}
    public int temperatureStep(double value) {return step(value,tempMin,tempMax);}
    public int usageStep(double value) {return step(value,usageMin,usageMax);}
    private static int step(double value,double min,double max) {
        if(!Double.isFinite(value)||value<0) return 0;
        // Clamp before rounding, also avoiding overflow for pathological input.
        return (int)Math.round(Math.max(0,Math.min(1,(value-min)/(max-min)))*STEPS);
    }
    public Color colorAt(int step) {return steps[Math.max(0,Math.min(STEPS,step))];}
    private Color interpolatedColor(int step) {
        if(palette.length==1) return palette[0];
        double t=Math.max(0,Math.min(STEPS,step))/(double)STEPS*(palette.length-1);
        int first=Math.min(palette.length-2,(int)t);
        double f=t-first;Color a=palette[first],b=palette[first+1];
        return new Color(lerp(a.getRed(),b.getRed(),f),lerp(a.getGreen(),b.getGreen(),f),lerp(a.getBlue(),b.getBlue(),f));
    }
    private static int lerp(int a,int b,double f) {return (int)Math.round(a+(b-a)*f);}
    private static int max(int r,int g,int b) {return Math.max(r,Math.max(g,b));}
    private boolean matches(int r,int g,int b,int min) {
        int peak=max(r,g,b);
        if(peak<=min || peak==0) return false;
        int sr=source.getRed(),sg=source.getGreen(),sb=source.getBlue(),sp=max(sr,sg,sb);
        // Compare normalized channel ratios, not absolute brightness: dim glow still matches.
        return Math.abs(r/(double)peak-sr/(double)sp)<=tolerance
            && Math.abs(g/(double)peak-sg/(double)sp)<=tolerance
            && Math.abs(b/(double)peak-sb/(double)sp)<=tolerance;
    }
    public boolean detects(int a,int r,int g,int b) {
        return a>80 && (source==null ? g>115 && b>140 && g>r*1.35 && b>r*1.4
            : matches(r,g,b,detectMin));
    }
    public boolean recolors(int a,int r,int g,int b) {
        return a>40 && (source==null ? g>25 && b>40 && g>r*1.12 && b>r*1.18
            : matches(r,g,b,recolorMin));
    }
    public double brightness(int r,int g,int b) {
        return (source==null ? Math.max(g,b) : max(r,g,b))/255.0;
    }
}
