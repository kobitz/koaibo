package com.group_finity.mascot.image;

import java.awt.image.BufferedImage;
import java.util.ArrayList;

/** Finds compact, contrasting eye pairs on upright and mildly tilted pixel-art faces. */
final class PaintedEyes {
    record Eye(double x, double y, double width, double height, double contrast) {}
    record Pair(Eye left, Eye right) {}

    private PaintedEyes() {}

    static Pair find(BufferedImage image) {
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        int top = height, bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((pixels[y * width + x] >>> 24) < 160) continue;
                top = Math.min(top, y);
                bottom = y;
            }
        }
        int size = bottom - top + 1;
        if (size < 16) return null;

        int radius = Math.max(2, size / 27);
        int firstRow = top + size / 8;
        int lastRow = Math.min(height, top + size * 56 / 100);
        Pair colored = findPair(pixels, width, height, size, radius, firstRow, lastRow, true);
        return colored != null ? colored :
            findPair(pixels, width, height, size, radius, firstRow, lastRow, false);
    }

    private static Pair findPair(int[] pixels, int width, int height, int size, int radius,
                                 int firstRow, int lastRow, boolean colored) {
        int top = firstRow - size / 8;
        int[] contrast = new int[pixels.length];
        for (int y = firstRow; y < lastRow; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                int center = light(pixels[index]);
                if (center < 0 || center > (colored ? 185 : 155)) continue;
                if (colored && Math.max((pixels[index] >> 8) & 255, pixels[index] & 255)
                    - ((pixels[index] >> 16) & 255) < 14) continue;
                int bright = 0, sum = 0;
                for (int dy = -radius; dy <= radius; dy += radius) {
                    for (int dx = -radius; dx <= radius; dx += radius) {
                        if ((dx == 0 && dy == 0) || x + dx < 0 || x + dx >= width
                            || y + dy < 0 || y + dy >= height) continue;
                        int difference = light(pixels[(y + dy) * width + x + dx]) - center;
                        if (difference >= (colored ? 28 : 45)) {
                            bright++;
                            sum += difference;
                        }
                    }
                }
                if (bright >= 3) contrast[index] = sum / bright;
            }
        }

        var candidates = new ArrayList<Eye>();
        int[] queue = new int[contrast.length];
        for (int i = firstRow * width; i < lastRow * width; i++) {
            if (contrast[i] <= 0) continue;
            int pending = 1;
            queue[0] = i;
            contrast[i] = -contrast[i];
            int l = width, r = 0, t = height, b = 0, weight = 0;
            double sx = 0, sy = 0;
            for (int head = 0; head < pending; head++) {
                int index = queue[head], x = index % width, y = index / width;
                int score = -contrast[index];
                l = Math.min(l, x); r = Math.max(r, x);
                t = Math.min(t, y); b = Math.max(b, y);
                weight += score;
                sx += x * score;
                sy += y * score;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (x + dx < 0 || x + dx >= width || y + dy < firstRow || y + dy >= lastRow) continue;
                        int next = index + dy * width + dx;
                        if (contrast[next] <= 0) continue;
                        contrast[next] = -contrast[next];
                        queue[pending++] = next;
                    }
                }
            }
            int w = r - l + 1, h = b - t + 1;
            if (pending >= Math.max(3, size / 35) && w <= size * .16 && h <= size * .15
                && w <= h * 3.2 && h <= w * 4)
                candidates.add(new Eye(sx / weight, sy / weight, w, h, (double) weight / pending));
        }

        Pair best = null;
        double bestScore = 0;
        for (Eye left : candidates) {
            for (Eye right : candidates) {
                double spacing = right.x - left.x, tilt = Math.abs(right.y - left.y);
                if (spacing < size * .085 || spacing > size * .38 || tilt > Math.max(2, spacing * .32)) continue;
                double similarity = Math.min(left.height, right.height) / Math.max(left.height, right.height);
                if (similarity < .44 || spacing < (left.width + right.width) * .7) continue;
                double row = ((left.y + right.y) * .5 - top) / size;
                double score = Math.min(left.contrast, right.contrast) * similarity
                    * (1 - tilt / (spacing * 1.5)) * (1 - Math.abs(row - .33))
                    * Math.min(1, (left.height + right.height) / (size * .075));
                if (score > (colored ? 31 : 40) && score > bestScore) {
                    bestScore = score;
                    best = new Pair(left, right);
                }
            }
        }
        return best;
    }

    private static int light(int pixel) {
        if ((pixel >>> 24) < 160) return -256;
        return (77 * ((pixel >>> 16) & 255) + 150 * ((pixel >>> 8) & 255) + 29 * (pixel & 255)) >> 8;
    }
}
