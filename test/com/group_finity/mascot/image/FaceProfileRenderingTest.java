package com.group_finity.mascot.image;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/** Synthetic non-koaibo frames, no native window or artwork needed. */
public final class FaceProfileRenderingTest {
    private static void check(boolean value,String label) {
        if(!value)throw new AssertionError(label);
    }
    public static void main(String[] args)throws Exception {
        Path temp=Files.createTempDirectory("face-profile-test");
        try {
            Path disabled=temp.resolve("disabled.xml"),enabled=temp.resolve("enabled.xml");
            Files.writeString(disabled,"<DynamicFace Enabled='true' DetectOriginalEyes='false' SourceEyeColor='#FF40A0'/>");
            Files.writeString(enabled,"<DynamicFace Enabled='true' DetectOriginalEyes='true' SourceEyeColor='#FF40A0' EraseOriginalEyes='false' SensorPalette='#FF40A0,#FFCC00'/>");
            var off=FaceDefinition.load(disabled);var on=FaceDefinition.load(enabled);
            check(off!=null && on!=null,"profiles loaded");
            BufferedImage sprite=new BufferedImage(80,48,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<48;y++)for(int x=0;x<80;x++)sprite.setRGB(x,y,0xff101820);
            for(int y=15;y<21;y++)for(int x=12;x<19;x++)sprite.setRGB(x,y,0xffff40a0);
            for(int y=15;y<21;y++)for(int x=45;x<52;x++)sprite.setRGB(x,y,0xffff40a0);
            sprite.setRGB(4,40,0xff00dfff);
            check(DynamicFace.renderConfigured(sprite,DynamicFace.Expression.HAPPY,Color.GREEN,off,"pose.png",80,48,false)==sprite,"detection opt-out leaves sprite untouched");
            check(DynamicFace.recolorOriginal(sprite,Color.GREEN,off,null,0)==sprite,"original opt-out");
            var recolored=DynamicFace.recolorOriginal(sprite,Color.GREEN,on,null,0);
            check(recolored.getRGB(14,17)==Color.GREEN.getRGB(),"custom eye recolor");
            check(recolored.getRGB(4,40)==sprite.getRGB(4,40),"unrelated cyan unchanged");
            var happy=DynamicFace.renderConfigured(sprite,DynamicFace.Expression.HAPPY,Color.GREEN,on,"pose.png",80,48,false);
            check(happy!=sprite && happy.getRGB(4,40)==sprite.getRGB(4,40),"custom automatic expression");
            check(on.colorProfile().colorAt(28).equals(new Color(255,204,0)),"configured palette");
        } finally {
            try(var files=Files.list(temp)) {for(Path p:files.toList())Files.deleteIfExists(p);}
            Files.deleteIfExists(temp);
        }
        System.out.println("FaceProfileRenderingTest passed");
    }
}
