package com.group_finity.mascot.image;

import static com.group_finity.mascot.shop.KoaiboFrames.name;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Exercises every bundled Koaibo pose, including rotated and narrow eye shapes. */
public final class DynamicFaceCoverageTest {
    private static final FaceDefinition FIXTURE=FaceDefinition.forSet("koaibo");
    private static int hint(int number,boolean flipped) {
        return DynamicFace.orientationHintForFrame(FIXTURE,name(number),flipped);
    }
    public static void main(String[] args) throws Exception {
        if(hint(8,false)!=180
            || hint(8,true)!=-180
            || hint(49,false)!=90
            || hint(49,true)!=-90
            || hint(123,false)!=-120
            || hint(123,true)!=120)
            throw new AssertionError("unexpected ceiling/wall/roll orientation hint");
        int checked=0,failed=0,spill=0,untinted=0;
        for(int number=1;number<=131;number++) {
            BufferedImage original=ImageIO.read(new File("img/koaibo/" + name(number)));
            if(original==null) throw new AssertionError("missing shime"+number);
            BufferedImage tinted=DynamicFace.recolorOriginal(original, DynamicFace.heatColor(28));
            int hint=hint(number,false);
            BufferedImage happy=DynamicFace.recolorOriented(original, DynamicFace.Expression.HAPPY,
                DynamicFace.heatColor(0),hint);
            BufferedImage neutral=DynamicFace.recolorOriented(original, DynamicFace.Expression.NEUTRAL,
                DynamicFace.heatColor(0),hint);
            if(happy==null || neutral==null || tinted==null) {failed++;continue;}
            int changedPixels=0;
            for(int y=0;y<original.getHeight();y++) for(int x=0;x<original.getWidth();x++) {
                if((original.getRGB(x,y)>>>24)==0 && (happy.getRGB(x,y)>>>24)>0) spill++;
                if(original.getRGB(x,y)!=tinted.getRGB(x,y)) changedPixels++;
            }
            if(changedPixels==0) untinted++;
            for(DynamicFace.Expression expression: DynamicFace.Expression.values()) {
                if(expression==DynamicFace.Expression.ORIGINAL) continue;
                BufferedImage drawn=DynamicFace.recolorOriented(original,expression,
                    DynamicFace.heatColor(0),hint);
                for(int y=0;y<original.getHeight();y++) for(int x=0;x<original.getWidth();x++) {
                    if((original.getRGB(x,y)>>>24)==0 && (drawn.getRGB(x,y)>>>24)>0) spill++;
                }
            }
            if(args.length>0) ImageIO.write(happy,"png",new File(args[0]+"/shime"+number+".png"));
            if(args.length>0 && number==1) {
                for(DynamicFace.Expression expression:DynamicFace.Expression.values()) {
                    if(expression==DynamicFace.Expression.ORIGINAL) continue;
                    ImageIO.write(DynamicFace.recolorOriented(original,expression,
                        DynamicFace.heatColor(28),hint),"png",
                        new File(args[0]+"/shime1-"+expression.name().toLowerCase()+"-red.png"));
                }
            }
            if(number==1) {
                for(DynamicFace.Expression expression:DynamicFace.Expression.values()) {
                    if(expression==DynamicFace.Expression.ORIGINAL) continue;
                    BufferedImage red=DynamicFace.recolorOriented(original,expression,
                        DynamicFace.heatColor(28),hint);
                    for(int y=0;y<red.getHeight();y++) for(int x=0;x<red.getWidth();x++) {
                        int p=red.getRGB(x,y),r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
                        if((p>>>24)>80 && g>115 && b>140 && g>r*1.35 && b>r*1.4)
                            throw new AssertionError("original cyan LED survived under "
                                +expression+" at "+x+","+y);
                    }
                }
            }
            if(args.length>0 && number==19) ImageIO.write(
                DynamicFace.recolorOriented(original,DynamicFace.Expression.ANGRY,
                    DynamicFace.heatColor(0),hint),"png",new File(args[0]+"/shime19-angry.png"));
            if(args.length>0 && number==19) {
                for(DynamicFace.Expression expression:new DynamicFace.Expression[]{
                    DynamicFace.Expression.HAPPY,DynamicFace.Expression.ANGRY})
                    ImageIO.write(DynamicFace.recolorOriented(original,expression,
                        DynamicFace.heatColor(28),hint),"png",new File(args[0]
                            +"/shime19-"+expression.name().toLowerCase()+"-red.png"));
            }
            if(number==19) {
                for(DynamicFace.Expression expression:new DynamicFace.Expression[]{
                    DynamicFace.Expression.HAPPY,DynamicFace.Expression.ANGRY}) {
                    BufferedImage red=DynamicFace.recolorOriented(original,expression,
                        DynamicFace.heatColor(28),hint);
                    for(int y=0;y<red.getHeight();y++) for(int x=0;x<red.getWidth();x++) {
                        int p=red.getRGB(x,y),r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
                        if((p>>>24)>80 && g>115 && b>140 && g>r*1.35 && b>r*1.4)
                            throw new AssertionError("falling visor retained cyan at "+x+","+y);
                    }
                }
            }
            if(args.length>0 && number>=119 && number<=130) {
                for(DynamicFace.Expression expression:new DynamicFace.Expression[]{
                    DynamicFace.Expression.SAD,DynamicFace.Expression.ANGRY}) {
                    BufferedImage preview=DynamicFace.recolorOriented(original,expression,
                        DynamicFace.heatColor(0),hint);
                    ImageIO.write(preview,"png",new File(args[0]+"/shime"+number
                        +"-"+expression.name().toLowerCase()+".png"));
                }
            }
            checked++;
        }
        if(failed>0 || spill>0 || untinted>0)
            throw new AssertionError("missed="+failed+" pixels outside art="+spill+" untinted="+untinted);
        System.out.println("DynamicFaceCoverageTest: "+checked+"/131 recolored, no silhouette spill");
    }
}
