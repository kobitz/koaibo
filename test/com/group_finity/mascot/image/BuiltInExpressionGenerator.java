package com.group_finity.mascot.image;

import java.io.File;
import javax.imageio.ImageIO;

/** Maintainer utility, not a test. Run with the expression directory as argv[0].
 * Overwrites built-in PNGs with shapes based on the current Java fallback. */
public final class BuiltInExpressionGenerator {
    public static void main(String[] args) throws Exception {
        if(args.length!=1) throw new IllegalArgumentException("expected expression directory");
        File directory=new File(args[0]);
        if(!directory.isDirectory()) throw new IllegalArgumentException("missing directory: "+directory);
        for(DynamicFace.Expression expression:DynamicFace.Expression.values()) {
            if(expression==DynamicFace.Expression.ORIGINAL) continue;
            File output=new File(directory,expression.name().toLowerCase(java.util.Locale.ROOT)+".png");
            ImageIO.write(DynamicFace.builtInTemplate(expression),"png",output);
            System.out.println(output);
        }
    }
}
