package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Look;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.View;

/**
 * Turns a volume into a relief. For every point of the picture a ray flies from the viewer into the scene. The
 * distance to the nearest part tells how far it may fly without hitting anything ("sphere tracing"). Where it lands
 * is the surface.
 */
final class ModelSculptor {
    private static final int MOST_FLIGHT_STEPS = 90;
    private static final double START = 1.8;
    private static final double END = -1.8;
    /** The visible area is a little larger than the cube from -1 to 1. */
    private static final double VIEW = 1.5;
    /** Number 0 is everything without a name, a color and a material of its own. */
    private static final int MOST_LOOKS = 15;

    private final Volume volume;
    private final double cosSide;
    private final double sinSide;
    private final double cosAbove;
    private final double sinAbove;

    private ModelSculptor(Volume volume, View view) {
        this.volume = volume;
        this.cosSide = Math.cos(Math.toRadians(view.side()));
        this.sinSide = Math.sin(Math.toRadians(view.side()));
        this.cosAbove = Math.cos(Math.toRadians(view.above()));
        this.sinAbove = Math.sin(Math.toRadians(view.above()));
    }

    static Relief sculpt(Volume volume, View view, int size) {
        return new ModelSculptor(volume, view).sculpt(size);
    }

    private Relief sculpt(int size) {
        float[] coverage = new float[size * size];
        float[] height = new float[size * size];
        float[] detail = new float[size * size];
        int[] colors = new int[size * size];
        Volume.Skin[] skins = new Volume.Skin[size * size];
        IntStream.range(0, size).parallel().forEach(row -> {
            double y = VIEW - 2 * VIEW * (row + 0.5) / size;
            for (int column = 0; column < size; column++) {
                double x = -VIEW + 2 * VIEW * (column + 0.5) / size;
                Volume.Ray ray = ray(x, y);
                Volume near = volume.near(ray);
                double way = flight(near, ray);
                if (way < START - END) {
                    int i = row * size + column;
                    coverage[i] = 1;
                    height[i] = (float) (1 - way / (START - END));
                    Volume.Skin skin = near.at(ray.x() + ray.dx() * way, ray.y() + ray.dy() * way, ray.z() + ray.dz() * way);
                    skins[i] = skin;
                    detail[i] = skin.detail();
                    colors[i] = skin.color() == null ? 0 : 0xff000000 | skin.color();
                }
            }
        });
        return new Relief(size, coverage, height, detail, size / (2 * VIEW), colors, looks(skins, size));
    }

    /** The viewer stands in front of the thing, and it is turned. So the ray is turned the other way around. */
    private Volume.Ray ray(double x, double y) {
        double[] from = turned(x, y, START);
        double[] direction = turned(0, 0, -1);
        return new Volume.Ray(from[0], from[1], from[2], direction[0], direction[1], direction[2]);
    }

    private double[] turned(double x, double y, double z) {
        double risenY = y * cosAbove + z * sinAbove;
        double risenZ = z * cosAbove - y * sinAbove;
        return new double[]{x * cosSide + risenZ * sinSide, risenY, risenZ * cosSide - x * sinSide};
    }

    /** How far the ray flies until it hits something, or more than the whole way. */
    private static double flight(Volume near, Volume.Ray ray) {
        double way = 0;
        double distance = 1;
        for (int i = 0; i < MOST_FLIGHT_STEPS && way < START - END; i++) {
            distance = near.distance(ray.x() + ray.dx() * way, ray.y() + ray.dy() * way, ray.z() + ray.dz() * way);
            if (distance < 0.004) {
                // The last bit of the way. Without it the surface has small steps.
                way += distance;
                return way + near.distance(ray.x() + ray.dx() * way, ray.y() + ray.dy() * way, ray.z() + ray.dz() * way);
            }
            // Slightly shorter steps, because blended and stretched parts report distances that are a bit too long.
            way += distance * 0.8;
        }
        return distance < 0.03 ? way : Double.MAX_VALUE;
    }

    /** Gives every look a number, and finds a place in the middle of what can be seen of it, for labels and arrows. */
    private static Relief.Looks looks(Volume.Skin[] skins, int size) {
        Map<Look, List<Integer>> seen = new LinkedHashMap<>();
        for (int i = 0; i < skins.length; i++) {
            if (skins[i] != null && !skins[i].look().equals(Look.PLAIN)) {
                seen.computeIfAbsent(skins[i].look(), key -> new ArrayList<>()).add(i);
            }
        }
        byte[] numbers = new byte[size * size];
        List<Relief.Seen> result = new ArrayList<>();
        for (Map.Entry<Look, List<Integer>> entry : seen.entrySet()) {
            if (result.size() == MOST_LOOKS) {
                break;
            }
            List<Integer> points = entry.getValue();
            points.forEach(i -> numbers[i] = (byte) (result.size() + 1));
            int middle = middle(points, size);
            result.add(new Relief.Seen(entry.getKey(), -VIEW + 2 * VIEW * (middle % size + 0.5) / size,
                    VIEW - 2 * VIEW * (middle / size + 0.5) / size));
        }
        return new Relief.Looks(numbers, result);
    }

    /** The middle of a ring is not a part of it. So this is the point of it that has the most of it around. */
    private static int middle(List<Integer> points, int size) {
        boolean[] belongs = new boolean[size * size];
        points.forEach(i -> belongs[i] = true);
        double middleX = points.stream().mapToInt(i -> i % size).average().orElse(0);
        double middleY = points.stream().mapToInt(i -> i / size).average().orElse(0);
        int best = points.getFirst();
        double bestValue = -1e9;
        int step = Math.max(1, points.size() / 600);
        for (int k = 0; k < points.size(); k += step) {
            int i = points.get(k);
            int room = 0;
            while (room < size / 4 && isFree(belongs, i, room + 2, size)) {
                room += 2;
            }
            double value = room - 0.12 * Math.hypot(i % size - middleX, i / (double) size - middleY);
            if (value > bestValue) {
                bestValue = value;
                best = i;
            }
        }
        return best;
    }

    private static boolean isFree(boolean[] belongs, int i, int distance, int size) {
        int x = i % size;
        int y = i / size;
        for (int k = 0; k < 8; k++) {
            int px = x + (int) Math.round(distance * Math.cos(k * Math.PI / 4));
            int py = y + (int) Math.round(distance * Math.sin(k * Math.PI / 4));
            if (px < 0 || py < 0 || px >= size || py >= size || !belongs[py * size + px]) {
                return false;
            }
        }
        return true;
    }
}
