package de.jeffrey_groneberg.kidsgptlive.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import de.jeffrey_groneberg.kidsgptlive.model.DisplayMoment;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalk;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The connection between a page and its talk, over a real WebSocket. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DirtiesContext
class TalkSocketTest {
    private static final int SOON = 3000;

    @TempDir
    static Path data;

    @LocalServerPort
    private int port;
    @MockitoBean
    private LiveTalkService talks;

    private final BlockingQueue<Object> arrived = new LinkedBlockingQueue<>();

    @DynamicPropertySource
    static void folder(DynamicPropertyRegistry registry) {
        registry.add("ASSIST_DATA_DIR", data::toString);
    }

    private WebSocket open(String query, String origin) {
        return HttpClient.newHttpClient().newWebSocketBuilder().header("Origin", origin).header("Accept-Language", "en-US,en;q=0.9")
                .buildAsync(URI.create("ws://localhost:" + port + "/api/talk?" + query), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket socket, CharSequence text, boolean last) {
                        arrived.add(text.toString());
                        socket.request(1);
                        return null;
                    }

                    @Override
                    public CompletionStage<?> onBinary(WebSocket socket, ByteBuffer sound, boolean last) {
                        arrived.add(sound.get());
                        socket.request(1);
                        return null;
                    }
                }).join();
    }

    private String ourPage() {
        return "http://localhost:" + port;
    }

    @Test
    void soundAndMessagesGoBothWays() throws InterruptedException {
        LiveTalk talk = mock(LiveTalk.class);
        when(talks.begin(any(), any())).thenReturn(Optional.of(talk));

        WebSocket page = open("profile=" + Profile.EVERYBODY + "&width=1&height=1.3&zone=America/Los_Angeles", ourPage());

        ArgumentCaptor<TalkScreen> screen = ArgumentCaptor.captor();
        verify(talks, timeout(SOON)).begin(eq(new LiveTalkService.Visitor(Profile.EVERYBODY, null, new StageSize(1, 1.3), Language.EN,
                ZoneId.of("America/Los_Angeles"))), screen.capture());
        page.sendBinary(ByteBuffer.wrap(new byte[] {1, 2}), true).join();
        page.sendText("{\"type\":\"hush\"}", true).join();
        page.sendText("{\"type\":\"moment\",\"what\":\"FIRST_SOUND\",\"after\":1200}", true).join();
        page.sendText("{\"type\":\"report\",\"holes\":1,\"cushion\":240,\"framesPerSecond\":60,\"quality\":4}", true).join();
        verify(talk, timeout(SOON)).hear(new byte[] {1, 2});
        verify(talk, timeout(SOON)).hush();
        verify(talk, timeout(SOON)).displayNoticed(DisplayMoment.FIRST_SOUND, Duration.ofMillis(1200));
        verify(talk, timeout(SOON)).displayReports(1, 240, 60, 4);

        screen.getValue().words(Speaker.PERSON, "Hallo", false);
        screen.getValue().play(new byte[] {3, 4});
        assertThat(arrived.poll(SOON, TimeUnit.MILLISECONDS)).asString().contains("\"type\":\"words\"", "\"speaker\":\"PERSON\"", "\"text\":\"Hallo\"", "\"finished\":false");
        assertThat(arrived.poll(SOON, TimeUnit.MILLISECONDS)).isEqualTo((byte) 3);

        page.sendClose(WebSocket.NORMAL_CLOSURE, "").join();
        verify(talk, timeout(SOON)).end();
    }

    @Test
    void neitherOtherWebsitesNorUnknownPeopleCanBeginATalk() {
        assertThatThrownBy(() -> open("profile=" + Profile.EVERYBODY, "https://example.com"))
                .cause().isInstanceOfSatisfying(WebSocketHandshakeException.class, refused -> assertThat(refused.getResponse().statusCode()).isEqualTo(403));
        assertThatThrownBy(() -> open("profile=nobody", ourPage()))
                .cause().isInstanceOfSatisfying(WebSocketHandshakeException.class, refused -> assertThat(refused.getResponse().statusCode()).isEqualTo(404));
    }
}
