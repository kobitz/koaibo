package com.group_finity.mascot.image;

import java.awt.Color;
import java.util.Locale;
import java.util.Properties;
import org.w3c.dom.Element;

/** XML-authored face policy. Expression and color are independent channels. */
public final class FaceControl {
    private FaceControl() { }
    public record Defaults(String expression,String colorSource,boolean automaticReactions) { }
    public static final Defaults DEFAULTS=new Defaults("ORIGINAL","CPU_TEMP",true);
    public record ColorChoice(String source,Color fixed) { }
    public record Overrides(String expression,ColorChoice color) {
        public static final Overrides EMPTY=new Overrides(null,null);
        /** A child overrides only channels it actually specifies. */
        public Overrides with(String childExpression,ColorChoice childColor) {
            if(childExpression==null && childColor==null) return this;
            return new Overrides(childExpression!=null ? childExpression : expression,
                childColor!=null ? childColor : color);
        }
    }
    public static String source(String raw) {
        if(raw==null) return null;
        return switch(raw.trim().toUpperCase(Locale.ROOT)) {
            case "BASE", "BLUE" -> "BLUE";
            case "CPU_TEMP" -> "CPU_TEMP";
            case "CPU_LOAD", "CPU_USAGE" -> "CPU_LOAD";
            case "GPU_LOAD", "GPU_USAGE" -> "GPU_LOAD";
            case "RAM_LOAD", "RAM_USAGE" -> "RAM_LOAD";
            default -> null;
        };
    }
    /** Fixed color wins within one action; a child's source can replace it. */
    public static ColorChoice colorChoice(String rawSource,String rawColor) {
        if(rawColor!=null && rawColor.trim().matches("#[0-9a-fA-F]{6}"))
            return new ColorChoice(null,new Color(Integer.parseInt(rawColor.trim().substring(1),16)));
        String source=source(rawSource);
        return source==null ? null : new ColorChoice(source,null);
    }
    static Defaults read(Element root) {
        String expression=DynamicFace.normalizeExpressionId(root.getAttribute("DefaultExpression"));
        String source=source(root.getAttribute("DefaultColorSource"));
        String automatic=root.getAttribute("AutomaticReactions").trim();
        if(!automatic.isEmpty() && !automatic.equalsIgnoreCase("true") && !automatic.equalsIgnoreCase("false"))
            throw new IllegalArgumentException("invalid AutomaticReactions");
        return new Defaults(expression==null ? DEFAULTS.expression : expression,
            source==null ? DEFAULTS.colorSource : source,!automatic.equalsIgnoreCase("false"));
    }
    public static String expression(Defaults defaults,String reaction,Overrides action) {
        return action.expression!=null ? action.expression : reaction!=null ? reaction : defaults.expression;
    }
    /** Same expression priority as rendering; color-only overrides are not mood triggers. */
    public static String expressionTrigger(String reaction,String reactionTrigger,Overrides action) {
        if(action.expression()!=null) return "ACTION";
        if(reaction==null) return "DEFAULT";
        return reactionTrigger==null ? "RANDOM" : reactionTrigger;
    }

    /** Debug display only. Preserve custom IDs as readable names. */
    public static String debugExpression(String expression,String trigger) {
        if(expression==null) return "N/A";
        StringBuilder name=new StringBuilder();
        for(String word:expression.toLowerCase(Locale.ROOT).split("_")) {
            if(word.isEmpty()) continue;
            if(name.length()>0) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        String label=switch(trigger==null ? "DEFAULT" : trigger) {
            case "CPU_TEMP" -> "CPU temp";
            case "CPU_USAGE", "CPU_LOAD" -> "CPU load";
            case "GPU_USAGE", "GPU_LOAD" -> "GPU load";
            case "RAM_USAGE", "RAM_LOAD" -> "RAM load";
            case "CALM" -> "calm";
            case "ACTION" -> "action";
            case "RANDOM" -> "random";
            default -> "default";
        };
        return name+" ("+label+")";
    }

    public static ColorChoice color(Defaults defaults,ColorChoice reaction,Overrides action) {
        return color(defaults,null,reaction,action);
    }
    /** The instance baseline changes neither XML defaults nor reaction/action priority. */
    public static ColorChoice color(Defaults defaults,String instanceSource,ColorChoice reaction,Overrides action) {
        if(action.color!=null) return action.color;
        // A temporary action expression hides the ambient reaction and its color choice.
        if(action.expression==null && reaction!=null) return reaction;
        return new ColorChoice(instanceSource!=null ? instanceSource : defaults.colorSource,null);
    }

    private static boolean matchesPin(Properties props,String imageSet,String slot) {
        if(slot==null || imageSet==null || !slot.startsWith("PinnedMascot.")) return false;
        String entry=props.getProperty(slot);
        return entry!=null && entry.startsWith(imageSet+"|");
    }
    /** Reuse the previous pinned-only key, not the old shared image-set preference. */
    public static String readPinnedSource(Properties props,String imageSet,String slot) {
        return matchesPin(props,imageSet,slot) ? source(props.getProperty("FaceColorSource."+slot)) : null;
    }
    /** False means no matching saved location; the choice is session-only. */
    public static boolean writePinnedSource(Properties props,String imageSet,String slot,String choice) {
        if(!matchesPin(props,imageSet,slot)) return false;
        String key="FaceColorSource."+slot;
        String normalized=source(choice);
        if(choice!=null && normalized==null) return false;
        if(normalized==null) props.remove(key);
        else props.setProperty(key,normalized);
        return true;
    }
}
