package de.jeffrey_groneberg.kidsgptlive.service.shape;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Look;

/** Something with three dimensions: x to the right, y up, z to the viewer. It fits into the cube from -1 to 1. */
interface Volume {
    /** How far it is to the surface, negative inside. The number may be too small, but never much too large. */
    double distance(double x, double y, double z);

    /** How deep a point is inside, for the layers of something that was cut open. */
    default double depth(double x, double y, double z) {
        return -distance(x, y, z);
    }

    /** What can be seen at this point of the surface. */
    Skin at(double x, double y, double z);

    /**
     * @param look   what this point belongs to
     * @param color  its color, or null if it has none of its own
     * @param detail fine structure around 0
     */
    record Skin(Look look, Integer color, float detail) {
        static final Skin PLAIN = new Skin(Look.PLAIN, null, 0);
    }

    /** Parts that cannot be hit by this ray do not have to be asked again and again. */
    default Volume near(Ray ray) {
        return this;
    }

    /** All points from + way * direction. */
    record Ray(double x, double y, double z, double dx, double dy, double dz) {
        /** How far a point is away from the line of the ray. */
        double distanceTo(double px, double py, double pz) {
            double ax = px - x;
            double ay = py - y;
            double az = pz - z;
            double along = ax * dx + ay * dy + az * dz;
            return Math.sqrt(Math.max(0, ax * ax + ay * ay + az * az - along * along));
        }
    }
}
