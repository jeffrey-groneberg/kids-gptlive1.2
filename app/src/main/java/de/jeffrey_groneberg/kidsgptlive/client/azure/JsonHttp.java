package de.jeffrey_groneberg.kidsgptlive.client.azure;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import org.springframework.stereotype.Component;
import de.jeffrey_groneberg.kidsgptlive.client.KnowingServer;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Sends JSON to a web service and reads the JSON answer. */
@Component
public class JsonHttp {
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final KnowingServer servers = new KnowingServer();
    private final JsonMapper json;

    public JsonHttp(JsonMapper json) {
        this.json = json;
    }

    /**
     * Posts {@code body} and returns the answer.
     *
     * @throws ModelException when the service answers with an error or not in time
     */
    public JsonNode post(String url, Map<String, String> headers, Object body, Duration timeout) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        headers.forEach(builder::header);
        HttpRequest request = builder.build();
        HttpResponse.BodyHandler<String> text = HttpResponse.BodyHandlers.ofString();
        try {
            HttpResponse<String> response = servers.orAnother(http.send(request, text), request, text);
            if (response.statusCode() >= 300) {
                String problem = response.body();
                String shortText = problem.substring(0, Math.min(400, problem.length()));
                throw new ModelException("HTTP " + response.statusCode() + " from " + URI.create(url).getHost()
                        + ": " + shortText, problem.contains("content_filter") || problem.contains("content_safety"));
            }
            return json.readTree(response.body());
        } catch (IOException e) {
            throw new ModelException("No answer from " + URI.create(url).getHost(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelException("Interrupted while waiting for " + URI.create(url).getHost(), e);
        }
    }
}
