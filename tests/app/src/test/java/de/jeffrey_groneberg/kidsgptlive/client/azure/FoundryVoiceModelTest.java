package de.jeffrey_groneberg.kidsgptlive.client.azure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.io.IOException;
import java.net.http.WebSocket;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.client.Expenses;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.model.Purpose;
import de.jeffrey_groneberg.kidsgptlive.service.port.ExpenseBook;
import de.jeffrey_groneberg.kidsgptlive.service.port.VoiceModel;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/** What the app understands of the events that GPT-Live sends. */
class FoundryVoiceModelTest {
    private final ExpenseBook book = mock(ExpenseBook.class);
    private final VoiceModel.Listener talk = mock(VoiceModel.Listener.class);
    private final WebSocket socket = mock(WebSocket.class);
    private final WebSocket.Listener receiver;

    FoundryVoiceModelTest() {
        AssistProperties properties = new AssistProperties(new AssistProperties.Azure("a-resource", "gpt-live-1.2", "", "", "", "", "marin", ""), null,
                Map.of("gpt-live-1.2", new AssistProperties.Price(0, 0, 0, 0, 0, 0.1)));
        receiver = new FoundryVoiceModel(mock(AzureLogin.class), JsonMapper.shared(), properties, new Expenses(properties, book),
                new Telemetry(OpenTelemetry.noop())).new Receiver(talk);
    }

    private void arrives(String event) {
        receiver.onText(socket, event, true);
    }

    @Test
    void soundAndWordsReachTheTalk() {
        arrives("{\"type\":\"session.started\"}");
        arrives("{\"type\":\"session.output_transcript.delta\",\"delta\":\" Hallo\",\"start_ms\":120,\"end_ms\":480}");
        arrives("{\"type\":\"session.output_audio.delta\",\"delta\":\"AQID\"}");
        arrives("{\"type\":\"session.input_transcript.delta\",\"delta\":\"Wie geht\"}");
        arrives("{\"type\":\"session.delegation.created\",\"delegation\":{\"id\":\"d-1\"}}");
        arrives("{\"type\":\"session.something_new\"}");

        verify(talk).onReady();
        verify(talk).onSpoken(" Hallo", 120, 480);
        verify(talk).onSound(new byte[] {1, 2, 3});
        verify(talk).onHeard("Wie geht");
        verify(talk).onRequest("d-1");
        verifyNoMoreInteractions(talk);
    }

    @Test
    void aBlankIsNotTheBeginningOfAnAnswer() {
        arrives("{\"type\":\"session.output_transcript.delta\",\"delta\":\" \",\"start_ms\":100,\"end_ms\":200}");
        arrives("{\"type\":\"session.output_transcript.delta\",\"delta\":\"\\n\",\"start_ms\":100,\"end_ms\":200}");
        verify(talk, never()).onSpoken(any(), anyLong(), anyLong());

        arrives("{\"type\":\"session.output_transcript.delta\",\"delta\":\"Pinguine\",\"start_ms\":4900,\"end_ms\":5100}");
        arrives("{\"type\":\"session.output_transcript.delta\",\"delta\":\" sind\",\"start_ms\":5100,\"end_ms\":5300}");

        verify(talk).onSpoken(" Pinguine", 4900, 5100);
        verify(talk).onSpoken(" sind", 5100, 5300);
    }

    @Test
    void anEventCanArriveInPieces() {
        receiver.onText(socket, "{\"type\":\"session.input_transcript.delta\",", false);
        receiver.onText(socket, "\"delta\":\"Hallo\"}", true);

        verify(talk).onHeard("Hallo");
    }

    @Test
    void whatTheModelCouldNotUnderstandWasNotSaid() {
        arrives("{\"type\":\"session.input_transcript.delta\",\"delta\":\"[unintelligible]\"}");

        verify(talk, never()).onHeard(any());
    }

    @Test
    void everySecondIsPaidExactlyOnce() {
        arrives("{\"type\":\"session.usage.updated\",\"usage\":{\"seconds\":60}}");
        arrives("{\"type\":\"session.usage.updated\",\"usage\":{\"seconds\":120}}");
        arrives("{\"type\":\"session.closed\",\"reason\":\"client\",\"usage\":{\"seconds\":130}}");

        ArgumentCaptor<Double> cents = ArgumentCaptor.captor();
        verify(book, times(3)).spent(eq(Purpose.TALKING), cents.capture());
        assertThat(cents.getAllValues().stream().mapToDouble(Double::doubleValue).sum()).isCloseTo(13, within(1e-9));
        verify(talk).onClosed("client");
    }

    @Test
    void aBlockedAnswerIsToldAndAnyOtherErrorDoesNotStopTheTalk() {
        arrives("{\"type\":\"error\",\"error\":{\"code\":\"content_filter\"}}");
        arrives("{\"type\":\"error\",\"error\":{\"code\":\"invalid_value\",\"message\":\"x\"}}");

        verify(talk).onBlocked();
        verifyNoMoreInteractions(talk);
    }

    @Test
    void aLostConnectionEndsTheConversation() {
        receiver.onError(socket, new IOException("reset"));

        verify(talk).onClosed("reset");
    }
}
