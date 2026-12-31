package de.jeffrey_groneberg.kidsgptlive.telemetry;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.ContextKey;
import io.opentelemetry.context.Scope;

/**
 * One call to a service that costs money, as a part of the trace. It knows how long it took, what was used and what it cost. Only the calls
 * have costs, so whoever adds them up counts nothing twice.
 */
public final class PaidCall {
    private static final ContextKey<PaidCall> KEY = ContextKey.named("paid-call");
    /** Names from the conventions of OpenTelemetry for language models, so that other tools understand them. */
    private static final Map<String, String> CONVENTIONS = Map.of("input", "gen_ai.usage.input_tokens", "output", "gen_ai.usage.output_tokens",
            "cached", "gen_ai.usage.cache_read.input_tokens", "stored", "gen_ai.usage.cache_creation.input_tokens");

    private final Span span;
    private final Context context;
    /** The question for which it is done, or null. */
    private final TalkTrace.Turn turn;
    private final long start = System.nanoTime();
    private final Map<String, Double> used = new HashMap<>();
    private double cents;
    private boolean begun;
    private boolean over;

    private PaidCall(Telemetry telemetry, String step, String service, boolean isModel, boolean forTheWholeTalk) {
        TalkTrace.Turn now = TalkTrace.turnNow();
        boolean forTheTalk = now != null && forTheWholeTalk;
        Context parent = forTheTalk ? now.wholeTalk() : Context.current();
        // Azure Monitor draws a node of its own for every "peer.service" on the map of the application.
        SpanBuilder builder = telemetry.span(step, parent).setSpanKind(SpanKind.CLIENT).setAttribute("peer.service", service);
        if (isModel) {
            builder.setAttribute("gen_ai.operation.name", "chat").setAttribute("gen_ai.provider.name", "azure.ai.openai").setAttribute("gen_ai.request.model", service);
        }
        if (forTheTalk) {
            now.markTheTalk(builder);
        } else if (now != null) {
            now.mark(builder);
        }
        this.turn = forTheTalk ? null : now;
        this.span = builder.startSpan();
        this.context = parent.with(span).with(KEY, this);
        if (turn != null) {
            turn.callBegins();
        }
    }

    /** Begins a call to a model that ends somewhere else. Whoever begins it has to call {@link #end}. */
    public static PaidCall begin(Telemetry telemetry, String step, String model) {
        return new PaidCall(telemetry, step, model, true, false);
    }

    /** The same for a model that is needed as long as the talk goes on, and not for a single question. */
    public static PaidCall beginForTheWholeTalk(Telemetry telemetry, String step, String model) {
        return new PaidCall(telemetry, step, model, true, true);
    }

    /** A call to a service from its beginning to its end. */
    public static <T> T of(Telemetry telemetry, String step, String service, Supplier<T> work) {
        return new PaidCall(telemetry, step, service, false, false).fromBeginningToEnd(work);
    }

    /** A call to a model from its beginning to its end. */
    public static <T> T ofModel(Telemetry telemetry, String step, String model, Supplier<T> work) {
        return begin(telemetry, step, model).fromBeginningToEnd(work);
    }

    private <T> T fromBeginningToEnd(Supplier<T> work) {
        try (Scope scope = context.makeCurrent()) {
            return work.get();
        } catch (RuntimeException | Error problem) {
            failed(problem);
            throw problem;
        } finally {
            end();
        }
    }

    /** Does something as a part of this call, no matter on which thread. */
    public void within(Runnable work) {
        context.wrap(work).run();
    }

    /** The first piece of the answer is there. */
    public synchronized void begins() {
        if (!begun) {
            begun = true;
            span.setAttribute("assist.first_piece_ms", (System.nanoTime() - start) / 1_000_000);
        }
    }

    /** Only the kind of problem. Its message could contain what somebody has said. */
    public void failed(Throwable problem) {
        // Azure Monitor leaves out the usual name "error.type".
        span.setStatus(StatusCode.ERROR).setAttribute("assist.error", problem.getClass().getSimpleName());
    }

    public synchronized void end() {
        if (!over) {
            over = true;
            span.end();
            if (turn != null) {
                turn.callEnds();
            }
        }
    }

    /**
     * Something was paid. It is added to the call for which this thread works.
     *
     * @param usage how much of what was used, for example {"input": 1200, "output": 30}
     */
    public static void paid(double cents, Map<String, Double> usage) {
        PaidCall call = Context.current().get(KEY);
        if (call != null) {
            call.add(cents, usage);
        }
    }

    private synchronized void add(double more, Map<String, Double> usage) {
        cents += more;
        span.setAttribute("assist.cost_cents", cents);
        // An agent asks its model several times in one call.
        usage.forEach((kind, amount) -> used.merge(kind, amount, Double::sum));
        used.forEach((kind, amount) -> {
            String known = CONVENTIONS.get(kind);
            if (known == null) {
                span.setAttribute("assist.usage." + kind, amount);
            } else {
                span.setAttribute(known, amount.longValue());
            }
        });
    }
}
