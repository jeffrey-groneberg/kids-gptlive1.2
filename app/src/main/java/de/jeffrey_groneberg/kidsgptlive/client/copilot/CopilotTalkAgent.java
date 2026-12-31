package de.jeffrey_groneberg.kidsgptlive.client.copilot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import com.microsoft.copilot.CopilotSession;
import com.microsoft.copilot.generated.AssistantMessageEvent;
import com.microsoft.copilot.rpc.MessageOptions;
import com.microsoft.copilot.rpc.ToolDefinition;
import com.microsoft.copilot.rpc.ToolInvocation;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.service.port.JsonSchema;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TalkActions;
import de.jeffrey_groneberg.kidsgptlive.service.port.TalkAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The agent of a talk, run by the Microsoft Copilot SDK. Together with the model, the SDK decides which tools are
 * needed, calls them, gives the results back and remembers the talk. This class only describes the tools.
 */
@Component
class CopilotTalkAgent implements TalkAgent {
    private static final Logger log = LoggerFactory.getLogger(CopilotTalkAgent.class);
    private static final long LONGEST_ANSWER = 90_000;

    private final CopilotRuntime runtime;
    private final Executor toolThreads = Executors.newVirtualThreadPerTaskExecutor();

    CopilotTalkAgent(CopilotRuntime runtime) {
        this.runtime = runtime;
    }

    @Override
    public Helper start(String instructions, TalkActions actions, boolean maySearch, Language language) {
        // The tools have to be there before the session.
        AtomicReference<CopilotSession> opened = new AtomicReference<>();
        List<ToolDefinition> tools = new ArrayList<>();
        tools.add(tool(opened, "paint",
                "Paints a picture that is kept in the gallery. It takes about 15 seconds and runs in the background. "
                        + "To change a picture, call it again with the complete new description.",
                JsonSchema.object(
                        "title", JsonSchema.text(language.english() + " title, at most five words"),
                        "description", JsonSchema.text("Exact English description: subject, action, surroundings, "
                                + "light, style, and every wish from the talk"),
                        "replaces", JsonSchema.flag("true if the person corrects or changes the picture that is being "
                                + "painted right now. false for a new picture or one more picture.")),
                call -> actions.paint(text(call, "title"), text(call, "description"),
                        Boolean.parseBoolean(text(call, "replaces")))));
        if (maySearch) {
            tools.add(tool(opened, "search_web",
                    "Looks up current or rare knowledge on the web, such as news, sports results, weather or new films.",
                    JsonSchema.object("question",
                            JsonSchema.text("Short " + language.english() + " question without names or personal details")),
                    call -> actions.searchWeb(text(call, "question"))));
            tools.add(tool(opened, "show_photo",
                    "Finds a REAL photo and shows it on the screen, with a link to its page. Only when the person explicitly asks for a photo, a "
                            + "real picture or a picture search.",
                    JsonSchema.object(
                            "topic", JsonSchema.text("The " + language.english() + " noun under which an encyclopedia for children has it"),
                            "wish", JsonSchema.text("Short " + language.english() + " description of everything that should be seen, for example that the animal is a baby")),
                    call -> actions.showPhoto(text(call, "topic"), text(call, "wish"))));
        }
        CopilotSession session = runtime.prepare("agent", instructions, tools, "low");
        opened.set(session);
        return new CopilotHelper(session);
    }

    private ToolDefinition tool(AtomicReference<CopilotSession> session, String name, String description, Map<String, Object> schema,
                                Function<ToolInvocation, String> action) {
        // "SkipPermission": nobody has to confirm the call. The tools check for themselves what is allowed.
        return ToolDefinition.createSkipPermission(name, description, schema, call ->
                CompletableFuture.supplyAsync(() -> {
                    log.info("The agent uses {}", name);
                    try {
                        return runtime.useTool(session.get(), name, () -> action.apply(call));
                    } catch (RuntimeException e) {
                        // The model reads this and can correct itself.
                        log.warn("The tool {} failed: {}", name, e.getMessage());
                        return "That did not work: " + e.getMessage();
                    }
                }, toolThreads));
    }

    private static String text(ToolInvocation call, String name) {
        return String.valueOf(call.getArguments().getOrDefault(name, ""));
    }

    private final class CopilotHelper implements Helper {
        private final CopilotSession session;

        private CopilotHelper(CopilotSession session) {
            this.session = session;
        }

        @Override
        public String fulfil(String request) {
            runtime.nextRequest(session, "agent");
            AssistantMessageEvent answer;
            try {
                answer = CopilotRuntime.result(session.sendAndWait(new MessageOptions().setPrompt(request), LONGEST_ANSWER));
            } finally {
                runtime.requestIsOver(session);
            }
            if (answer == null || answer.getData().content() == null || answer.getData().content().isBlank()) {
                throw new ModelException("The agent gave no answer", false);
            }
            return answer.getData().content();
        }

        @Override
        public void stop() {
            session.abort();
        }

        @Override
        public void close() {
            runtime.discard(session);
        }
    }
}
