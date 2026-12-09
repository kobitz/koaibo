package com.group_finity.mascot.image;

import static com.group_finity.mascot.shop.KoaiboFrames.name;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Deterministic LED color and expression tests; no window or GPU required. */
public final class DynamicFaceTest {
    private static int checks;
    private static void check(boolean pass, String message) {
        checks++;
        if(!pass) throw new AssertionError(message);
    }

    private static int blueCount(BufferedImage image) {
        int count = 0;
        for(int y = 0; y < image.getHeight(); y++)
            for(int x = 0; x < image.getWidth(); x++) {
                int p = image.getRGB(x, y);
                if(((p >> 8) & 255) > 145 && (p & 255) > 165 && ((p >> 16) & 255) < 140)
                    count++;
            }
        return count;
    }

    private static void checkPaintedEyes() {
        BufferedImage sprite = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        var brush = sprite.createGraphics();
        try {
            brush.setColor(new Color(0xf2dac7));
            brush.fillOval(12, 5, 65, 55);
            brush.fillRect(32, 56, 33, 38);
            check(PaintedEyes.find(sprite) == null, "plain face has no painted eye pair");
            brush.setColor(new Color(0x45756a));
            brush.fillOval(23, 33, 7, 10);
            brush.fillOval(46, 30, 8, 10);
        } finally { brush.dispose(); }
        var eyes = PaintedEyes.find(sprite);
        check(eyes != null, "locates two painted eyes");
        check(Math.abs(eyes.left().x() - 26) < 2 && Math.abs(eyes.left().y() - 38) < 2,
            "left glow follows the painted eye");
        check(Math.abs(eyes.right().x() - 50) < 2 && Math.abs(eyes.right().y() - 35) < 2,
            "right glow follows the higher painted eye");

        BufferedImage flipped = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        var mirror = flipped.createGraphics();
        try { mirror.drawImage(sprite, 100, 0, -100, 100, null); }
        finally { mirror.dispose(); }
        var mirrored = PaintedEyes.find(flipped);
        check(mirrored != null && Math.abs(mirrored.left().x() - (99 - eyes.right().x())) < 2,
            "mirrored sprites mirror the eye positions");
    }

    public static void main(String[] args) throws Exception {
        checkPaintedEyes();
        com.group_finity.mascot.script.VariableMap actionParams =
            new com.group_finity.mascot.script.VariableMap();
        com.group_finity.mascot.action.ActionBase xmlAction =
            new com.group_finity.mascot.action.ActionBase(null, java.util.List.of(), actionParams) {
                @Override protected void tick() { }
            };
        check(xmlAction.getFaceExpressionOverride()==null, "action without expression inherits");
        actionParams.put("Expression", "hApPy");
        check("HAPPY".equals(xmlAction.getFaceExpressionOverride()),
            "action expression is case-insensitive");
        actionParams.put("Expression", "Exclamation");
        check("WARNING".equals(xmlAction.getFaceExpressionOverride()),
            "exclamation alias");
        actionParams.put("Expression", "DEFAULT");
        check(xmlAction.getFaceExpressionOverride()==null, "explicit default inherits");
        actionParams.put("Expression", "bad.name");
        check(xmlAction.getFaceExpressionOverride()==null, "invalid expression inherits");
        actionParams.put("Expression", "heart_eyes");
        check("heart_eyes".equals(xmlAction.getFaceExpressionOverride()),
            "custom expression names survive XML parsing");
        check(DynamicFace.heatStep(Double.NaN) == 0, "missing sensor stays blue");
        check(DynamicFace.heatStep(50) == 0, "50C is blue");
        check(DynamicFace.heatStep(57) == 7, "57C is green");
        check(DynamicFace.heatStep(64) == 14, "64C is yellow");
        check(DynamicFace.heatStep(71) == 21, "71C is orange");
        check(DynamicFace.heatStep(78) == 28, "78C is red");
        check(DynamicFace.heatStep(150) == 28, "heat is clamped");
        check(DynamicFace.usageStep(0) == 0, "idle usage is blue");
        check(DynamicFace.usageStep(50) == 14, "midrange usage is yellow");
        check(DynamicFace.usageStep(100) == 28, "full usage is red");
        check(DynamicFace.usageStep(-1) == 0, "unavailable sensor stays blue");

        for(int frame : new int[] {1, 2, 3, 4, 25, 26, 27, 28, 29, 30, 31}) {
            BufferedImage original = ImageIO.read(new File("img/koaibo/" + name(frame)));
            BufferedImage cool = DynamicFace.recolor(original, DynamicFace.Expression.NEUTRAL,
                DynamicFace.heatColor(0));
            BufferedImage hot = DynamicFace.recolor(original, DynamicFace.Expression.WARNING,
                DynamicFace.heatColor(28));
            BufferedImage happy = DynamicFace.recolor(original, DynamicFace.Expression.HAPPY,
                DynamicFace.heatColor(0));
            check(cool != null && hot != null && happy != null, "eye detection frame " + frame);
            check(cool.getWidth() == original.getWidth(), "frame dimensions " + frame);
            check(blueCount(hot) < blueCount(cool), "red warning changes eye color " + frame);
            if(args.length > 0) {
                ImageIO.write(cool, "png", new File(args[0] + "/frame" + frame + "-cool.png"));
                ImageIO.write(hot, "png", new File(args[0] + "/frame" + frame + "-hot.png"));
                ImageIO.write(happy, "png", new File(args[0] + "/frame" + frame + "-happy.png"));
            }
        }
        System.out.println("DynamicFaceTest: " + checks + "/" + checks + " passed");
    }
}
