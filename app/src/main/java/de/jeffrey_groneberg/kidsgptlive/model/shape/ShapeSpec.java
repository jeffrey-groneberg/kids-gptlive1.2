package de.jeffrey_groneberg.kidsgptlive.model.shape;

import java.util.List;

/**
 * How a language model describes a form. It is data, never code.
 *
 * <p>To teach the avatar a new kind of form: add a record here, describe it in {@code Grammar}, read it in
 * {@code SceneReader} and draw it in {@code ShapeRenderer}. The compiler reports every place that has to handle it.
 */
public sealed interface ShapeSpec {

    /** A sculpture from the library, for example "elephant". Ready at once. */
    record Known(String id) implements ShapeSpec {
    }

    /** From where a form is seen, in degrees. Positive numbers show more of its right side and of its upper side. */
    record View(double side, double above) {
        public static final View FRONT = new View(0, 0);
    }

    /** Up to six letters, digits or signs, for example "B" or "7+5". */
    record Text(String text) implements ShapeSpec {
    }

    /**
     * A mathematical function, evaluated by {@code Formula}.
     *
     * @param form    how the formula is meant
     * @param formula for AREA the points where the result is above zero belong to the shape (variables x, y); for
     *                POLAR the result is the distance from the center (variable a, the angle); for GRAPH the result
     *                is the height of the curve (variable x)
     * @param range   half of the visible width, for example 6.28 to see one wave of sin(x) on each side
     */
    record Function(Form form, String formula, double range) implements ShapeSpec {
        public enum Form { AREA, POLAR, GRAPH }
    }

    /**
     * A 3D model built from simple parts that melt into each other.
     *
     * @param blend how softly the parts melt together, from 0 to 0.4
     */
    record Model(List<Part> parts, double blend, View view) implements ShapeSpec {
        public Model {
            parts = List.copyOf(parts);
        }

        public Model(List<Part> parts, double blend) {
            this(parts, blend, View.FRONT);
        }
    }

    /**
     * One part of a {@link Model}. The model fits into a cube from -1 to 1: x to the right, y up, z to the viewer.
     *
     * @param form  BALL (size = the three radii), BOX (size = half of the edges), LIMB (from position to end, size.x
     *              = radius at the start, size.y = radius at the end), RING (size.x = radius, size.y = thickness), CYLINDER
     *              (size.x = radius, size.y = half of its height, it stands upright), CONE (as LIMB, but both ends are flat)
     * @param turn  rotation in degrees, counterclockwise as seen by the viewer
     * @param carve true cuts this part out instead of adding it
     * @param look  its own color, material and name, or {@link Look#PLAIN}
     */
    record Part(Form form, Point position, Point end, Point size, double turn, boolean carve, Look look) {
        public enum Form { BALL, BOX, LIMB, RING, CYLINDER, CONE }

        public Part(Form form, Point position, Point end, Point size, double turn, boolean carve) {
            this(form, position, end, size, turn, carve, Look.PLAIN);
        }
    }

    /**
     * How a part or a layer looks.
     *
     * @param name     labels and arrows can point at it, or null
     * @param color    red, green and blue as one number, or null for the color of the whole thing
     * @param liquid for example "glowing", or null for the liquid of the whole thing
     */
    record Look(String name, Integer color, String liquid) {
        public static final Look PLAIN = new Look(null, null, null);
    }

    record Point(double x, double y, double z) {
    }

    /**
     * Any other form, cut open, so that everybody can see what is inside.
     *
     * @param layers from the outside to the middle
     */
    record Opened(ShapeSpec outside, Cut cut, List<Layer> layers) implements ShapeSpec {
        public Opened {
            layers = List.copyOf(layers);
        }
    }

    enum Cut {
        /** The upper right front is missing. */
        QUARTER,
        /** The front half is missing. */
        HALF,
        /** The upper half is missing, as if somebody had taken off the lid. */
        TOP
    }

    /** @param thickness as a part of the way from the surface to the middle. All together are 1. */
    record Layer(Look look, double thickness) {
    }
}
