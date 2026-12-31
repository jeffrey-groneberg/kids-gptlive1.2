package de.jeffrey_groneberg.kidsgptlive.client.azure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatObject;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.GZIPInputStream;

import com.azure.monitor.opentelemetry.autoconfigure.AzureMonitorAutoConfigureOptions;
import com.sun.net.httpserver.HttpServer;
import de.jeffrey_groneberg.kidsgptlive.telemetry.PaidCall;
import de.jeffrey_groneberg.kidsgptlive.telemetry.TalkTrace;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What arrives in Application Insights. The queries of the workbook in {@code infra/azure} need exactly these names. */
class AzureMonitorTest {
    private final List<JsonNode> arrived = new CopyOnWriteArrayList<>();
    private HttpServer applicationInsights;

    @BeforeEach
    void start() throws IOException {
        applicationInsights = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        applicationInsights.createContext("/", request -> {
            boolean packed = "gzip".equals(request.getRequestHeaders().getFirst("Content-Encoding"));
            byte[] body = (packed ? new GZIPInputStream(request.getRequestBody()) : request.getRequestBody()).readAllBytes();
            List<JsonNode> items = new String(body, StandardCharsets.UTF_8).lines().map(JsonMapper.shared()::readTree).toList();
            arrived.addAll(items);
            byte[] answer = "{\"itemsReceived\":%1$d,\"itemsAccepted\":%1$d,\"errors\":[]}".formatted(items.size()).getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(200, answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        applicationInsights.start();
    }

    @AfterEach
    void stop() {
        applicationInsights.stop(0);
    }

    private static JsonNode data(JsonNode item) {
        return item.path("data").path("baseData");
    }

    private JsonNode named(String name) {
        return arrived.stream().filter(item -> data(item).path("name").asString("").equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aTalkArrivesAsOneSessionWithItsCosts() {
        String connection = "InstrumentationKey=00000000-0000-0000-0000-000000000000;IngestionEndpoint=http://localhost:" + applicationInsights.getAddress().getPort() + "/";
        try (OpenTelemetrySdk sdk = AzureMonitor.sendingTo(new AzureMonitorAutoConfigureOptions().connectionString(connection))) {
            Telemetry telemetry = new Telemetry(sdk);
            TalkTrace talk = new TalkTrace(telemetry, "5e1f-talk", false);
            talk.personSpeaks();
            talk.within(() -> PaidCall.ofModel(telemetry, "scene", "gpt-6.2-sol", () -> {
                PaidCall.paid(0.5, Map.of("input", 1200.0, "output", 300.0));
                return null;
            }));
            talk.answerIsHeard(Duration.ofMillis(1400));
            talk.event("answer.stopped", Map.of("reason", Thread.State.BLOCKED));
            talk.closes();
            talk.end(false);
        }

        JsonNode session = named("session"), question = named("question"), scene = named("scene");
        assertThat(session.path("data").path("baseType").asString()).isEqualTo("RequestData");
        assertThat(data(session).path("properties").path("assist.questions").asString()).isEqualTo("1");
        assertThat(arrived).allSatisfy(item -> {
            assertThat(item.path("tags").path("ai.session.id").asString()).isEqualTo("5e1f-talk");
            assertThat(item.path("tags").path("ai.operation.id")).isEqualTo(session.path("tags").path("ai.operation.id"));
            assertThat(item.path("tags").path("ai.cloud.role").asString()).isEqualTo("kids-gptlive");
        });
        assertThat(data(question).path("properties").path("assist.answer.wait_ms").asString()).isEqualTo("1400");
        assertThat(scene.path("tags").path("ai.operation.parentId")).isEqualTo(data(question).path("id"));
        assertThatObject(data(scene)).returns("gpt-6.2-sol", call -> call.path("target").asString())
                .returns("0.5", call -> call.path("properties").path("assist.cost_cents").asString())
                .returns("1", call -> call.path("properties").path("assist.question").asString())
                .returns("chat", call -> call.path("properties").path("gen_ai.operation.name").asString())
                .returns("1200", call -> call.path("properties").path("gen_ai.usage.input_tokens").asString());
        assertThat(arrived).as("a stopped answer").anySatisfy(item -> assertThat(data(item).path("message").asString("")).isEqualTo("answer.stopped"));
        assertThat(arrived).as("nothing but the talk is sent").hasSize(6);
    }
}
