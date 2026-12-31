package de.jeffrey_groneberg.kidsgptlive.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.testing.junit5.OpenTelemetryExtension;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class TalkTraceTest {
    private static final AttributeKey<Double> COST = AttributeKey.doubleKey("assist.cost_cents");
    private static final AttributeKey<Long> QUESTION = AttributeKey.longKey("assist.question");

    @RegisterExtension
    static final OpenTelemetryExtension OTEL = OpenTelemetryExtension.create();

    private final Telemetry telemetry = new Telemetry(OTEL.getOpenTelemetry());
    private final TalkTrace talk = new TalkTrace(telemetry, "5e1f-talk", false);

    private void pays(String step, double cents) {
        PaidCall.of(telemetry, step, "a service", () -> {
            PaidCall.paid(cents, Map.of("pieces", 1.0));
            return null;
        });
    }

    private static List<SpanData> named(String name) {
        return OTEL.getSpans().stream().filter(span -> span.getName().equals(name)).toList();
    }

    @Test
    void aTalkIsOneTraceAlsoOnOtherThreads() {
        PaidCall[] voice = new PaidCall[1];
        talk.within(() -> voice[0] = PaidCall.beginForTheWholeTalk(telemetry, "voice", "gpt-live-1.2"));
        talk.personSpeaks();
        try (ExecutorService helpers = Telemetry.threads()) {
            talk.within(() -> CompletableFuture.runAsync(() -> pays("scene", 2), helpers).join());
        }
        voice[0].within(() -> PaidCall.paid(4.5, Map.of("seconds", 60.0)));
        voice[0].end();
        talk.closes();
        talk.end(false);

        SpanData session = named("session").getFirst(), question = named("question").getFirst();
        assertThat(OTEL.getSpans()).extracting(SpanData::getName).containsExactlyInAnyOrder("session", "voice", "greeting", "question", "scene", "closing");
        assertThat(OTEL.getSpans()).allSatisfy(span -> {
            assertThat(span.getTraceId()).isEqualTo(session.getTraceId());
            assertThat(span.getAttributes().get(AttributeKey.stringKey("session.id"))).isEqualTo("5e1f-talk");
        });
        assertThat(question.getParentSpanId()).isEqualTo(session.getSpanId());
        assertThat(named("scene").getFirst()).returns(question.getSpanId(), SpanData::getParentSpanId)
                .satisfies(scene -> assertThat(scene.getAttributes().get(QUESTION)).isEqualTo(1));
        assertThat(named("voice").getFirst()).as("nobody can say for which question it was paid").returns(session.getSpanId(), SpanData::getParentSpanId)
                .satisfies(paid -> assertThat(paid.getAttributes().get(QUESTION)).isNull());
        assertThat(OTEL.getSpans()).extracting(span -> span.getAttributes().get(COST)).as("only calls have costs, so that nothing is counted twice")
                .filteredOn(cost -> cost != null).containsExactlyInAnyOrder(2.0, 4.5);
    }

    @Test
    void anAgentThatAsksItsModelSeveralTimesPaysForAllOfIt() {
        PaidCall agent = PaidCall.begin(telemetry, "agent", "a model");
        agent.within(() -> PaidCall.paid(0.1, Map.of("input", 1000.0, "output", 20.0)));
        agent.within(() -> PaidCall.paid(0.2, Map.of("input", 1500.0, "output", 30.0)));
        agent.end();

        SpanData span = named("agent").getFirst();
        assertThat(span.getAttributes().get(COST)).isCloseTo(0.3, within(1e-9));
        assertThat(span.getAttributes().get(AttributeKey.longKey("gen_ai.usage.input_tokens"))).isEqualTo(2500);
        assertThat(span.getAttributes().get(AttributeKey.longKey("gen_ai.usage.output_tokens"))).isEqualTo(50);
    }

    @Test
    void aToolIsAPartOfTheCallThatHasUsedIt() {
        talk.personSpeaks();
        talk.within(() -> {
            PaidCall agent = PaidCall.begin(telemetry, "agent", "a model");
            agent.within(() -> telemetry.tool("paint", () -> {
                pays("painted pictures", 1.5);
                return "done";
            }));
            agent.end();
        });

        SpanData tool = named("tool paint").getFirst();
        assertThat(tool.getParentSpanId()).isEqualTo(named("agent").getFirst().getSpanId());
        assertThat(named("painted pictures").getFirst().getParentSpanId()).isEqualTo(tool.getSpanId());
        assertThat(tool.getAttributes().get(QUESTION)).isEqualTo(1);
        assertThat(named("agent").getFirst().getAttributes().get(COST)).as("what the tool costs is not counted twice").isNull();
    }

    @Test
    void onlyAfterAnAnswerBeginsANewQuestion() {
        talk.personSpeaks();
        talk.personSpeaks();
        talk.answerIsHeard(Duration.ofMillis(1400));
        talk.answerIsHeard(Duration.ofMillis(9000));
        talk.displayReports("first_sound", Duration.ofMillis(1550));
        talk.personSpeaks();
        talk.closes();
        talk.end(true);

        assertThat(named("question")).hasSize(2);
        assertThat(named("question").getFirst().getAttributes().get(AttributeKey.longKey("assist.answer.wait_ms"))).as("until its first sound").isEqualTo(1400);
        assertThat(named("question").getFirst().getAttributes().get(AttributeKey.longKey("assist.display.first_sound_ms"))).isEqualTo(1550);
        assertThat(named("session").getFirst().getAttributes().get(AttributeKey.longKey("assist.questions"))).isEqualTo(2);
        assertThat(named("session").getFirst().getAttributes().get(AttributeKey.booleanKey("assist.ended_by_limit"))).isTrue();
        assertThat(named("closing").getFirst().getAttributes().get(QUESTION)).as("its costs do not belong to the last question").isEqualTo(3);
    }

    @Test
    void aQuestionIsOnlyOverWhenItsLastCallIs() {
        talk.personSpeaks();
        PaidCall[] slow = new PaidCall[1];
        talk.within(() -> slow[0] = PaidCall.begin(telemetry, "scene", "a model"));
        talk.closes();
        assertThat(named("question")).isEmpty();

        slow[0].end();
        slow[0].end();
        assertThat(named("question")).hasSize(1);
    }

    /** The most important rule: what a child has said never leaves the app this way. */
    @Test
    void nothingThatSomebodyHasSaidCanBeSent() {
        assertThatThrownBy(() -> talk.event("x", Map.of("words", "Mein Geheimnis"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TalkTrace(telemetry, "Mein Geheimnis", false)).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> talk.within(() -> PaidCall.of(telemetry, "checks", "a service", () -> {
            throw new IllegalStateException("Not readable: Mein Geheimnis");
        }))).hasMessageContaining("Geheimnis");
        talk.closes();
        talk.end(false);

        assertThat(OTEL.getSpans().toString()).contains("IllegalStateException").doesNotContain("Geheimnis");
    }
}
