package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;

import de.jeffrey_groneberg.kidsgptlive.service.port.ImageModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import org.springframework.stereotype.Component;

/** Lets the painter make a white sculpture of a thing. The outline and the folds of it become the shape. */
@Component
class Sculptor {
    private static final int SIZE = 512;
    private static final int MOST_ATTEMPTS = 3;

    private final ImageModel imageModel;

    Sculptor(ImageModel imageModel) {
        this.imageModel = imageModel;
    }

    /** A PNG picture with a transparent background. */
    byte[] sculpt(String look) {
        String prompt = """
                A single sculpture of %s. Made of smooth, glossy, pure white porcelain with soft, rounded, liquid forms. \
                Thick sturdy limbs, simplified and instantly recognizable outline, clearly modelled features. \
                Animals and characters have friendly eyes. Things, plants, food and buildings look like the real thing: \
                they never have a face, eyes, arms or legs. \
                Straight orthographic view, the whole object is visible and centered with some space around it. \
                Soft even studio light from the upper left. No ground, no shadow below, no base, no color, no text, \
                nothing else in the picture.""".formatted(look);
        for (int attempt = 1; ; attempt++) {
            BufferedImage picture = smaller(imageModel.paintCutOut(prompt));
            if (isCutOut(picture)) {
                return png(picture);
            }
            if (attempt == MOST_ATTEMPTS) {
                throw new ModelException("The sculpture has no clear outline", false);
            }
        }
    }

    /** Sometimes a part of the background stays. Then there is something at the edge, or almost everything is filled. */
    private static boolean isCutOut(BufferedImage picture) {
        int filled = 0;
        int atTheEdge = 0;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (picture.getRGB(x, y) >>> 24 > 128) {
                    filled++;
                    if (x < 2 || y < 2 || x >= SIZE - 2 || y >= SIZE - 2) {
                        atTheEdge++;
                    }
                }
            }
        }
        double part = filled / (double) (SIZE * SIZE);
        return part > 0.03 && part < 0.85 && atTheEdge < SIZE / 8;
    }

    private static BufferedImage smaller(byte[] png) {
        try {
            BufferedImage large = ImageIO.read(new ByteArrayInputStream(png));
            BufferedImage small = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = small.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(large, 0, 0, SIZE, SIZE, null);
            graphics.dispose();
            return small;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Porcelain has no color, so whatever the picture still has becomes gray. */
    private static byte[] png(BufferedImage picture) {
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int color = picture.getRGB(x, y);
                int gray = Math.max(color >> 16 & 255, color & 255);
                picture.setRGB(x, y, color & 0xff000000 | gray << 16 | gray << 8 | gray);
            }
        }
        try {
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            ImageIO.write(picture, "png", result);
            return result.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
