package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Prepares a shape for the graphics chip. Whatever the shape was made from, the result has three layers, and that is
 * why the avatar can flow from any shape into any other:
 *
 * <ol>
 * <li><b>Distance</b> ({@link #SIZE}², 16 bit): how far each point is from the outline, negative inside. Mixing the
 *     distances of two shapes gives all shapes in between.
 * <li><b>Height</b> ({@link #SIZE}², 16 bit): how far the surface comes toward the viewer.
 * <li><b>Detail</b> ({@link #DETAIL_SIZE}², 8 bit): eyes, folds and other fine structure.
 * </ol>
 *
 * <p>Shapes with colors or named parts have two more ones, in the size of the details: the color of each point (RGBA, 8
 * bit each) and the number of the part or layer it belongs to.
 */
final class ShapeBaker {
    static final int SIZE = 256;
    static final int DETAIL_SIZE = 512;
    /** Distances beyond a quarter of the frame are cut off. */
    static final double FARTHEST = SIZE / 4.0;
    private static final int FINE = 1024;

    private ShapeBaker() {
    }

    /** @param distance in points of the grid with {@link #SIZE}, negative inside */
    record Outline(float[] distance, float[] height) {
    }

    static Outline outline(Relief drawn) {
        Relief fine = drawn.fitted(FINE);
        float[] distance = shrink(signedDistance(fine.coverage(), FINE), FINE, SIZE);
        Relief small = drawn.fitted(SIZE);
        float[] height = small.height() == null ? inflated(distance) : normalized(small.height(), distance);
        for (int i = 0; i < distance.length; i++) {
            distance[i] *= (float) SIZE / FINE;
        }
        return new Outline(distance, height);
    }

    /** All layers one after the other, in the byte order that browsers use. */
    static byte[] bake(Relief drawn) {
        Outline outline = outline(drawn);
        Relief large = drawn.fitted(DETAIL_SIZE);
        float[] detail = detail(large);
        boolean colored = large.colors() != null || large.looks() != null;

        ByteBuffer file = ByteBuffer.allocate(SIZE * SIZE * 4 + DETAIL_SIZE * DETAIL_SIZE * (colored ? 6 : 1))
                .order(ByteOrder.LITTLE_ENDIAN);
        for (float value : outline.distance()) {
            file.putShort((short) Math.round(Math.clamp(value / FARTHEST, -1, 1) * 32767));
        }
        for (float value : outline.height()) {
            file.putShort((short) Math.round(Math.clamp(value, 0, 1) * 65535));
        }
        for (float value : detail) {
            file.put((byte) Math.round(Math.clamp(value * 0.5 + 0.5, 0, 1) * 255));
        }
        if (colored) {
            for (int i = 0; i < DETAIL_SIZE * DETAIL_SIZE; i++) {
                int color = large.colors() == null ? 0 : large.colors()[i];
                file.put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) (color >>> 24));
            }
            file.put(large.looks() == null ? new byte[DETAIL_SIZE * DETAIL_SIZE] : large.looks().numbers());
        }
        return file.array();
    }

    private static float[] signedDistance(float[] coverage, int size) {
        float[] toShape = new float[size * size];
        float[] toOutside = new float[size * size];
        for (int i = 0; i < coverage.length; i++) {
            boolean inside = coverage[i] > 0.5f;
            toShape[i] = inside ? 0 : Float.MAX_VALUE;
            toOutside[i] = inside ? Float.MAX_VALUE : 0;
        }
        squaredDistances(toShape, size);
        squaredDistances(toOutside, size);
        float[] result = new float[size * size];
        for (int i = 0; i < result.length; i++) {
            result[i] = (float) (Math.sqrt(toShape[i]) - Math.sqrt(toOutside[i]));
        }
        return result;
    }

    /** Distance transform by Felzenszwalb and Huttenlocher: first all columns, then all rows. */
    private static void squaredDistances(float[] grid, int size) {
        float[] line = new float[size];
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                line[y] = grid[y * size + x];
            }
            float[] result = squaredDistances(line);
            for (int y = 0; y < size; y++) {
                grid[y * size + x] = result[y];
            }
        }
        for (int y = 0; y < size; y++) {
            System.arraycopy(grid, y * size, line, 0, size);
            System.arraycopy(squaredDistances(line), 0, grid, y * size, size);
        }
    }

    /**
     * One line. Every point is the bottom of a parabola, and the lowest parabola at each place is the distance to
     * the nearest point.
     */
    private static float[] squaredDistances(float[] line) {
        int n = line.length;
        float limit = 4f * n * n;
        int[] bottoms = new int[n];
        double[] borders = new double[n + 1];
        int last = 0;
        borders[0] = Double.NEGATIVE_INFINITY;
        borders[1] = Double.POSITIVE_INFINITY;
        for (int q = 1; q < n; q++) {
            double border;
            while (true) {
                int p = bottoms[last];
                border = ((Math.min(line[q], limit) + (double) q * q) - (Math.min(line[p], limit) + (double) p * p))
                        / (2.0 * q - 2.0 * p);
                if (border > borders[last]) {
                    break;
                }
                last--;
            }
            last++;
            bottoms[last] = q;
            borders[last] = border;
            borders[last + 1] = Double.POSITIVE_INFINITY;
        }
        float[] result = new float[n];
        int current = 0;
        for (int q = 0; q < n; q++) {
            while (borders[current + 1] < q) {
                current++;
            }
            int p = bottoms[current];
            result[q] = (q - p) * (q - p) + Math.min(line[p], limit);
        }
        return result;
    }

    private static float[] shrink(float[] values, int size, int newSize) {
        int factor = size / newSize;
        float[] result = new float[newSize * newSize];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                result[y / factor * newSize + x / factor] += values[y * size + x] / (factor * factor);
            }
        }
        return result;
    }

    /**
     * Blows up the outline like a balloon. The skin settles where its curvature is the same everywhere, which gives
     * thick bodies and thin legs without any edges (a Poisson equation, solved by repeated averaging).
     */
    private static float[] inflated(float[] distance) {
        float[] skin = new float[SIZE * SIZE];
        for (int round = 0; round < 500; round++) {
            for (int y = 1; y < SIZE - 1; y++) {
                for (int x = 1; x < SIZE - 1; x++) {
                    int i = y * SIZE + x;
                    if (distance[i] < 0) {
                        float average = (skin[i - 1] + skin[i + 1] + skin[i - SIZE] + skin[i + SIZE] + 1) / 4;
                        skin[i] += 1.92f * (average - skin[i]);
                    }
                }
            }
        }
        float highest = 1e-6f;
        for (float value : skin) {
            highest = Math.max(highest, value);
        }
        for (int i = 0; i < skin.length; i++) {
            skin[i] = (float) Math.sqrt(Math.max(0, skin[i] / highest));
        }
        return skin;
    }

    /** Spreads the heights of a 3D model over the full range from 0 to 1. */
    private static float[] normalized(float[] height, float[] distance) {
        float lowest = Float.MAX_VALUE;
        float highest = -Float.MAX_VALUE;
        for (int i = 0; i < height.length; i++) {
            if (distance[i] < -8) {
                lowest = Math.min(lowest, height[i]);
                highest = Math.max(highest, height[i]);
            }
        }
        float[] result = new float[height.length];
        float span = Math.max(1e-4f, highest - lowest);
        for (int i = 0; i < height.length; i++) {
            result[i] = distance[i] < 0 ? Math.clamp((height[i] - lowest) / span, 0f, 1f) : 0;
        }
        return result;
    }

    /** Keeps only what differs from the surroundings, so that the light of the painting does not remain. */
    private static float[] detail(Relief relief) {
        float[] source = relief.detail() != null ? relief.detail() : relief.height();
        float[] result = new float[DETAIL_SIZE * DETAIL_SIZE];
        if (source == null) {
            return result;
        }
        float[] weight = new float[result.length];
        float[] weighted = new float[result.length];
        for (int i = 0; i < result.length; i++) {
            weight[i] = relief.coverage()[i] > 0.9f ? 1 : 0;
            weighted[i] = source[i] * weight[i];
        }
        float[] nearWeight = blurred(weight, 22);
        float[] nearValue = blurred(weighted, 22);
        float strength = relief.detail() != null ? 2.4f : 6f;
        for (int i = 0; i < result.length; i++) {
            if (weight[i] > 0 && nearWeight[i] > 0.05f) {
                // Close to the outline the average is unreliable, so the detail fades out there.
                float certain = Math.clamp((nearWeight[i] - 0.45f) * 3, 0f, 1f);
                result[i] = Math.clamp((source[i] - nearValue[i] / nearWeight[i]) * strength, -1f, 1f) * certain;
            }
        }
        return blurred(result, 1);
    }

    private static float[] blurred(float[] values, int radius) {
        return blurred(values, DETAIL_SIZE, radius);
    }

    /** Three passes of a moving average look like a soft Gaussian blur. Beyond the edge everything goes on as at the edge. */
    static float[] blurred(float[] values, int size, int radius) {
        float[] result = Arrays.copyOf(values, values.length);
        for (int pass = 0; pass < 3; pass++) {
            result = averagedRowsTurned(averagedRowsTurned(result, size, radius), size, radius);
        }
        return result;
    }

    private static float[] averagedRowsTurned(float[] values, int size, int radius) {
        float[] result = new float[values.length];
        for (int y = 0; y < size; y++) {
            float sum = 0;
            for (int x = -radius; x <= radius; x++) {
                sum += values[y * size + Math.clamp(x, 0, size - 1)];
            }
            for (int x = 0; x < size; x++) {
                result[x * size + y] = sum / (2 * radius + 1);
                sum += values[y * size + Math.min(size - 1, x + radius + 1)] - values[y * size + Math.max(0, x - radius)];
            }
        }
        return result;
    }
}
