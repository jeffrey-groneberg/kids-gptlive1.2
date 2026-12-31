package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.function.DoubleBinaryOperator;

import javax.imageio.ImageIO;

import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;
import org.springframework.stereotype.Component;

/** Draws the shapes that can be calculated, and reads sculpted pictures. Everything becomes a {@link Relief}. */
@Component
class ShapeRenderer {
    private static final int SIZE = 512;
    /** Curves are drawn a little further than their range, because their edges are thick. */
    private static final double BEYOND = 1.2;

    private final Font font;

    ShapeRenderer() {
        try (InputStream file = getClass().getResourceAsStream("/fonts/Andika-Bold.ttf")) {
            font = Font.createFont(Font.TRUETYPE_FONT, file).deriveFont(200f);
        } catch (IOException | FontFormatException e) {
            throw new IllegalStateException("The font for letters is missing", e);
        }
    }

    Relief text(ShapeSpec.Text spec) {
        String text = spec.text().strip();
        if (text.isEmpty() || text.length() > 6) {
            throw new IllegalArgumentException("1 to 6 letters or digits");
        }
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Shape outline = font.createGlyphVector(graphics.getFontRenderContext(), text).getOutline();
        Rectangle2D box = outline.getBounds2D();
        double scale = SIZE * 0.9 / Math.max(box.getWidth(), box.getHeight());
        AffineTransform toMiddle = new AffineTransform();
        toMiddle.translate(SIZE / 2.0, SIZE / 2.0);
        toMiddle.scale(scale, scale);
        toMiddle.translate(-box.getCenterX(), -box.getCenterY());
        graphics.setColor(Color.WHITE);
        graphics.fill(toMiddle.createTransformedShape(outline));
        graphics.dispose();
        return withoutDetail(picture(image));
    }

    Relief function(ShapeSpec.Function spec) {
        double range = Math.clamp(spec.range(), 0.2, 100);
        DoubleBinaryOperator inside = switch (spec.form()) {
            case AREA -> {
                Formula formula = Formula.parse(spec.formula(), "x", "y");
                yield (x, y) -> formula.value(x, y);
            }
            case POLAR -> {
                Formula formula = Formula.parse(spec.formula(), "a");
                yield (x, y) -> formula.value(Math.atan2(y, x)) - Math.hypot(x, y);
            }
            case GRAPH -> {
                Formula formula = Formula.parse(spec.formula(), "x");
                double thickness = range * 0.07;
                yield (x, y) -> {
                    // A steep curve is drawn as thick as a flat one: divide by its slope.
                    double value = formula.value(x);
                    double slope = (formula.value(x + 0.001 * range) - value) / (0.001 * range);
                    double beyond = Math.max(0, Math.abs(x) - range + thickness);
                    return thickness - Math.hypot(beyond, Math.abs(y - value) / Math.sqrt(1 + slope * slope));
                };
            }
        };
        float[] coverage = new float[SIZE * SIZE];
        for (int row = 0; row < SIZE; row++) {
            for (int column = 0; column < SIZE; column++) {
                // Four samples per point give a smooth edge.
                int hits = 0;
                for (int sample = 0; sample < 4; sample++) {
                    double x = (2 * (column + 0.25 + 0.5 * (sample % 2)) / SIZE - 1) * range * BEYOND;
                    double y = (1 - 2 * (row + 0.25 + 0.5 * (sample / 2)) / SIZE) * range * BEYOND;
                    if (inside.applyAsDouble(x, y) > 0) {
                        hits++;
                    }
                }
                coverage[row * SIZE + column] = hits / 4f;
            }
        }
        return new Relief(SIZE, coverage, null, null, SIZE / (2 * BEYOND));
    }

    Relief model(ShapeSpec.Model spec) {
        return ModelSculptor.sculpt(volume(spec), spec.view(), SIZE);
    }

    static Volume volume(ShapeSpec.Model spec) {
        if (spec.parts().isEmpty()) {
            throw new IllegalArgumentException("A model needs at least one part");
        }
        return new PartsVolume(spec);
    }

    /** A sculpture painted on a transparent background: the outline is its shape, light and shadow are its details. */
    Relief picture(byte[] png) {
        try {
            return picture(ImageIO.read(new ByteArrayInputStream(png)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Relief picture(BufferedImage image) {
        int size = Math.max(image.getWidth(), image.getHeight());
        float[] coverage = new float[size * size];
        float[] brightness = new float[size * size];
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                float red = (argb >> 16 & 255) / 255f;
                float green = (argb >> 8 & 255) / 255f;
                float blue = (argb & 255) / 255f;
                coverage[y * size + x] = (argb >>> 24) / 255f;
                brightness[y * size + x] = 0.3f * red + 0.59f * green + 0.11f * blue;
            }
        }
        return new Relief(size, coverage, null, brightness, 0);
    }

    private static Relief withoutDetail(Relief relief) {
        return new Relief(relief.size(), relief.coverage(), relief.height(), null, relief.unit());
    }
}
