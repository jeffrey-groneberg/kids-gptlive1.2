package de.jeffrey_groneberg.kidsgptlive.client.copilot;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.util.concurrent.CompletableFuture;

import com.microsoft.copilot.AllowCopilotExperimental;
import com.microsoft.copilot.CopilotRequestContext;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AllowCopilotExperimental
class InstructionCacheTest {
    private final JsonMapper json = new JsonMapper();
    private final InstructionCache cache = new InstructionCache(json);

    private JsonNode marked(String said) {
        return json.readTree(cache.marked("""
                {"model":"m","stream":true,"prompt_cache_key":"session %1$s","input":[{"role":"system","content":[{"type":"input_text","text":"You are a director"}]},\
                {"role":"user","content":[{"type":"input_text","text":"%1$s"}]}]}""".formatted(said).getBytes(UTF_8), "You are a", true));
    }

    @Test
    void onlyTheInstructionsAreStoredAndNeverWhatPeopleSay() {
        JsonNode request = marked("Hallo");

        assertThat(request.path("input").path(0).path("content").valueStream()).allSatisfy(part ->
                assertThat(part.path("prompt_cache_breakpoint").path("mode").asString()).isEqualTo("explicit"));
        assertThat(request.path("input").path(1).toString()).doesNotContain("cache");
        assertThat(request.path("prompt_cache_options").path("mode").asString()).as("only what is marked").isEqualTo("explicit");
        assertThat(request.path("stream").asBoolean()).isTrue();
    }

    @Test
    void theRulesAreStoredWithoutWhatIsDifferentInEveryHome() {
        assertThat(marked("Hallo").path("input").path(0).path("content").valueStream().map(part -> part.path("text").asString()))
                .containsExactly("You are a", " director");
    }

    @Test
    void everySessionFindsTheSameInstructions() {
        assertThat(marked("Hallo").path("prompt_cache_key")).isEqualTo(marked("Warum?").path("prompt_cache_key"));
    }

    @Test
    void whatItDoesNotKnowStaysAsItIs() {
        byte[] other = "{\"model\":\"m\",\"input\":\"Hallo\"}".getBytes(UTF_8);

        assertThat(cache.marked(other, "", false)).isEqualTo(other);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void theLogNamesTheModelThatHasReachedItsLimit(CapturedOutput log) throws Exception {
        HttpServer azure = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        azure.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("retry-after", "7");
            exchange.sendResponseHeaders(429, -1);
            exchange.close();
        });
        azure.start();
        try {
            CopilotRequestContext context = mock(CopilotRequestContext.class);
            when(context.sessionId()).thenReturn("a session");
            when(context.cancellation()).thenReturn(new CompletableFuture<>());
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + azure.getAddress().getPort() + "/"))
                    .POST(HttpRequest.BodyPublishers.ofString("{\"model\":\"gpt-6-luna\",\"input\":\"Hallo\"}")).build();

            assertThat(cache.sendRequest(request, context).statusCode()).isEqualTo(429);
        } finally {
            azure.stop(0);
        }
        assertThat(log).contains("gpt-6-luna has reached its limit (HTTP 429), and Azure asks to wait for 7 s");
    }
}
