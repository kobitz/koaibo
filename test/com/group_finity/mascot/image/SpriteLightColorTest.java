package com.group_finity.mascot.image;

import java.awt.image.BufferedImage;

public final class SpriteLightColorTest
{
    public static void main(String[] args)
    {
        var frame = new BufferedImage(8, 1, BufferedImage.TYPE_INT_ARGB);
        frame.setRGB(0, 0, 0x00FF0000);
        assert ImagePairLoader.averageLightRgb(frame) == -1;
        frame.setRGB(1, 0, 0xFF404040);
        assert ImagePairLoader.averageLightRgb(frame) == 0x404040;
        for (int x = 1; x < 6; x++) frame.setRGB(x, 0, 0xFFFFFFFF);
        frame.setRGB(6, 0, 0xFF0000FF);
        frame.setRGB(7, 0, 0x0100FF00);
        int blueFrame = ImagePairLoader.averageLightRgb(frame);
        assert (blueFrame & 255) >= 250;
        assert ((blueFrame >> 8) & 255) < 40;
        assert ImagePairLoader.averageLightRgb(ImagePairLoader.flip(frame)) == blueFrame;
        frame.setRGB(6, 0, 0xFFFF6600);
        int orangeFrame = ImagePairLoader.averageLightRgb(frame);
        assert (orangeFrame >> 16) >= 250;
        assert (orangeFrame & 255) < 40;
    }
}
