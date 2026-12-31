package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Model;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Part;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Point;

/** Simple parts that melt into each other, for example a snowman. */
final class PartsVolume implements Volume {
    static final int MOST_PARTS = 64;

    private final List<Part> parts;
    private final double blend;

    PartsVolume(Model model) {
        this(model.parts().subList(0, Math.min(MOST_PARTS, model.parts().size())), Math.clamp(model.blend(), 0.01, 0.4));
    }

    private PartsVolume(List<Part> parts, double blend) {
        this.parts = parts;
        this.blend = blend;
    }

    @Override
    public Volume near(Ray ray) {
        return new PartsVolume(parts.stream().filter(part -> isNear(part, ray)).toList(), blend);
    }

    private boolean isNear(Part part, Ray ray) {
        Point at = part.position();
        double reach = switch (part.form()) {
            case BALL, BOX -> Math.sqrt(square(part.size().x()) + square(part.size().y()) + square(part.size().z()));
            case CYLINDER -> Math.hypot(part.size().x(), part.size().y());
            case RING -> Math.abs(part.size().x()) + Math.abs(part.size().y());
            case LIMB, CONE -> {
                Point end = part.end();
                double half = Math.sqrt(square(end.x() - at.x()) + square(end.y() - at.y()) + square(end.z() - at.z())) / 2;
                at = new Point((at.x() + end.x()) / 2, (at.y() + end.y()) / 2, (at.z() + end.z()) / 2);
                yield half + Math.max(Math.abs(part.size().x()), Math.abs(part.size().y()));
            }
        };
        return ray.distanceTo(at.x(), at.y(), at.z()) < reach + blend + 0.05;
    }

    @Override
    public double distance(double x, double y, double z) {
        double result = 10;
        for (Part part : parts) {
            double distance = distance(part, x, y, z);
            result = part.carve() ? -melted(-result, distance) : melted(result, distance);
        }
        return result;
    }

    /** The part whose surface is nearest gives its look. */
    @Override
    public Skin at(double x, double y, double z) {
        Part nearest = null;
        double least = Double.MAX_VALUE;
        for (Part part : parts) {
            double distance = part.carve() ? Double.MAX_VALUE : distance(part, x, y, z);
            if (distance < least) {
                least = distance;
                nearest = part;
            }
        }
        return nearest == null ? Skin.PLAIN : new Skin(nearest.look(), nearest.look().color(), 0);
    }

    /** The smaller of two distances, with a soft transition where both are similar. */
    private double melted(double a, double b) {
        double h = Math.max(blend - Math.abs(a - b), 0) / blend;
        return Math.min(a, b) - h * h * blend / 4;
    }

    private static double distance(Part part, double x, double y, double z) {
        double px = x - part.position().x();
        double py = y - part.position().y();
        double pz = z - part.position().z();
        if (part.form() != Part.Form.LIMB && part.form() != Part.Form.CONE && part.turn() != 0) {
            double angle = Math.toRadians(-part.turn());
            double turnedX = px * Math.cos(angle) - py * Math.sin(angle);
            py = px * Math.sin(angle) + py * Math.cos(angle);
            px = turnedX;
        }
        double sizeX = Math.max(0.01, Math.abs(part.size().x()));
        double sizeY = Math.max(0.01, Math.abs(part.size().y()));
        double sizeZ = Math.max(0.01, Math.abs(part.size().z()));
        return switch (part.form()) {
            case BALL -> {
                double outer = length(px / sizeX, py / sizeY, pz / sizeZ);
                double slope = length(px / (sizeX * sizeX), py / (sizeY * sizeY), pz / (sizeZ * sizeZ));
                yield slope < 1e-6 ? -Math.min(sizeX, Math.min(sizeY, sizeZ)) : outer * (outer - 1) / slope;
            }
            case BOX -> {
                double round = Math.min(0.06, Math.min(sizeX, Math.min(sizeY, sizeZ)) * 0.5);
                double qx = Math.abs(px) - sizeX + round;
                double qy = Math.abs(py) - sizeY + round;
                double qz = Math.abs(pz) - sizeZ + round;
                yield length(Math.max(qx, 0), Math.max(qy, 0), Math.max(qz, 0))
                        + Math.min(Math.max(qx, Math.max(qy, qz)), 0) - round;
            }
            case CYLINDER -> {
                double round = Math.min(0.03, Math.min(sizeX, sizeY) * 0.4);
                double qr = Math.hypot(px, pz) - sizeX + round;
                double qh = Math.abs(py) - sizeY + round;
                yield length(Math.max(qr, 0), Math.max(qh, 0), 0) + Math.min(Math.max(qr, qh), 0) - round;
            }
            case LIMB -> {
                Point from = part.position();
                Point to = part.end();
                double ax = to.x() - from.x();
                double ay = to.y() - from.y();
                double az = to.z() - from.z();
                double lengthSquared = Math.max(1e-6, ax * ax + ay * ay + az * az);
                double along = Math.clamp((px * ax + py * ay + pz * az) / lengthSquared, 0, 1);
                yield length(px - ax * along, py - ay * along, pz - az * along)
                        - (sizeX + (sizeY - sizeX) * along);
            }
            case CONE -> {
                double ax = part.end().x() - part.position().x();
                double ay = part.end().y() - part.position().y();
                double az = part.end().z() - part.position().z();
                double high = Math.max(0.02, length(ax, ay, az));
                double along = (px * ax + py * ay + pz * az) / high;
                double across = Math.sqrt(Math.max(0, px * px + py * py + pz * pz - along * along));
                yield cone(along - high / 2, across, high / 2, sizeX, sizeY);
            }
            case RING -> length(Math.hypot(px, py) - sizeX, pz, 0) - sizeY;
        };
    }

    /** The distance to a cone with flat ends, seen from the side (after Inigo Quilez). Its edges are a little rounded. */
    private static double cone(double along, double across, double half, double lower, double upper) {
        double round = Math.min(0.03, Math.min(half, Math.max(lower, upper)) * 0.3);
        double r1 = Math.max(0.001, lower - round);
        double r2 = Math.max(0.001, upper - round);
        double h = half - round;
        double toCapX = across - Math.min(across, along < 0 ? r1 : r2);
        double toCapY = Math.abs(along) - h;
        double kx = r2 - r1;
        double ky = 2 * h;
        double part = Math.clamp(((r2 - across) * kx + (h - along) * ky) / (kx * kx + ky * ky), 0, 1);
        double toSideX = across - r2 + kx * part;
        double toSideY = along - h + ky * part;
        double sign = toSideX < 0 && toCapY < 0 ? -1 : 1;
        return sign * Math.sqrt(Math.min(toCapX * toCapX + toCapY * toCapY, toSideX * toSideX + toSideY * toSideY)) - round;
    }

    private static double square(double value) {
        return value * value;
    }

    static double length(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }
}
