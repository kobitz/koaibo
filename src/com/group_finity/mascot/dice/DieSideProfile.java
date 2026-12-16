package com.group_finity.mascot.dice;

import java.util.Arrays;
import com.group_finity.mascot.environment.SpriteOutline;
import com.group_finity.mascot.environment.WindowSurface;

/** Projects the die's edges into scanlines without rendering a bitmap in each physics substep. */
final class DieSideProfile {
    private final Polyhedron solid;
    private final double[] x, y;
    private final double[] lastRotation = new double[9];
    private double lastRadius = -1, lastStroke, lastCenter;
    private int firstRow, lastRow;
    private double[] left = new double[0], right = new double[0];

    DieSideProfile(Polyhedron solid) {
        this.solid = solid;
        x = new double[solid.verts.length];
        y = new double[solid.verts.length];
    }

    void update(double[] rotation, double radius, double outline, double center) {
        if (lastRadius == radius && lastStroke == outline && lastCenter == center
            && Arrays.equals(lastRotation, rotation)) return;
        lastRadius = radius;
        lastStroke = outline;
        lastCenter = center;
        System.arraycopy(rotation, 0, lastRotation, 0, rotation.length);
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < solid.verts.length; i++) {
            double[] vertex = solid.verts[i];
            x[i] = center + radius * DieBody.dot3(rotation, vertex);
            y[i] = center + radius * (rotation[3] * vertex[0] + rotation[4] * vertex[1] + rotation[5] * vertex[2]);
            minY = Math.min(minY, y[i]);
            maxY = Math.max(maxY, y[i]);
        }
        firstRow = (int) Math.floor(minY - outline);
        lastRow = (int) Math.ceil(maxY + outline);
        int rows = lastRow - firstRow;
        if (left.length < rows) {
            left = new double[rows];
            right = new double[rows];
        }
        Arrays.fill(left, 0, rows, Double.POSITIVE_INFINITY);
        Arrays.fill(right, 0, rows, Double.NEGATIVE_INFINITY);
        for (int[] face : solid.faces) {
            for (int i = 0; i < face.length; i++) {
                int a = face[i], b = face[(i + 1) % face.length];
                // Every edge belongs to two faces, so one direction suffices.
                if (a < b) addEdge(a, b, outline);
            }
        }
    }

    private void addEdge(int a, int b, double outline) {
        if (y[a] > y[b]) {
            addEdge(b, a, outline);
            return;
        }
        double height = y[b] - y[a];
        int start = Math.max(firstRow, (int) Math.ceil(y[a] - .5 - outline));
        int end = Math.min(lastRow - 1, (int) Math.floor(y[b] - .5 + outline));
        for (int row = start; row <= end; row++) {
            double sample = row + .5;
            double x1 = x[a], x2 = x[b];
            if (height > 1e-8) {
                x1 += (x[b] - x[a]) * Math.max(0, (sample - outline - y[a]) / height);
                x2 = x[a] + (x[b] - x[a]) * Math.min(1, (sample + outline - y[a]) / height);
            }
            int index = row - firstRow;
            left[index] = Math.min(left[index], Math.min(x1, x2) - outline);
            right[index] = Math.max(right[index], Math.max(x1, x2) + outline);
        }
    }

    double limit(WindowSurface surface, int anchorY, boolean onLeft) {
        SpriteOutline other = surface.outline();
        int start = Math.max(anchorY + firstRow, surface.getTop());
        int end = Math.min(anchorY + lastRow, surface.getBottom());
        double limit = onLeft ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        for (int row = start; row < end; row++) {
            int ownRow = row - anchorY - firstRow, otherRow = row - surface.getTop();
            if (left[ownRow] >= right[ownRow] || other.left(otherRow) >= other.right(otherRow)) continue;
            if (onLeft) {
                limit = Math.max(limit, surface.getLeft() + other.right(otherRow) - Math.floor(left[ownRow]));
            } else {
                limit = Math.min(limit, surface.getLeft() + other.left(otherRow) - Math.ceil(right[ownRow]));
            }
        }
        return limit;
    }
}
