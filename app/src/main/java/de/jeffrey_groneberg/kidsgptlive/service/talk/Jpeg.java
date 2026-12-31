package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Draws a picture again as a JPEG file in a sensible size. The display has little memory, so small files matter. The
 * new file contains only the picture: the place, the time and the phone model that cameras write into photos are gone.
 */
final class Jpeg {
    private static final float QUALITY = 0.9f;

    private Jpeg() {
    }

    /** @throws IllegalArgumentException when this is not a picture */
    static byte[] from(byte[] picture, int longestEdge) {
        try {
            BufferedImage original = ImageIO.read(new ByteArrayInputStream(picture));
            if (original == null) {
                throw new IllegalArgumentException("This is not a photo that can be read");
            }
            double scale = Math.min(1, (double) longestEdge / Math.max(original.getWidth(), original.getHeight()));
            int width = Math.max(1, (int) Math.round(original.getWidth() * scale));
            int height = Math.max(1, (int) Math.round(original.getHeight() * scale));
            BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = result.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(original, 0, 0, width, height, Color.WHITE, null);
            graphics.dispose();
            return written(result);
        } catch (IOException e) {
            throw new IllegalArgumentException("This is not a photo that can be read", e);
        }
    }

    private static byte[] written(BufferedImage image) throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(file)) {
            ImageWriteParam settings = writer.getDefaultWriteParam();
            settings.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            settings.setCompressionQuality(QUALITY);
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), settings);
        } finally {
            writer.dispose();
        }
        return file.toByteArray();
    }
}
