package de.jeffrey_groneberg.kidsgptlive.service.shape;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Look;

/**
 * A painted sculpture as a body with a front and an equal back. That is not exactly true for an elephant, but as long as
 * nobody walks around it, it can be turned a little and cut open.
 */
final class ReliefVolume implements Volume {
    /** How thick a sculpture is compared with its half width. */
    private static final double DEPTH = 0.55;

    private final Relief relief;
    private final float[] distance;
    private final float[] height;
    /** The distance without the small bays and corners of the outline. */
    private final float[] calm;

    ReliefVolume(Relief drawn) {
        this.relief = drawn.fitted(ShapeBaker.DETAIL_SIZE);
        ShapeBaker.Outline outline = ShapeBaker.outline(drawn);
        this.distance = outline.distance();
        this.height = outline.height();
        this.calm = ShapeBaker.blurred(distance, ShapeBaker.SIZE, 7);
    }

    @Override
    public double distance(double x, double y, double z) {
        double toOutline = Relief.sample(distance, ShapeBaker.SIZE, x, y) / (ShapeBaker.SIZE / 2.0 * Relief.FILL);
        double toFront = Math.abs(z) - DEPTH * Relief.sample(height, ShapeBaker.SIZE, x, y);
        double beyond = Math.max(Math.abs(x), Math.abs(y)) - 1.1;
        // Steep slopes make the numbers too large, so the steps are shorter.
        double near = Math.max(toOutline, toFront * 0.45);
        return beyond > 0 ? Math.max(near, beyond) : near;
    }

    /** Layers follow the outline. The front is painted, and its small waves would be visible in every layer. */
    @Override
    public double depth(double x, double y, double z) {
        double unit = ShapeBaker.SIZE / 2.0 * Relief.FILL;
        double exact = -Relief.sample(distance, ShapeBaker.SIZE, x, y) / unit;
        double soft = -Relief.sample(calm, ShapeBaker.SIZE, x, y) / unit;
        double deep = Math.clamp(exact / 0.15, 0, 1);
        return exact + (soft - exact) * deep;
    }

    @Override
    public Skin at(double x, double y, double z) {
        float detail = relief.detail() == null ? 0 : Relief.sample(relief.detail(), relief.size(), x, y);
        return new Skin(Look.PLAIN, relief.colors() == null ? null : relief.colorAt(x, y), detail);
    }
}
