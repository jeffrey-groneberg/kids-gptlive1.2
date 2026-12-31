package de.jeffrey_groneberg.kidsgptlive.model.scene;

/**
 * How much room a display has. The shorter side always reaches from -1 to 1, so an upright display is higher and a wide
 * one is wider.
 *
 * @param width  the largest x at which something can be seen
 * @param height the largest y at which something can be seen
 */
public record StageSize(double width, double height) {
    private static final double LARGEST = 2;

    public StageSize {
        width = Double.isFinite(width) ? Math.clamp(width, 0.8, LARGEST) : 1;
        height = Double.isFinite(height) ? Math.clamp(height, 0.8, LARGEST) : 1;
    }
}
