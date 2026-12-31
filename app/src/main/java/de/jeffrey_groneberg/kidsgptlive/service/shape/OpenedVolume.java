package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Cut;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Layer;

/** Another volume that was cut open. Its layers follow its outside, like the skin and the flesh of an apple. */
final class OpenedVolume implements Volume {
    /** What is farther behind the cut than this is still the outside. */
    private static final double BEHIND = 0.045;
    private static final int SAMPLES = 36;
    /** How round the edges of the cut are. A liquid has no sharp ones. */
    private static final double ROUND = 0.11;
    /** Every layer bulges a little out of the cut, and between two layers there is a soft groove. */
    private static final double BULGE = 0.028;

    private final Volume outside;
    private final Cut cut;
    private final List<Layer> layers;
    /** The distance from the surface to the deepest point inside. */
    private final double deepest;

    OpenedVolume(Volume outside, Cut cut, List<Layer> layers) {
        this(outside, cut, layers, deepestPoint(outside));
    }

    private OpenedVolume(Volume outside, Cut cut, List<Layer> layers, double deepest) {
        this.outside = outside;
        this.cut = cut;
        this.layers = layers;
        this.deepest = deepest;
    }

    private static double deepestPoint(Volume volume) {
        double deepest = 0.02;
        for (int i = 0; i < SAMPLES * SAMPLES * SAMPLES; i++) {
            double x = 2.0 * (i % SAMPLES) / (SAMPLES - 1) - 1;
            double y = 2.0 * (i / SAMPLES % SAMPLES) / (SAMPLES - 1) - 1;
            double z = 2.0 * (i / SAMPLES / SAMPLES) / (SAMPLES - 1) - 1;
            deepest = Math.max(deepest, volume.depth(x, y, z));
        }
        return deepest;
    }

    @Override
    public Volume near(Ray ray) {
        return new OpenedVolume(outside.near(ray), cut, layers, deepest);
    }

    @Override
    public double distance(double x, double y, double z) {
        double missing = missing(x, y, z);
        double surface = outside.distance(x, y, z);
        if (missing > -0.1 && missing < 0.1 && surface < 0) {
            missing -= bulge(outside.depth(x, y, z) / deepest);
        }
        double mixed = Math.max(ROUND - Math.abs(surface - missing), 0) / ROUND;
        return Math.max(surface, missing) + mixed * mixed * ROUND * 0.25;
    }

    /** How far a point is inside of what was cut away. */
    private double missing(double x, double y, double z) {
        return switch (cut) {
            case QUARTER -> Math.min(x, Math.min(y, z));
            case HALF -> z;
            case TOP -> y;
        };
    }

    /** 0 between two layers, and most in the middle of a layer. */
    private double bulge(double depth) {
        double reached = 0;
        for (Layer layer : layers) {
            if (depth < reached + layer.thickness()) {
                double part = Math.max(0, (depth - reached) / layer.thickness());
                // In the middle of everything there is no other side.
                part = layer == layers.getLast() ? part / 2 : part;
                double height = Math.sqrt(Math.max(0, 1 - Math.pow(2 * part - 1, 2)));
                return BULGE * Math.min(1, layer.thickness() * 5) * height;
            }
            reached += layer.thickness();
        }
        return BULGE;
    }

    @Override
    public Skin at(double x, double y, double z) {
        if (missing(x, y, z) < -BEHIND || layers.isEmpty()) {
            return outside.at(x, y, z);
        }
        double depth = Math.max(0, outside.depth(x, y, z)) / deepest;
        double reached = 0;
        for (Layer layer : layers) {
            reached += layer.thickness();
            if (depth <= reached) {
                return new Skin(layer.look(), layer.look().color(), 0);
            }
        }
        Layer last = layers.getLast();
        return new Skin(last.look(), last.look().color(), 0);
    }
}
