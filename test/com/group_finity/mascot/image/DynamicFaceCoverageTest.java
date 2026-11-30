package com.group_finity.mascot.image;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Exercises every bundled Koaibo pose, including rotated and narrow eye shapes. */
public final class DynamicFaceCoverageTest {
    public static void main(String[] args) throws Exception {
        int checked=0,failed=0,spill=0,untinted=0;
        for(int number=1;number<=131;number++) {
            BufferedImage original=ImageIO.read(new File("img/koaibo/shime"+number+".png"));
            if(original==null) throw new AssertionError("missing shime"+number);
            BufferedImage tinted=DynamicFace.recolorOriginal(original, DynamicFace.heatColor(28));
            BufferedImage happy=DynamicFace.recolorOriented(original, DynamicFace.Expression.HAPPY,
                DynamicFace.heatColor(0));
            BufferedImage neutral=DynamicFace.recolorOriented(original, DynamicFace.Expression.NEUTRAL,
                DynamicFace.heatColor(0));
            if(happy==null || neutral==null || tinted==null) {failed++;continue;}
            int changedPixels=0;
            for(int y=0;y<original.getHeight();y++) for(int x=0;x<original.getWidth();x++) {
                if((original.getRGB(x,y)>>>24)==0 && (happy.getRGB(x,y)>>>24)>0) spill++;
                if(original.getRGB(x,y)!=tinted.getRGB(x,y)) changedPixels++;
            }
            if(changedPixels==0) untinted++;
            if(args.length>0) ImageIO.write(happy,"png",new File(args[0]+"/shime"+number+".png"));
            checked++;
        }
        if(failed>0 || spill>0 || untinted>0)
            throw new AssertionError("missed="+failed+" pixels outside art="+spill+" untinted="+untinted);
        System.out.println("DynamicFaceCoverageTest: "+checked+"/131 recolored, no silhouette spill");
    }
}
