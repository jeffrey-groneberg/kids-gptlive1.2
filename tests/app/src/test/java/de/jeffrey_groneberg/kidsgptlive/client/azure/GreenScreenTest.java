package de.jeffrey_groneberg.kidsgptlive.client.azure;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GreenScreenTest {
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "a pure green,                00ff00, 00ff00, 0",
            "the green it really paints,  08a54b, 08a54b, 0",
            "a dark corner,               08a54b, 0a8048, 0",
            "white porcelain,             08a54b, f2f2f2, 255",
            "a dark fold,                 08a54b, 505558, 255",
            "porcelain that reflects it,  08a54b, 78a07d, 255",
    })
    void onlyTheBackgroundDisappears(String point, String screen, String color, int alpha) throws IOException {
        int result = cutOut(Integer.parseInt(screen, 16), Integer.parseInt(color, 16));

        assertThat(result >>> 24).isEqualTo(alpha);
        assertThat(result >> 8 & 255).as("no green is left").isLessThanOrEqualTo(Math.max(result >> 16 & 255, result & 255));
    }

    /** What becomes of one point in the middle of the screen. */
    private static int cutOut(int screen, int color) throws IOException {
        BufferedImage painted = new BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB);
        painted.setRGB(0, 0, 3, 3, IntStream.generate(() -> screen).limit(9).toArray(), 0, 3);
        painted.setRGB(1, 1, color);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(painted, "png", png);
        return ImageIO.read(new ByteArrayInputStream(GreenScreen.remove(png.toByteArray()))).getRGB(1, 1);
    }
}
