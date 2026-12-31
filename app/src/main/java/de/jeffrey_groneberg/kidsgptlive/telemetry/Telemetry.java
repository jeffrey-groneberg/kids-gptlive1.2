package de.jeffrey_groneberg.kidsgptlive.telemetry;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import org.springframework.stereotype.Component;

/**
 * Shows with OpenTelemetry what happens in a talk, how long it takes and what it costs. One talk is one trace, see {@link TalkTrace}, and
 * every call to a paid service is a part of it, see {@link PaidCall}.
 *
 * <p><b>Nothing that somebody has said ever gets in here.</b> That is why nothing in this package takes a free text: there are only numbers,
 * names of models and words from our own code. The ordinary log can contain words, so it is not exported.
 */
@Component
public class Telemetry {
    private final Tracer tracer;

    public Telemetry(OpenTelemetry openTelemetry) {
        this.tracer = openTelemetry.getTracer("de.jeffrey_groneberg.kidsgptlive");
    }

    /** Threads that work for the same question as the one that has given them the work. */
    public static ExecutorService threads() {
        return Context.taskWrapping(Executors.newVirtualThreadPerTaskExecutor());
    }

    /** What an agent does with one of its tools. It is a part of the call for which this thread works. */
    public <T> T tool(String name, Supplier<T> work) {
        SpanBuilder builder = span("tool " + name, Context.current()).setAttribute("gen_ai.operation.name", "execute_tool").setAttribute("gen_ai.tool.name", name);
        TalkTrace.Turn turn = TalkTrace.turnNow();
        if (turn != null) {
            turn.mark(builder);
        }
        Span span = builder.startSpan();
        try (Scope scope = span.makeCurrent()) {
            return work.get();
        } finally {
            span.end();
        }
    }

    SpanBuilder span(String name, Context parent) {
        return tracer.spanBuilder(name).setParent(parent);
    }
}
