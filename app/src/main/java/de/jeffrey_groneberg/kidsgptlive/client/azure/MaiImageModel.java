package de.jeffrey_groneberg.kidsgptlive.client.azure;

import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.client.Expenses;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.service.port.ImageModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.telemetry.PaidCall;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** MAI-Image-2.7-Flash: the fast version of the model paints in about 15 seconds instead of 30. Inside the EU, Azure only offers version 2.6. */
@Component
class MaiImageModel implements ImageModel {
    /** Version 2.6, as the template calls it. It cannot leave out the background, so the app cuts it away. */
    private static final String WITH_GREEN_SCREEN = "mai-image-26-flash";

    private final JsonHttp http;
    private final AzureLogin login;
    private final String url;
    private final String deployment;
    private final Expenses expenses;
    private final Telemetry telemetry;

    MaiImageModel(JsonHttp http, AzureLogin login, AssistProperties properties, Expenses expenses, Telemetry telemetry) {
        this.telemetry = telemetry;
        this.expenses = expenses;
        this.http = http;
        this.login = login;
        this.url = properties.azure().imageEndpoint() + "/mai/v1/images/generations";
        this.deployment = properties.azure().imageDeployment();
    }

    @Override
    public byte[] paint(String prompt) {
        return generate(prompt, 1280, false);
    }

    @Override
    public byte[] paintCutOut(String prompt) {
        return deployment.equals(WITH_GREEN_SCREEN)
                ? GreenScreen.remove(generate(prompt + GreenScreen.BACKGROUND, 1024, false)) : generate(prompt, 1024, true);
    }

    private byte[] generate(String prompt, int size, boolean transparent) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", deployment);
        body.put("prompt", prompt);
        body.put("width", size);
        body.put("height", size);
        if (transparent) {
            body.put("background", "transparent");
        }
        JsonNode answer = PaidCall.of(telemetry, "painted pictures", deployment, () -> {
            JsonNode picture = http.post(url, Map.of("Authorization", login.bearer()), body, Duration.ofSeconds(120));
            // The price is for 1024 x 1024 points. We assume that it grows with the area.
            expenses.pieces("painted pictures", deployment, size * size / (1024.0 * 1024));
            return picture;
        });
        String base64 = answer.path("data").path(0).path("b64_json").asString("");
        if (base64.isEmpty()) {
            throw new ModelException("The image model returned no picture", true);
        }
        return Base64.getDecoder().decode(base64);
    }
}
