package de.jeffrey_groneberg.kidsgptlive.rest;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import de.jeffrey_groneberg.kidsgptlive.dto.DisplayMessage;
import de.jeffrey_groneberg.kidsgptlive.dto.ScreenEvent;
import de.jeffrey_groneberg.kidsgptlive.model.Link;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalk;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import tools.jackson.databind.json.JsonMapper;

/**
 * Connects a display with its talk. Binary messages are sound in both directions, text messages are
 * {@link ScreenEvent}s. The display ends the talk by closing the connection.
 */
@Component
class TalkSocket extends AbstractWebSocketHandler {
    static final String VISITOR = "visitor";

    private static final Logger log = LoggerFactory.getLogger(TalkSocket.class);
    private static final int LONGEST_SEND_TIME = 5_000;
    /** About 20 seconds of sound. A display that lags further behind is disconnected. */
    private static final int LARGEST_BACKLOG = 1_000_000;

    private final LiveTalkService talks;
    private final JsonMapper json;
    private final Map<String, LiveTalk> running = new ConcurrentHashMap<>();

    TalkSocket(LiveTalkService talks, JsonMapper json) {
        this.talks = talks;
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        talks.begin((LiveTalkService.Visitor) session.getAttributes().get(VISITOR), new SocketScreen(session))
                .ifPresent(talk -> running.put(session.getId(), talk));
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        LiveTalk talk = running.get(session.getId());
        if (talk != null) {
            byte[] sound = new byte[message.getPayloadLength()];
            message.getPayload().get(sound);
            talk.hear(sound);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        switch (json.readValue(message.getPayload(), DisplayMessage.class)) {
            case DisplayMessage.Hush hush -> {
                LiveTalk talk = running.get(session.getId());
                if (talk != null) {
                    talk.hush();
                }
            }
            case DisplayMessage.Moment moment -> {
                LiveTalk talk = running.get(session.getId());
                // Whatever took longer than half a minute was no answer.
                if (talk != null && moment.after() > 0 && moment.after() < 30_000) {
                    talk.displayNoticed(moment.what(), Duration.ofMillis(moment.after()));
                }
            }
            // This helps to find problems on weak displays.
            case DisplayMessage.Report report -> {
                log.info("The display had {} holes in the voice, a cushion of {} ms, {} frames per second at quality {}",
                        report.holes(), report.cushion(), report.framesPerSecond(), report.quality());
                LiveTalk talk = running.get(session.getId());
                if (talk != null) {
                    talk.displayReports(report.holes(), report.cushion(), report.framesPerSecond(), report.quality());
                }
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        LiveTalk talk = running.remove(session.getId());
        if (talk != null) {
            talk.end();
        }
    }

    private final class SocketScreen implements TalkScreen {
        /** Several threads may send at the same time. The decorator puts their messages in order. */
        private final WebSocketSession session;

        private SocketScreen(WebSocketSession session) {
            this.session = new ConcurrentWebSocketSessionDecorator(session, LONGEST_SEND_TIME, LARGEST_BACKLOG);
        }

        @Override
        public void ready(String talkId, String photoToken) {
            send(new ScreenEvent.Ready(talkId, photoToken));
        }

        @Override
        public void play(byte[] sound) {
            send(new BinaryMessage(sound));
        }

        @Override
        public void silence() {
            send(new ScreenEvent.Silence());
        }

        @Override
        public void words(Speaker speaker, String text, boolean finished) {
            send(new ScreenEvent.Words(speaker, text, finished));
        }

        @Override
        public void clear() {
            send(new ScreenEvent.Clear());
        }

        @Override
        public void begin(Activity activity, String about) {
            send(new ScreenEvent.Begin(activity.name(), about, activity.seconds()));
        }

        @Override
        public void finish(Activity activity) {
            send(new ScreenEvent.Finish(activity.name()));
        }

        @Override
        public void picture(String pictureId, String title) {
            send(new ScreenEvent.Picture(pictureId, title));
        }

        @Override
        public void photo(String photoId, String shows, Link link) {
            send(new ScreenEvent.Photo(photoId, shows, link));
        }

        @Override
        public void link(Link link) {
            send(new ScreenEvent.Page(link));
        }

        @Override
        public void imagine() {
            send(new ScreenEvent.Imagine());
        }

        @Override
        public void beginScene() {
            send(new ScreenEvent.BeginScene());
        }

        @Override
        public void scene(SceneElement element) {
            send(new ScreenEvent.Scene(element));
        }

        @Override
        public void sceneStays() {
            send(new ScreenEvent.SceneStays());
        }

        @Override
        public void sceneComplete() {
            send(new ScreenEvent.SceneComplete());
        }

        @Override
        public void notice(String text) {
            send(new ScreenEvent.Notice(text));
        }

        @Override
        public void mood(Mood mood) {
            send(new ScreenEvent.Mood(mood.name()));
        }

        @Override
        public void ended(String problem) {
            send(new ScreenEvent.Ended(problem, false));
        }

        @Override
        public void usedUp(String text) {
            send(new ScreenEvent.Ended(text, true));
        }

        private void send(ScreenEvent event) {
            // Written as ScreenEvent, so that the field "type" is included.
            send(new TextMessage(json.writerFor(ScreenEvent.class).writeValueAsString(event)));
        }

        private void send(WebSocketMessage<?> message) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(message);
                }
            } catch (IOException | IllegalStateException e) {
                log.debug("The display is gone: {}", e.getMessage());
            }
        }
    }
}
