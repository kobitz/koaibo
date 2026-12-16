package com.group_finity.mascot.environment;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/** First and last solid pixel in each row and column of a collision sprite. */
public final class SpriteOutline {
    private final int[] left, right, top, bottom;

    SpriteOutline(BufferedImage image, Rectangle bounds) {
        left = new int[bounds.height];
        right = new int[bounds.height];
        top = new int[bounds.width];
        bottom = new int[bounds.width];
        Arrays.fill(left, bounds.width);
        Arrays.fill(top, bounds.height);
        int[] row = new int[bounds.width];
        for (int y = 0; y < bounds.height; y++) {
            image.getRGB(bounds.x, bounds.y + y, bounds.width, 1, row, 0, bounds.width);
            for (int x = 0; x < bounds.width; x++) {
                if ((row[x] >>> 24) < CollisionRegistry.ALPHA_MIN) continue;
                left[y] = Math.min(left[y], x);
                right[y] = x + 1;
                top[x] = Math.min(top[x], y);
                bottom[x] = y + 1;
            }
        }
    }

    public int left(int row) { return left[row]; }
    public int right(int row) { return right[row]; }

    public static int overlap(Rectangle a, SpriteOutline first, Rectangle b, SpriteOutline second) {
        if (!a.intersects(b)) return 0;
        int end = Math.min(a.y + a.height, b.y + b.height);
        int area = 0;
        for (int y = Math.max(a.y, b.y); y < end; y++) {
            int leftA = a.x + (first == null ? 0 : first.left(y - a.y));
            int rightA = a.x + (first == null ? a.width : first.right(y - a.y));
            int leftB = b.x + (second == null ? 0 : second.left(y - b.y));
            int rightB = b.x + (second == null ? b.width : second.right(y - b.y));
            area += Math.max(0, Math.min(rightA, rightB) - Math.max(leftA, leftB));
        }
        return area;
    }

    /** Gap from the trailing shape to the leading shape in the positive direction. */
    public static int gap(Rectangle trailing, SpriteOutline first, Rectangle leading, SpriteOutline second,
        boolean horizontal) {
        return gap(trailing, first, 0, 0, leading, second, 0, 0, horizontal);
    }

    public static int gap(Rectangle trailing, SpriteOutline first, int firstX, int firstY,
        Rectangle leading, SpriteOutline second, int secondX, int secondY, boolean horizontal) {
        int cross1 = horizontal ? trailing.y + firstY : trailing.x + firstX;
        int cross2 = horizontal ? leading.y + secondY : leading.x + secondX;
        int start = Math.max(cross1, cross2);
        int end = Math.min(cross1 + (horizontal ? trailing.height : trailing.width),
            cross2 + (horizontal ? leading.height : leading.width));
        int offset = horizontal ? leading.x + secondX - trailing.x - firstX
            : leading.y + secondY - trailing.y - firstY;
        if (first == null || second == null) {
            return start < end ? offset - (horizontal ? trailing.width : trailing.height) : Integer.MAX_VALUE;
        }
        int[] firstNear = horizontal ? first.left : first.top;
        int[] firstFar = horizontal ? first.right : first.bottom;
        int[] secondNear = horizontal ? second.left : second.top;
        int[] secondFar = horizontal ? second.right : second.bottom;
        int gap = Integer.MAX_VALUE;
        for (int i = start; i < end; i++) {
            int a = i - cross1, b = i - cross2;
            if (firstNear[a] < firstFar[a] && secondNear[b] < secondFar[b]) {
                gap = Math.min(gap, offset + secondNear[b] - firstFar[a]);
            }
        }
        return gap;
    }
}
