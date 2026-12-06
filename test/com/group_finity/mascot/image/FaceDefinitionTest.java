package com.group_finity.mascot.image;

import static com.group_finity.mascot.shop.KoaiboFrames.name;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;

/** No native windows: non-Koaibo face coordinates, flips, scaling, and XML safety. */
public final class FaceDefinitionTest {
    private static void check(boolean condition,String message) {
        if(!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        FaceDefinition koaibo=FaceDefinition.forSet("koaibo");
        check(koaibo!=null,"bundled face.xml exists");
        check(koaibo.frame(name(123)).rotation()==-120,"rolling hint in XML");
        check(DynamicFace.orientationHintForFrame(koaibo,name(49),true)==-90,"mirrored wall orientation");

        var directory=Files.createTempDirectory("face-definition-test-");
        var file=directory.resolve("face.xml");
        try {
            Files.writeString(file,"""
                <DynamicFace Enabled="true" EraseOriginalEyes="false"
                    TemplateWidth="96" TemplateHeight="48" TemplateEyeSpacing="32">
                  <Frame Image="walk.png" LeftX="20" LeftY="20"
                         RightX="44" RightY="20" EyeWidth="9" EyeHeight="7"/>
                </DynamicFace>
                """);
            FaceDefinition config=FaceDefinition.load(file);
            check(config!=null && config.templateWidth()==96,"generic template dimensions");
            check(config.frame("walk.png").hasAnchors(),"explicit anchors parsed");
            check(!config.detectOriginalEyes(),"other packs do not recolor arbitrary cyan art");
            check(FaceDefinition.forSet("Ko's Cat")==null,"no opt-in file for apostrophe folder");
            check(FaceDefinition.forSet("../outside")==null,"path traversal disallowed");
            BufferedImage sprite=new BufferedImage(64,40,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<40;y++) for(int x=0;x<64;x++)
                sprite.setRGB(x,y,0xff101820); // No blue LEDs to detect.
            BufferedImage happy=DynamicFace.renderConfigured(sprite,DynamicFace.Expression.HAPPY,
                Color.RED,config,"walk.png",64,40,false);
            BufferedImage flipped=DynamicFace.renderConfigured(sprite,DynamicFace.Expression.HAPPY,
                Color.RED,config,"walk.png",64,40,true);
            BufferedImage scaled=new BufferedImage(128,80,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<80;y++) for(int x=0;x<128;x++) scaled.setRGB(x,y,0xff101820);
            BufferedImage larger=DynamicFace.renderConfigured(scaled,DynamicFace.Expression.HAPPY,
                Color.RED,config,"walk.png",64,40,false);
            check(changed(happy,sprite)>10,"manual eyes render without cyan source pixels");
            check(changed(flipped,sprite)>10,"mirrored eye coordinates render");
            check(changed(larger,scaled)>20,"eye coordinates rescale with frames");
            sprite.setRGB(4,30,0xff00dfff);
            check(DynamicFace.recolorOriginal(sprite,Color.RED,config,null,0)==sprite,
                "default Original face never recolors unrelated cyan clothing");
            var invalid=directory.resolve("invalid.xml");
            Files.writeString(invalid,"<!DOCTYPE d [<!ENTITY attack SYSTEM \"file:///etc/passwd\">]>"
                +"<DynamicFace Enabled=\"true\">&attack;</DynamicFace>");
            check(FaceDefinition.load(invalid)==null,"external entities rejected");
            Files.deleteIfExists(invalid);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
        System.out.println("FaceDefinitionTest: hybrid XML and generic drawing passed");
    }

    private static int changed(BufferedImage rendered,BufferedImage source) {
        int count=0;
        for(int y=0;y<source.getHeight();y++) for(int x=0;x<source.getWidth();x++)
            if(rendered.getRGB(x,y)!=source.getRGB(x,y)) count++;
        return count;
    }
}
