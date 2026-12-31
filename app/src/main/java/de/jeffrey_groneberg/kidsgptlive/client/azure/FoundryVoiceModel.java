package de.jeffrey_groneberg.kidsgptlive.client.azure;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import de.jeffrey_groneberg.kidsgptlive.client.Expenses;
import de.jeffrey_groneberg.kidsgptlive.client.KnowingServer;
import de.jeffrey_groneberg.kidsgptlive.client.SpokenWords;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.VoiceModel;
import de.jeffrey_groneberg.kidsgptlive.telemetry.PaidCall;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GPT-Live-1.2 over a WebSocket. All events are described in the
 * <a href="https://learn.microsoft.com/azure/foundry/openai/gpt-live-reference">GPT-Live reference</a>.
 *
 * <p>We use a WebSocket and not WebRTC, because then the voice passes through this server and can be checked before
 * anyone hears it.
 */
@Component
class FoundryVoiceModel implements VoiceModel {
    private static final Logger log = LoggerFactory.getLogger(FoundryVoiceModel.class);
    /** The service accepts up to 500 tokens per message, which is about 1500 letters. */
    private static final int LONGEST_TEXT = 1500;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(JsonHttp.CONNECT_TIMEOUT).build();
    private final AzureLogin login;
    private final JsonMapper json;
    private final AssistProperties.Azure properties;
    private final Expenses expenses;
    private final Telemetry telemetry;

    FoundryVoiceModel(AzureLogin login, JsonMapper json, AssistProperties properties, Expenses expenses, Telemetry telemetry) {
        this.telemetry = telemetry;
        this.expenses = expenses;
        this.login = login;
        this.json = json;
        this.properties = properties.azure();
    }

    @Override
    public Conversation open(Instructions instructions, Listener listener) {
        URI address = URI.create(properties.openAiEndpoint().replaceFirst("^http", "ws") + "/openai/v1/live/sessions");
        String authorization = login.bearer();
        Receiver receiver = new Receiver(listener);
        try {
            LiveConversation conversation = new LiveConversation(untilKnown(() -> http.newWebSocketBuilder()
                    .header("Authorization", authorization)
                    .connectTimeout(JsonHttp.CONNECT_TIMEOUT)
                    .buildAsync(address, receiver)
                    .join()));
            conversation.send(Map.of("type", "session.start", "session", Map.of(
                    "model", properties.liveDeployment(),
                    "instructions", instructions.all(),
                    "audio", Map.of("output", Map.of("voice", properties.voice())),
                    // "client": questions that need help come to us, and we decide what happens.
                    "delegation", Map.of("type", "client"))));
            return conversation;
        } catch (CompletionException e) {
            receiver.call.failed(e.getCause());
            receiver.call.end();
            String answer = e.getCause() instanceof WebSocketHandshakeException refused ? ": HTTP " + refused.getResponse().statusCode() : "";
            throw new ModelException("GPT-Live cannot be reached" + answer, e);
        }
    }

    /** The same as {@link KnowingServer}. Every attempt is a new connection anyway. */
    static WebSocket untilKnown(Supplier<WebSocket> connection) {
        for (int attempt = 1; ; attempt++) {
            try {
                return connection.get();
            } catch (CompletionException e) {
                boolean unknown = e.getCause() instanceof WebSocketHandshakeException refused && refused.getResponse().statusCode() == KnowingServer.NOT_FOUND;
                if (!unknown || attempt == KnowingServer.MOST_ATTEMPTS) {
                    throw e;
                }
            }
        }
    }

    private final class LiveConversation implements Conversation {
        private final WebSocket socket;
        /** A WebSocket can send only one message at a time. */
        private final ReentrantLock sending = new ReentrantLock();

        private LiveConversation(WebSocket socket) {
            this.socket = socket;
        }

        @Override
        public void hear(byte[] sound) {
            send(Map.of("type", "session.input_audio.append", "audio", Base64.getEncoder().encodeToString(sound)));
        }

        @Override
        public void say(String requestId, String text) {
            append("session.commentary.append", requestId, text);
        }

        @Override
        public void know(String text) {
            append("session.thinking.append", null, text);
        }

        @Override
        public void instruct(String text) {
            append("session.instructions.append", null, text);
        }

        @Override
        public void close() {
            send(Map.of("type", "session.close"));
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "");
        }

        private void append(String type, String requestId, String text) {
            Map<String, Object> event = new HashMap<>();
            event.put("type", type);
            // The service wants this field even when it is empty.
            event.put("delegation_id", requestId);
            event.put("content", text.length() > LONGEST_TEXT ? text.substring(0, LONGEST_TEXT) : text);
            send(event);
        }

        private void send(Map<String, Object> event) {
            sending.lock();
            try {
                if (!socket.isOutputClosed()) {
                    socket.sendText(json.writeValueAsString(event), true).join();
                }
            } catch (CompletionException e) {
                // The connection broke. The receiver reports that as well, so there is nothing more to do here.
                log.debug("Could not send {}", event.get("type"));
            } finally {
                sending.unlock();
            }
        }
    }

    /** Puts the received pieces of text together and translates the events. */
    final class Receiver implements WebSocket.Listener {
        private final Listener listener;
        private final StringBuilder message = new StringBuilder();
        private final SpokenWords spoken = new SpokenWords();
        private boolean blankBefore;
        /** The service always tells the sum since the beginning. */
        private double paidSeconds;
        private final PaidCall call = PaidCall.beginForTheWholeTalk(telemetry, "voice", properties.liveDeployment());

        Receiver(Listener listener) {
            this.listener = listener;
        }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence text, boolean last) {
            message.append(text);
            if (last) {
                JsonNode event = json.readTree(message.toString());
                message.setLength(0);
                translate(event, socket.isOutputClosed());
            }
            socket.request(1);
            return CompletableFuture.completedStage(null);
        }

        /** @param closing true if we have already said goodbye. What does not work any more then is no problem. */
        private void translate(JsonNode event, boolean closing) {
            switch (event.path("type").asString("")) {
                case "session.started" -> {
                    call.begins();
                    listener.onReady();
                }
                case "session.output_audio.delta" ->
                        listener.onSound(Base64.getDecoder().decode(event.path("delta").asString("")));
                case "session.output_transcript.delta" -> {
                    String words = event.path("delta").asString("");
                    if (words.isBlank()) {
                        // Often a blank comes first, and the words up to five seconds later. Until then nothing has been answered.
                        blankBefore = true;
                    } else {
                        listener.onSpoken(blankBefore && !Character.isWhitespace(words.charAt(0)) ? " " + words : words,
                                event.path("start_ms").asLong(), event.path("end_ms").asLong());
                        blankBefore = false;
                    }
                }
                case "session.input_transcript.delta" -> {
                    String words = spoken.in(event.path("delta").asString(""));
                    if (!words.isEmpty()) {
                        listener.onHeard(words);
                    }
                }
                case "session.delegation.created" ->
                        listener.onRequest(event.path("delegation").path("id").asString(""));
                case "session.usage.updated" -> pay(event);
                case "session.closed" -> {
                    pay(event);
                    isOver(event.path("reason").asString("closed"));
                }
                case "error" -> {
                    JsonNode error = event.path("error");
                    if ("content_filter".equals(error.path("code").asString(""))) {
                        listener.onBlocked();
                    } else if (!closing) {
                        log.warn("GPT-Live reports {}: {}", error.path("code").asString(""),
                                error.path("message").asString(""));
                    }
                }
                default -> {
                    // Confirmations.
                }
            }
        }

        private void pay(JsonNode event) {
            double seconds = event.path("usage").path("seconds").asDouble(paidSeconds);
            double more = seconds - paidSeconds;
            call.within(() -> expenses.pieces("voice", properties.liveDeployment(), more));
            paidSeconds = seconds;
        }

        private void isOver(String reason) {
            call.end();
            listener.onClosed(reason);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket socket, int status, String reason) {
            isOver("connection closed " + status);
            return null;
        }

        @Override
        public void onError(WebSocket socket, Throwable error) {
            isOver(String.valueOf(error.getMessage()));
        }
    }
}
