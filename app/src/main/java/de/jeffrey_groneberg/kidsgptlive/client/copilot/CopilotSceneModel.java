package de.jeffrey_groneberg.kidsgptlive.client.copilot;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.microsoft.copilot.AllowCopilotExperimental;
import com.microsoft.copilot.CopilotSession;
import com.microsoft.copilot.generated.AssistantMessageDeltaEvent;
import com.microsoft.copilot.generated.AssistantMessageEvent;
import com.microsoft.copilot.rpc.MessageOptions;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.SceneModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Lets a larger model invent scenes and passes its answer on while it is still being written.
 *
 * <p>When there is time, a better but slower model invents the scene. About one of ten requests has to wait much longer in the service
 * than the others. So when the first word is late, the faster model is asked as well, and the answer that begins first counts. It also
 * helps out when the better model gives no answer at all.
 */
@Component
@AllowCopilotExperimental
class CopilotSceneModel implements SceneModel {
    private static final Logger log = LoggerFactory.getLogger(CopilotSceneModel.class);
    private static final long LONGEST_ANSWER = 30_000;
    private static final long LATE = 2_400;
    private static final long LATE_FOR_THE_BETTER_MODEL = 4_500;
    private static final int LONGEST_LINE = 3000;

    private final CopilotRuntime runtime;
    private final String quick;
    private final String better;

    CopilotSceneModel(CopilotRuntime runtime, AssistProperties properties) {
        this.runtime = runtime;
        this.quick = properties.azure().sceneDeployment();
        this.better = properties.azure().firstSceneDeployment();
    }

    @Override
    public void invent(Instructions instructions, String request, Thinking thinking, Reader reader) {
        String deployment = thinking == Thinking.QUICK ? quick : better;
        long start = System.currentTimeMillis();
        AtomicReference<Attempt> winner = new AtomicReference<>();
        CompletableFuture<Void> begun = new CompletableFuture<>();
        Attempt first = new Attempt(winner, begun, instructions, deployment, reader);
        Attempt second = null;
        try {
            CompletableFuture<AssistantMessageEvent> firstAnswer = first.ask(request);
            CompletableFuture<AssistantMessageEvent> secondAnswer = null;
            CompletableFuture.anyOf(begun, firstAnswer).completeOnTimeout(null, deployment.equals(quick) ? LATE : LATE_FOR_THE_BETTER_MODEL, TimeUnit.MILLISECONDS)
                    .exceptionally(error -> null).join();
            boolean failed = firstAnswer.isCompletedExceptionally() && !deployment.equals(quick);
            if (winner.get() == null && (failed || !firstAnswer.isDone())) {
                log.info("{} {}, so {} is asked", deployment, failed ? "gives no answer" : "is slow", quick);
                second = new Attempt(winner, begun, instructions, quick, reader);
                secondAnswer = second.ask(request);
                CompletableFuture.anyOf(begun, CompletableFuture.allOf(firstAnswer, secondAnswer)).exceptionally(error -> null).join();
            }
            long firstWord = System.currentTimeMillis() - start;
            Attempt best = winner.get() != null ? winner.get() : failed ? second : first;
            try {
                CopilotRuntime.result(best == second ? secondAnswer : firstAnswer);
            } catch (ModelException e) {
                // We have stopped it ourselves, because nobody needs the rest.
                if (!best.isEnough()) {
                    throw e;
                }
            }
            if (winner.get() != null) {
                winner.get().finish();
                log.info("Scene ({}): first word after {} ms, complete after {} ms", best.deployment, firstWord, System.currentTimeMillis() - start);
                correct(winner.get(), reader.criticism());
            }
        } finally {
            first.close();
            if (second != null) {
                second.close();
            }
        }
    }

    /** What is already visible does not wait for it. So it is no problem if the correction fails. */
    private static void correct(Attempt attempt, Optional<String> criticism) {
        criticism.ifPresent(mistakes -> {
            long start = System.currentTimeMillis();
            attempt.beginAgain();
            try {
                CopilotRuntime.result(attempt.ask(mistakes));
                attempt.finish();
            } catch (ModelException e) {
                if (!attempt.isEnough()) {
                    log.info("The scene could not be corrected: {}", e.getMessage());
                }
            }
            log.info("Scene: corrected in {} ms", System.currentTimeMillis() - start);
        });
    }

    /** One of at most two requests. Its answer only counts if it begins first. */
    private final class Attempt {
        private final AtomicReference<Attempt> winner;
        private final CompletableFuture<Void> begun;
        private final Reader reader;
        private final String deployment;
        private final CopilotSession session;
        private final StringBuilder waiting = new StringBuilder();
        private boolean enough;
        /** Nobody needs the pieces that still arrive. */
        private boolean stopped;

        private Attempt(AtomicReference<Attempt> winner, CompletableFuture<Void> begun, Instructions instructions, String deployment,
                        Reader reader) {
            this.winner = winner;
            this.begun = begun;
            this.reader = reader;
            this.deployment = deployment;
            // "gpt-6-luna medium" is a deployment and how long it thinks. Without the second word it hardly thinks.
            String[] model = deployment.split(" ");
            this.session = runtime.open("scene", model[0], instructions.rules() + instructions.home(), List.of(), model.length > 1 ? model[1] : "low", true);
            runtime.keepInstructions(session, instructions.rules(), true);
            session.on(AssistantMessageDeltaEvent.class, event -> read(event.getData().deltaContent()));
        }

        private CompletableFuture<AssistantMessageEvent> ask(String request) {
            return session.sendAndWait(new MessageOptions().setPrompt(request), LONGEST_ANSWER);
        }

        private synchronized void read(String piece) {
            if (stopped) {
                return;
            }
            if (!winner.compareAndSet(null, this) && winner.get() != this) {
                stop();
                return;
            }
            begun.complete(null);
            waiting.append(piece);
            for (int end = waiting.indexOf("\n"); end >= 0 && !enough; end = waiting.indexOf("\n")) {
                enough = !reader.line(waiting.substring(0, end));
                waiting.delete(0, end + 1);
            }
            // Sometimes a model repeats itself without an end. That would cost a lot and help nobody.
            if (enough || waiting.length() > LONGEST_LINE) {
                enough = true;
                stop();
            }
        }

        private void stop() {
            stopped = true;
            session.abort();
        }

        private synchronized void beginAgain() {
            waiting.setLength(0);
            enough = false;
            stopped = false;
        }

        private synchronized boolean isEnough() {
            return enough;
        }

        /** The last line has no line break at its end. */
        private synchronized void finish() {
            if (!waiting.isEmpty() && !enough) {
                reader.line(waiting.toString());
            }
        }

        private void close() {
            synchronized (this) {
                stopped = true;
            }
            runtime.discard(session);
        }
    }
}
