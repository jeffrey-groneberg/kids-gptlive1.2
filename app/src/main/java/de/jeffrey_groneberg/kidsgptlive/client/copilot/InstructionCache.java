package de.jeffrey_groneberg.kidsgptlive.client.copilot;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;

import de.jeffrey_groneberg.kidsgptlive.client.KnowingServer;
import com.microsoft.copilot.AllowCopilotExperimental;
import com.microsoft.copilot.CopilotRequestContext;
import com.microsoft.copilot.CopilotRequestHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lets the service keep long instructions that are the same in every session. It charges a twentieth for what it already knows.
 *
 * <p>Since GPT-5.6 the service only recognizes instructions again if their end is marked, and the SDK does not do that for models of our
 * own. See https://learn.microsoft.com/azure/foundry/openai/how-to/prompt-caching
 */
@AllowCopilotExperimental
class InstructionCache extends CopilotRequestHandler {
    private record Kept(String rules, boolean allDay) {
    }

    private static final Logger log = LoggerFactory.getLogger(InstructionCache.class);
    private static final int LIMIT_REACHED = 429;

    private final Map<String, Kept> sessions = new ConcurrentHashMap<>();
    private final KnowingServer servers = new KnowingServer();
    private final JsonMapper json;

    InstructionCache(JsonMapper json) {
        this.json = json;
    }

    /** The instructions of this session will be used again. Storing them costs a quarter more than reading them once, for the whole day 2.5 times as much. */
    void keepInstructionsOf(String session, String rules, boolean allDay) {
        sessions.put(session, new Kept(rules, allDay));
    }

    boolean isKeptAllDay(String session) {
        Kept kept = sessions.get(session);
        return kept != null && kept.allDay();
    }

    void forget(String session) {
        sessions.remove(session);
    }

    @Override
    protected HttpResponse<InputStream> sendRequest(HttpRequest request, CopilotRequestContext context) throws Exception {
        Kept kept = sessions.get(context.sessionId());
        if (kept == null || request.bodyPublisher().isEmpty()) {
            return send(request, context);
        }
        byte[] body = marked(read(request.bodyPublisher().get()), kept.rules(), kept.allDay());
        return send(HttpRequest.newBuilder(request, (name, value) -> true)
                .method(request.method(), HttpRequest.BodyPublishers.ofByteArray(body)).build(), context);
    }

    private HttpResponse<InputStream> send(HttpRequest request, CopilotRequestContext context) throws Exception {
        HttpResponse<InputStream> response = servers.orAnother(super.sendRequest(request, context), request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() == LIMIT_REACHED && request.bodyPublisher().isPresent()) {
            // The SDK may ask again by itself. Without this line, nobody would know why an answer is late or missing.
            log.warn("{} has reached its limit (HTTP 429), and Azure asks to wait for {} s", json.readTree(read(request.bodyPublisher().get()))
                    .path("model").asString("A model"), response.headers().firstValue("retry-after").orElse("some"));
        }
        return response;
    }

    /** The SDK writes the instructions into the first message. Behind them comes what the family says, which is never stored. */
    byte[] marked(byte[] body, String rules, boolean allDay) {
        if (!(json.readTree(body) instanceof ObjectNode request) || !request.path("input").path(0).path("role").asString("").equals("system")) {
            return body;
        }
        JsonNode content = request.path("input").path(0).path("content");
        if (!(content.path(content.size() - 1) instanceof ObjectNode last)) {
            return body;
        }
        String text = last.path("text").asString("");
        if (text.length() > rules.length() && text.startsWith(rules)) {
            // What is different in every home follows in a part of its own. So the rules before it are known to the service from any other home.
            ObjectNode different = last.deepCopy();
            last.put("text", rules);
            different.put("text", text.substring(rules.length()));
            ((ArrayNode) content).add(different);
            mark(different);
        }
        mark(last);
        request.putObject("prompt_cache_options").put("mode", "explicit").put("ttl", allDay ? "12h" : "30m");
        // The SDK uses another key for every session, so the service would look for the instructions in the wrong place.
        request.put("prompt_cache_key", "instructions-" + Integer.toHexString(rules.hashCode()));
        return json.writeValueAsBytes(request);
    }

    private static void mark(ObjectNode part) {
        part.putObject("prompt_cache_breakpoint").put("mode", "explicit");
    }

    private static byte[] read(HttpRequest.BodyPublisher publisher) {
        CompletableFuture<byte[]> result = new CompletableFuture<>();
        publisher.subscribe(new Flow.Subscriber<>() {
            private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer part) {
                byte[] copy = new byte[part.remaining()];
                part.get(copy);
                bytes.writeBytes(copy);
            }

            @Override
            public void onError(Throwable error) {
                result.completeExceptionally(error);
            }

            @Override
            public void onComplete() {
                result.complete(bytes.toByteArray());
            }
        });
        return result.join();
    }
}
