package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.util.List;
import java.util.function.IntUnaryOperator;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Look;

/**
 * A drawn shape before it becomes liquid: a square grid seen from the front, first row at the top.
 *
 * @param size     points per edge
 * @param coverage how much of each point belongs to the shape, from 0 to 1
 * @param height   how far each point comes toward the viewer, or null to let the baker inflate the outline
 * @param detail   fine surface structure around 0, or null for a smooth surface
 * @param unit     how many points are 1 in the coordinates of the shape, with 0/0 in the middle of the grid. So parts of
 *                 the same thing that were calculated separately still fit together. 0 for paintings, which have no
 *                 coordinates: they are moved to the middle and made as large as possible.
 * @param colors   the color of each point as ARGB, transparent where it has none of its own, or null
 * @param looks    which part or layer each point belongs to, or null
 */
record Relief(int size, float[] coverage, float[] height, float[] detail, double unit, int[] colors, Looks looks) {

    /** @param numbers for each point the position in the list, counted from 1. 0 is everything else. */
    record Looks(byte[] numbers, List<Seen> seen) {
    }

    /** @param x a place in the middle of what can be seen of it. The body reaches from -1 to 1. */
    record Seen(Look look, double x, double y) {
    }

    /** So much of the frame reaches from -1 to 1. The rest is room for the soft edge. The page knows this number, too. */
    static final double FILL = 0.86;

    Relief(int size, float[] coverage, float[] height, float[] detail, double unit) {
        this(size, coverage, height, detail, unit, null, null);
    }

    /** Moves and scales the shape to the middle of a new grid. */
    Relief fitted(int newSize) {
        int left = size;
        int right = -1;
        int top = size;
        int bottom = -1;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (coverage[y * size + x] > 0.5f) {
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                }
            }
        }
        if (right < 0) {
            throw new IllegalArgumentException("The shape is empty");
        }
        double centerX = (left + right) / 2.0;
        double centerY = (top + bottom) / 2.0;
        double width = Math.max(right - left + 1, bottom - top + 1);
        if (unit > 0) {
            centerX = centerY = (size - 1) / 2.0;
            // What is larger than it should be becomes smaller, so that nothing is cut off.
            double reach = Math.max(Math.max(centerX - left, right - centerX), Math.max(centerY - top, bottom - centerY));
            width = 2 * Math.max(unit, reach);
        }
        double scale = width / (newSize * FILL);
        double smaller = unit > 0 ? 2 * unit / width : 1;
        return new Relief(newSize,
                resampled(coverage, newSize, scale, centerX, centerY),
                height == null ? null : resampled(height, newSize, scale, centerX, centerY),
                detail == null ? null : resampled(detail, newSize, scale, centerX, centerY), unit,
                colors == null ? null : mixed(newSize, scale, centerX, centerY),
                looks == null ? null : new Looks(numbers(newSize, scale, centerX, centerY),
                        looks.seen().stream().map(seen -> new Seen(seen.look(), seen.x() * smaller, seen.y() * smaller)).toList()));
    }

    private byte[] numbers(int newSize, double scale, double centerX, double centerY) {
        int[] numbers = nearest(newSize, scale, centerX, centerY, i -> i < 0 ? 0 : looks.numbers()[i]);
        byte[] result = new byte[numbers.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) numbers[i];
        }
        return result;
    }

    /** The color of each new point is the average of the old points that it covers. */
    private int[] mixed(int newSize, double scale, double centerX, double centerY) {
        int[] result = new int[newSize * newSize];
        int samples = Math.max(2, (int) Math.ceil(scale));
        for (int row = 0; row < newSize; row++) {
            for (int column = 0; column < newSize; column++) {
                int covered = 0;
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int k = 0; k < samples * samples; k++) {
                    double partX = (k % samples + 0.5) / samples - 0.5;
                    double partY = (k / samples + 0.5) / samples - 0.5;
                    int x = (int) Math.round(centerX + (column + partX - (newSize - 1) / 2.0) * scale);
                    int y = (int) Math.round(centerY + (row + partY - (newSize - 1) / 2.0) * scale);
                    int color = x < 0 || y < 0 || x >= size || y >= size ? 0 : colors[y * size + x];
                    if (color >>> 24 > 127) {
                        covered++;
                        red += color >> 16 & 255;
                        green += color >> 8 & 255;
                        blue += color & 255;
                    }
                }
                if (covered > 0) {
                    result[row * newSize + column] = 255 * covered / (samples * samples) << 24 | red / (samples * samples) << 16
                            | green / (samples * samples) << 8 | blue / (samples * samples);
                }
            }
        }
        return result;
    }

    /** Numbers are not mixed, because between 1 and 3 there is no 2. */
    private int[] nearest(int newSize, double scale, double centerX, double centerY, IntUnaryOperator value) {
        int[] result = new int[newSize * newSize];
        for (int row = 0; row < newSize; row++) {
            for (int column = 0; column < newSize; column++) {
                int x = (int) Math.round(centerX + (column - (newSize - 1) / 2.0) * scale);
                int y = (int) Math.round(centerY + (row - (newSize - 1) / 2.0) * scale);
                result[row * newSize + column] = value.applyAsInt(x < 0 || y < 0 || x >= size || y >= size ? -1 : y * size + x);
            }
        }
        return result;
    }

    /** The color at a place from -1 to 1, or null. Only for reliefs that fill their frame, see {@link #fitted}. */
    Integer colorAt(double x, double y) {
        int column = Math.clamp((int) Math.round((x * FILL / 2 + 0.5) * size), 0, size - 1);
        int row = Math.clamp((int) Math.round((0.5 - y * FILL / 2) * size), 0, size - 1);
        int color = colors[row * size + column];
        return color >>> 24 < 128 ? null : color & 0xffffff;
    }

    /** The value at a place from -1 to 1 in a grid that is filled in the same way. */
    static float sample(float[] values, int size, double x, double y) {
        return new Relief(size, values, null, null, 0).sample(values, (x * FILL / 2 + 0.5) * size - 0.5, (0.5 - y * FILL / 2) * size - 0.5);
    }

    private float[] resampled(float[] values, int newSize, double scale, double centerX, double centerY) {
        float[] result = new float[newSize * newSize];
        for (int y = 0; y < newSize; y++) {
            for (int x = 0; x < newSize; x++) {
                result[y * newSize + x] = sample(values, centerX + (x - (newSize - 1) / 2.0) * scale,
                        centerY + (y - (newSize - 1) / 2.0) * scale);
            }
        }
        return result;
    }

    /** The value between four grid points. Outside of the grid it is 0. */
    private float sample(float[] values, double x, double y) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        float fx = (float) (x - x0);
        float fy = (float) (y - y0);
        float upper = at(values, x0, y0) * (1 - fx) + at(values, x0 + 1, y0) * fx;
        float lower = at(values, x0, y0 + 1) * (1 - fx) + at(values, x0 + 1, y0 + 1) * fx;
        return upper * (1 - fy) + lower * fy;
    }

    private float at(float[] values, int x, int y) {
        return x < 0 || y < 0 || x >= size || y >= size ? 0 : values[y * size + x];
    }
}
