package com.group_finity.mascot.image;

import java.awt.Color;
import java.io.StringReader;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;

/** Headless profile regression tests; no native windows required. */
public final class FaceColorProfileTest {
    private static int checks;
    private static void check(boolean value,String name) {
        checks++;if(!value)throw new AssertionError(name);
    }
    private static FaceColorProfile read(String attributes)throws Exception {
        var xml="<DynamicFace "+attributes+"/>";
        return FaceColorProfile.read(DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(new InputSource(new StringReader(xml))).getDocumentElement());
    }
    public static void main(String[] args)throws Exception {
        var legacy=read("");
        Color[] stops={new Color(96,237,255),new Color(77,225,122),new Color(245,222,71),
                       new Color(255,142,51),new Color(255,64,64)};
        for(int s=0;s<=28;s++) {
            double t=s/28.0*4;int i=Math.min(3,(int)t);double f=t-i;
            Color a=stops[i],b=stops[i+1];
            Color expected=new Color((int)Math.round(a.getRed()+(b.getRed()-a.getRed())*f),
                (int)Math.round(a.getGreen()+(b.getGreen()-a.getGreen())*f),
                (int)Math.round(a.getBlue()+(b.getBlue()-a.getBlue())*f));
            check(legacy.colorAt(s).equals(expected),"legacy palette step "+s);
            check(legacy.temperatureStep(50+s)==s,"legacy temperature step "+s);
        }
        for(int r=0;r<256;r+=17)for(int g=0;g<256;g+=17)for(int b=0;b<256;b+=17) {
            check(legacy.detects(255,r,g,b)==(g>115&&b>140&&g>r*1.35&&b>r*1.4),"legacy detect");
            check(legacy.recolors(255,r,g,b)==(g>25&&b>40&&g>r*1.12&&b>r*1.18),"legacy recolor");
        }
        var custom=read("SourceEyeColor='#FF40A0' EyeColorTolerance='0.15' EyeDetectMinBrightness='100' EyeRecolorMinBrightness='25' SensorPalette='#FF0000,#0000FF' TemperatureMin='30' TemperatureMax='90' UsageMin='10' UsageMax='90' PreserveBrightRim='false' EyeEraseMaxBrightness='255'");
        check(custom.detects(255,255,64,160),"custom pink detection");
        check(custom.recolors(255,80,20,50),"dim pink glow");
        check(!custom.detects(255,80,20,50),"minimum detection brightness");
        check(!custom.detects(255,0,223,255),"cyan not pink");
        check(!custom.detects(50,255,64,160),"low alpha detection");
        check(!custom.recolors(255,10,2,6),"minimum recolor brightness");
        check(custom.colorAt(14).equals(new Color(128,0,128)),"palette midpoint");
        check(custom.temperatureStep(60)==14 && custom.usageStep(50)==14,"custom sensor ranges");
        check(custom.temperatureStep(0)==0 && custom.temperatureStep(100)==28,"range clamping");
        check(custom.temperatureStep(Double.NaN)==0 && custom.usageStep(-1)==0,"missing sensor");
        check(!custom.preserveBrightRim() && custom.eraseMaxBrightness()==255,"rim control");
        var solid=read("SensorPalette='#123456'");
        check(solid.colorAt(0).equals(solid.colorAt(28)),"constant palette");
        for(String invalid:new String[]{"SourceEyeColor='#000000'","SensorPalette='#123456,'","TemperatureMin='90' TemperatureMax='20'","EyeColorTolerance='NaN'","EyeDetectMinBrightness='300'"}) {
            boolean threw=false;try{read(invalid);}catch(IllegalArgumentException e){threw=true;}
            check(threw,"invalid config "+invalid);
        }
        System.out.println("FaceColorProfileTest: "+checks+" checks passed");
    }
}
