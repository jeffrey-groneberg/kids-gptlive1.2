package de.jeffrey_groneberg.kidsgptlive.telemetry;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.ContextKey;

/**
 * Everything that belongs to one talk. In Azure Monitor it is a single transaction:
 *
 * <pre>
 *   session           from the first sound to the last one
 *   ├─ voice          GPT-Live. It is paid for every second, also when nobody speaks
 *   ├─ greeting
 *   ├─ question       from the first word of the person to the last call to which it has led
 *   │  ├─ checks
 *   │  ├─ agent
 *   │  └─ scene
 *   ├─ question
 *   └─ closing        the talk gets its title
 * </pre>
 *
 * <p>Many threads work for a question. Each of them runs {@link #within} it, and so every {@link PaidCall} finds its place by itself.
 */
public final class TalkTrace {
    /** Azure Monitor finds everything that belongs together with this one. */
    private static final AttributeKey<String> SESSION = AttributeKey.stringKey("session.id");
    private static final AttributeKey<Long> QUESTION = AttributeKey.longKey("assist.question");
    private static final ContextKey<Turn> KEY = ContextKey.named("turn");

    private final Telemetry telemetry;
    private final String id;
    private final Span session;
    private final Context context;
    private Turn turn;
    private int questions;
    private Instant over;

    public TalkTrace(Telemetry telemetry, String talkId, boolean continued) {
        if (!talkId.matches("[0-9a-zA-Z-]{1,64}")) {
            throw new IllegalArgumentException("Not an ID");
        }
        this.telemetry = telemetry;
        this.id = talkId;
        this.session = telemetry.span("session", Context.root()).setSpanKind(SpanKind.SERVER)
                .setAttribute(SESSION, id).setAttribute("assist.continued", continued).startSpan();
        this.context = Context.root().with(session);
        this.turn = new Turn("greeting", 0);
        // The greeting is no answer, but whoever speaks after it begins with something new.
        turn.answered = true;
    }

    /** The part of the talk for which this thread works, or null if it works for none. */
    static Turn turnNow() {
        return Context.current().get(KEY);
    }

    /** Does something for the question that is being talked about now. */
    public void within(Runnable work) {
        turn().context.wrap(work).run();
    }

    private synchronized Turn turn() {
        return turn;
    }

    /** Somebody has said something. After an answer this is a new question, and otherwise the last one goes on. */
    public synchronized void personSpeaks() {
        if (turn.answered) {
            turn.close();
            turn = new Turn("question", ++questions);
        }
    }

    /**
     * The first sound of the answer leaves the server.
     *
     * @param silence how long the person has been quiet since then
     */
    public synchronized void answerIsHeard(Duration silence) {
        if (!turn.answered) {
            turn.answered = true;
            turn.span.setAttribute("assist.answer.wait_ms", silence.toMillis());
        }
        turn.givesSign();
    }

    /** What the display has seen and heard. This is what really counts, because it contains the way through the network. */
    public synchronized void displayReports(String what, Duration time) {
        turn.span.setAttribute("assist.display." + what + "_ms", time.toMillis());
    }

    /** Something happened that is worth knowing by itself, for example that an answer was stopped. */
    public synchronized void event(String name, Map<String, Object> facts) {
        AttributesBuilder attributes = Attributes.builder().put(SESSION, id);
        facts.forEach((key, value) -> {
            switch (value) {
                case Integer number -> attributes.put("assist." + key, number.longValue());
                case Enum<?> word -> attributes.put("assist." + key, word.name().toLowerCase(Locale.ROOT));
                default -> throw new IllegalArgumentException("Only numbers and enums: " + key);
            }
        });
        turn.span.addEvent(name, attributes.build());
    }

    /** Nobody speaks any more. What follows, such as the title of the talk, belongs to the talk but to no question. */
    public synchronized void closes() {
        turn.close();
        turn = new Turn("closing", questions + 1);
        over = Instant.now();
    }

    public synchronized void end(boolean byLimit) {
        turn.close();
        session.setAttribute("assist.questions", questions).setAttribute("assist.ended_by_limit", byLimit).end(over == null ? Instant.now() : over);
    }

    /** One question with everything to which it leads. */
    final class Turn {
        private final Span span;
        private final Context context;
        private final int number;
        private boolean answered;
        private boolean closed;
        private int openCalls;
        private Instant lastSign = Instant.now();

        private Turn(String kind, int number) {
            this.number = number;
            SpanBuilder builder = telemetry.span(kind, TalkTrace.this.context)
                    // With these names the view "Agents" of Application Insights understands it as well.
                    .setAttribute("gen_ai.operation.name", "invoke_agent").setAttribute("gen_ai.agent.name", "kids-gptlive");
            mark(builder);
            this.span = builder.startSpan();
            this.context = TalkTrace.this.context.with(span).with(KEY, this);
        }

        void mark(SpanBuilder builder) {
            markTheTalk(builder);
            builder.setAttribute(QUESTION, number);
        }

        void markTheTalk(SpanBuilder builder) {
            builder.setAttribute(SESSION, id).setAttribute("gen_ai.conversation.id", id);
        }

        /** For what belongs to no single question. */
        Context wholeTalk() {
            return TalkTrace.this.context;
        }

        synchronized void callBegins() {
            openCalls++;
        }

        synchronized void callEnds() {
            openCalls--;
            givesSign();
            endIfPossible();
        }

        private synchronized void givesSign() {
            lastSign = Instant.now();
        }

        private synchronized void close() {
            closed = true;
            endIfPossible();
        }

        /** Calls can take longer than the talk about them. The question is only over when the last one is. */
        private void endIfPossible() {
            if (closed && openCalls == 0) {
                span.end(lastSign);
            }
        }
    }
}
