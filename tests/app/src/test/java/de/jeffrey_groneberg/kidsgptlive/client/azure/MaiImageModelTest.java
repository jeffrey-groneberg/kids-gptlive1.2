package de.jeffrey_groneberg.kidsgptlive.client.azure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.Map;

import javax.imageio.ImageIO;

import de.jeffrey_groneberg.kidsgptlive.client.Expenses;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class MaiImageModelTest {
    private static final String NEWEST = "mai-image-27-flash";
    private static final String INSIDE_THE_EU = "mai-image-26-flash";
    private static final byte[] ON_GREEN = whiteOnGreen();

    private final JsonHttp http = mock(JsonHttp.class);
    private final Expenses expenses = mock(Expenses.class);

    @Test
    void theNewestPainterLeavesOutTheBackgroundItself() {
        byte[] picture = painter(NEWEST).paintCutOut("a whale");

        assertThat(request()).isEqualTo(Map.of("model", NEWEST, "prompt", "a whale", "width", 1024, "height", 1024, "background", "transparent"));
        assertThat(picture).as("nothing has to be cut away").isEqualTo(ON_GREEN);
    }

    /** Version 2.6 answers with an error if it gets a parameter that it doesn't know. */
    @Test
    void insideTheEuTheAppCutsAwayAGreenBackground() throws IOException {
        byte[] picture = painter(INSIDE_THE_EU).paintCutOut("a whale");

        assertThat(request()).isEqualTo(Map.of("model", INSIDE_THE_EU, "prompt", "a whale" + GreenScreen.BACKGROUND, "width", 1024, "height", 1024));
        BufferedImage cutOut = ImageIO.read(new ByteArrayInputStream(picture));
        assertThat(cutOut.getRGB(0, 0) >>> 24).as("the background").isZero();
        assertThat(cutOut.getRGB(4, 4)).as("the whale").isEqualTo(Color.WHITE.getRGB());
    }

    @ParameterizedTest
    @ValueSource(strings = {NEWEST, INSIDE_THE_EU})
    void aPaintedPictureKeepsItsBackground(String deployment) {
        assertThat(painter(deployment).paint("a dragon")).isEqualTo(ON_GREEN);

        assertThat(request()).isEqualTo(Map.of("model", deployment, "prompt", "a dragon", "width", 1280, "height", 1280));
        verify(expenses).pieces(any(), eq(deployment), eq(1.5625));
    }

    private MaiImageModel painter(String deployment) {
        AssistProperties properties = new AssistProperties(new AssistProperties.Azure("a-resource", "", "", "", "", deployment, "", ""), null, Map.of());
        when(http.post(eq("https://a-resource.services.ai.azure.com/mai/v1/images/generations"), any(), any(), any()))
                .thenReturn(JsonMapper.shared().readTree("{\"data\":[{\"b64_json\":\"" + Base64.getEncoder().encodeToString(ON_GREEN) + "\"}]}"));
        AzureLogin login = mock(AzureLogin.class);
        when(login.bearer()).thenReturn("Bearer test");
        return new MaiImageModel(http, login, properties, expenses, new Telemetry(OpenTelemetry.noop()));
    }

    private Object request() {
        ArgumentCaptor<Object> body = ArgumentCaptor.captor();
        verify(http).post(any(), any(), body.capture(), any());
        return body.getValue();
    }

    private static byte[] whiteOnGreen() {
        BufferedImage picture = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = picture.createGraphics();
        graphics.setColor(Color.GREEN);
        graphics.fillRect(0, 0, 8, 8);
        graphics.setColor(Color.WHITE);
        graphics.fillRect(2, 2, 4, 4);
        graphics.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            ImageIO.write(picture, "png", png);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return png.toByteArray();
    }
}
