package de.jeffrey_groneberg.kidsgptlive.client.azure;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

/** Version 2.6 of the painter cannot leave out the background. So it paints a green one, which is removed here as in a film studio. */
final class GreenScreen {
    static final String BACKGROUND = "\nThe background is one flat, bright, pure green (#00ff00) everywhere, like a green screen in a film studio. "
            + "No green light falls on the object.";
    private GreenScreen() {
    }

    /** @return the picture as PNG with a transparent background and soft edges */
    static byte[] remove(byte[] png) {
        try {
            BufferedImage painted = ImageIO.read(new ByteArrayInputStream(png));
            int width = painted.getWidth();
            int height = painted.getHeight();
            // The green is a little different in every picture. The usual one at the upper and lower edge counts.
            int[] edge = IntStream.range(0, width).flatMap(x -> IntStream.of(painted.getRGB(x, 0), painted.getRGB(x, height - 1)))
                    .map(GreenScreen::green).sorted().toArray();
            double screen = edge[edge.length / 2];
            BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int color = painted.getRGB(x, y);
                    int green = green(color);
                    // We have measured it: porcelain reflects up to 0.4 of the green, and in dark corners at least 0.6 of it are left.
                    int alpha = (int) (255 * Math.clamp((0.6 * screen - green) / (0.18 * screen), 0, 1));
                    result.setRGB(x, y, alpha << 24 | (color & 0xffffff) - (Math.max(green, 0) << 8));
                }
            }
            ByteArrayOutputStream cutOut = new ByteArrayOutputStream();
            ImageIO.write(result, "png", cutOut);
            return cutOut.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** How much greener than red and blue a point is. */
    private static int green(int color) {
        return (color >> 8 & 255) - Math.max(color >> 16 & 255, color & 255);
    }
}
