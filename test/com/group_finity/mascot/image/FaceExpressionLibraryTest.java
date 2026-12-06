package com.group_finity.mascot.image;

import static com.group_finity.mascot.shop.KoaiboFrames.name;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Custom PNG discovery, XML IDs, and pose-aware rendering. */
public final class FaceExpressionLibraryTest {
    public static void main(String[] args) throws Exception {
        var entries=FaceExpressionLibrary.discover("koaibo");
        var heart=entries.stream().filter(e -> e.id().equals("heart_eyes"))
            .findFirst().orElseThrow(() -> new AssertionError("heart eyes not discovered"));
        if(!heart.label().equals("Heart eyes") || heart.image().getWidth()!=128)
            throw new AssertionError("incorrect custom expression metadata");
        if(FaceExpressionLibrary.idFor("_template.png")!=null ||
            FaceExpressionLibrary.idFor("../unsafe.png")!=null ||
            FaceExpressionLibrary.idFor("original.png")!=null)
            throw new AssertionError("invalid identifier accepted");
        if(!"heart_eyes".equals(DynamicFace.normalizeExpressionId("heart_eyes")))
            throw new AssertionError("XML custom expression name not accepted");
        if(FaceExpressionLibrary.find(Path.of("img/koaibo/shime1.png"),"heart_eyes")==null)
            throw new AssertionError("source-relative expression lookup failed");

        final FaceDefinition fixture=FaceDefinition.forSet("koaibo");
        for(int frame:new int[]{1,8,19,49,119,123,126}) {
            BufferedImage src=ImageIO.read(new File("img/koaibo/" + name(frame)));
            BufferedImage rendered=DynamicFace.recolorOriented(src,null,heart,
                DynamicFace.heatColor(28),DynamicFace.orientationHintForFrame(fixture,name(frame),false));
            int changed=0;
            for(int y=0;y<src.getHeight();y++) for(int x=0;x<src.getWidth();x++) {
                if(src.getRGB(x,y)>>>24==0 && rendered.getRGB(x,y)>>>24!=0)
                    throw new AssertionError("custom PNG escaped sprite in frame "+frame);
                if(src.getRGB(x,y)!=rendered.getRGB(x,y)) changed++;
            }
            if(changed<10) throw new AssertionError("PNG expression not drawn in frame "+frame);
            if(args.length>0) ImageIO.write(rendered,"png",
                new File(args[0]+"/heart-shime"+frame+".png"));
        }
        int[] checked={0};
        for(DynamicFace.Expression expression:DynamicFace.Expression.values()) {
            if(expression==DynamicFace.Expression.ORIGINAL) continue;
            var template=FaceExpressionLibrary.find(Path.of("img/koaibo/shime1.png"),
                expression.name().toLowerCase(java.util.Locale.ROOT));
            if(template==null) throw new AssertionError("missing built-in template "+expression);
            for(int frame=1;frame<=131;frame++) {
                BufferedImage src=ImageIO.read(new File("img/koaibo/" + name(frame)));
                BufferedImage result=DynamicFace.recolorOriented(src,expression,template,
                    DynamicFace.heatColor(0),DynamicFace.orientationHintForFrame(fixture,name(frame),false));
                for(int y=0;y<src.getHeight();y++) for(int x=0;x<src.getWidth();x++)
                    if(src.getRGB(x,y)>>>24==0 && result.getRGB(x,y)>>>24!=0)
                        throw new AssertionError("built-in PNG escaped sprite: "+expression+" "+frame);
                if(args.length>0 && (frame==1||frame==8||frame==19||frame==49||frame==123||frame==126))
                    ImageIO.write(result,"png",new File(args[0]+"/builtin-"
                        +expression.name().toLowerCase(java.util.Locale.ROOT)+"-shime"+frame+".png"));
                checked[0]++;
            }
        }
        System.out.println("FaceExpressionLibraryTest: custom PNG and "+checked[0]
            +" built-in pose/expression combinations passed");
    }
}
