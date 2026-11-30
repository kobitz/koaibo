package com.group_finity.mascot.image;

import java.util.Properties;

/** Pure settings logic for persistent, independently selectable LED faces. */
public final class FacePreferences {
    public record Selection(String expression,String colorSource) { }
    private FacePreferences() { }

    public static Selection read(Properties properties,String imageSet,String pinnedKey) {
        String expression=properties.getProperty("FaceExpression.imageset."+imageSet,"ORIGINAL");
        String color=properties.getProperty("FaceColorSource.imageset."+imageSet,"CPU_TEMP");
        if(pinnedKey!=null) {
            expression=properties.getProperty("FaceExpression."+pinnedKey,expression);
            color=properties.getProperty("FaceColorSource."+pinnedKey,color);
        }
        String normalized=DynamicFace.normalizeExpressionId(expression);
        if(normalized==null) normalized="ORIGINAL";
        if(!color.matches("BLUE|CPU_TEMP|CPU_LOAD|RAM_LOAD|GPU_LOAD")) color="CPU_TEMP";
        return new Selection(normalized,color);
    }

    public static void write(Properties properties,String imageSet,String pinnedKey,
                             String expression,String colorSource) {
        properties.setProperty("FaceExpression.imageset."+imageSet,expression);
        properties.setProperty("FaceColorSource.imageset."+imageSet,colorSource);
        if(pinnedKey!=null) {
            properties.setProperty("FaceExpression."+pinnedKey,expression);
            properties.setProperty("FaceColorSource."+pinnedKey,colorSource);
        }
    }

    public static void removePinned(Properties properties,String pinnedKey) {
        if(pinnedKey==null) return;
        properties.remove("FaceExpression."+pinnedKey);
        properties.remove("FaceColorSource."+pinnedKey);
    }
}
