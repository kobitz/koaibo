package com.group_finity.mascot.image;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ImagePairTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    static BufferedImage sprite(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setRGB(x, y, (0xFF << 24) | ((x * 7) & 255) << 16 | ((y * 5) & 255) << 8 | ((x + y) & 255));
        return img;
    }

    public static void main(String[] args) throws Exception {
        // the fast mirror matches a per-pixel mirror, for both ARGB flavours and odd widths
        for (int type : new int[] {BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_ARGB_PRE}) {
            for (int w : new int[] {1, 7, 64}) {
                BufferedImage src = new BufferedImage(w, 5, type);
                for (int y = 0; y < 5; y++) for (int x = 0; x < w; x++) src.setRGB(x, y, 0xFF000000 | (x * 31 + y * 17) * 0x010203);
                BufferedImage out = ImagePairLoader.flip(src);
                for (int y = 0; y < 5; y++) for (int x = 0; x < w; x++)
                    check(out.getRGB(w - 1 - x, y) == src.getRGB(x, y), "mirror pixel " + x + "," + y + " type " + type);
            }
        }

        // a sub-image (non-contiguous) still mirrors correctly through the fallback
        BufferedImage big = sprite(20, 10).getSubimage(3, 2, 9, 6);
        BufferedImage sub = ImagePairLoader.flip(big);
        for (int y = 0; y < 6; y++) for (int x = 0; x < 9; x++) check(sub.getRGB(8 - x, y) == big.getRGB(x, y), "sub-image mirror");

        // a pair with no right-facing art builds its mirror on demand, keeps one instance while held, and drops it after
        Path dir = Files.createTempDirectory("pair");
        Path png = dir.resolve("a.png");
        javax.imageio.ImageIO.write(sprite(32, 24), "png", png.toFile());
        ImagePairLoader.load(png, null, new Point(0, 0), 1.0, ImagePairLoader.Filter.NEAREST_NEIGHBOUR, 1.0);
        ImagePair pair = ImagePairs.getImagePair(png.toString());
        check(pair != null, "pair loaded");
        check(!pair.mirrorLoaded(), "no mirror made at load time");
        MascotImage left = pair.getImage(false);
        MascotImage right = pair.getImage(true);
        check(pair.mirrorLoaded() && pair.mirrorBuilds() == 1, "mirror made on first use");
        check(pair.getImage(true) == right && pair.mirrorBuilds() == 1, "same mirror while it is held");
        check(right.isSourceFlipped() && !left.isSourceFlipped() && right.getSourcePath().equals(left.getSourcePath()), "source flags kept");
        BufferedImage l = left.getBufferedImage(), r = right.getBufferedImage();
        for (int y = 0; y < l.getHeight(); y++) for (int x = 0; x < l.getWidth(); x++)
            check(r.getRGB(l.getWidth() - 1 - x, y) == l.getRGB(x, y), "right is the mirrored left");
        right = null; r = null;
        for (int i = 0; i < 20 && pair.mirrorLoaded(); i++) { System.gc(); Thread.sleep(50); }
        check(!pair.mirrorLoaded(), "unused mirror is released");
        MascotImage again = pair.getImage(true);
        check(pair.mirrorBuilds() == 2 && again.getBufferedImage().getRGB(31, 0) == left.getBufferedImage().getRGB(0, 0), "mirror rebuilds identically");

        // dedicated right-facing art is used as given
        Path rpng = dir.resolve("b.png");
        BufferedImage other = sprite(32, 24);
        other.setRGB(0, 0, 0xFF123456);
        javax.imageio.ImageIO.write(other, "png", rpng.toFile());
        ImagePairLoader.load(png, rpng, new Point(0, 0), 1.0, ImagePairLoader.Filter.NEAREST_NEIGHBOUR, 1.0);
        ImagePair both = ImagePairs.getImagePair(png.toString() + rpng.toString());
        check(!both.mirrorLoaded() && both.getImage(true).getBufferedImage().getRGB(0, 0) == (0xFF123456 | 0), "explicit right image kept");
        check(both.getImage(true) == both.getImage(true), "explicit right image is stable");
        System.out.println("ImagePairTest fail=0");
    }
}
