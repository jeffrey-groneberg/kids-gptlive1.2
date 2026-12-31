package de.jeffrey_groneberg.kidsgptlive.client.copilot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import com.microsoft.copilot.AllowCopilotExperimental;
import com.microsoft.copilot.CopilotClient;
import com.microsoft.copilot.CopilotSession;
import com.microsoft.copilot.SystemMessageMode;
import com.microsoft.copilot.generated.AssistantMessageDeltaEvent;
import com.microsoft.copilot.generated.AssistantUsageEvent;
import com.microsoft.copilot.rpc.CapiSessionOptions;
import com.microsoft.copilot.rpc.ClientGitHubOptions;
import com.microsoft.copilot.rpc.ClientModelOptions;
import com.microsoft.copilot.rpc.CopilotClientMode;
import com.microsoft.copilot.rpc.CopilotClientOptions;
import com.microsoft.copilot.rpc.CreateSessionOptions;
import com.microsoft.copilot.rpc.NamedProviderConfig;
import com.microsoft.copilot.rpc.RuntimeConnection;
import com.microsoft.copilot.rpc.SessionEventOptions;
import com.microsoft.copilot.rpc.SessionGitHubOptions;
import com.microsoft.copilot.rpc.SessionInferenceOptions;
import com.microsoft.copilot.rpc.SessionMcpOptions;
import com.microsoft.copilot.rpc.SessionToolOptions;
import com.microsoft.copilot.rpc.SystemMessageConfig;
import com.microsoft.copilot.rpc.ToolDefinition;
import de.jeffrey_groneberg.kidsgptlive.client.Expenses;
import de.jeffrey_groneberg.kidsgptlive.client.azure.AzureLogin;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.telemetry.PaidCall;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Starts the Microsoft Copilot SDK inside this program and opens agent sessions in it.
 *
 * <p>The mode {@link CopilotClientMode#EMPTY} switches off everything the SDK can do by itself, such as reading files
 * or running commands. An agent has only the tools that are passed to {@link #open}. The models are our own
 * deployments in Microsoft Foundry.
 */
@Component
@AllowCopilotExperimental
class CopilotRuntime {
    private static final Logger log = LoggerFactory.getLogger(CopilotRuntime.class);
    private static final String FOUNDRY = "foundry";
    private static final String GITHUB_TOOLS = "github-mcp-server";

    private final AzureLogin login;
    private final AssistProperties.Azure properties;
    private final CopilotClient client;
    private final InstructionCache cache;
    private final Expenses expenses;
    private final Telemetry telemetry;
    /** What each open session is doing at the moment. */
    private final Map<String, PaidCall> calls = new ConcurrentHashMap<>();

    CopilotRuntime(AzureLogin login, AssistProperties properties, JsonMapper json, Expenses expenses, Telemetry telemetry) throws IOException {
        this.telemetry = telemetry;
        this.expenses = expenses;
        this.login = login;
        this.properties = properties.azure();
        this.cache = new InstructionCache(json);
        // The SDK writes a protocol of every session. It is kept outside of our data and deleted after each talk.
        Path folder = Files.createTempDirectory("copilot-sessions");
        this.client = new CopilotClient(new CopilotClientOptions()
                .setMode(CopilotClientMode.EMPTY)
                // All models are ours, so nobody's GitHub account is needed. Otherwise the SDK would ask the GitHub CLI for it before every
                // single question, which can take seconds.
                .setGitHub(new ClientGitHubOptions().setUseLoggedInUser(false))
                .setModels(new ClientModelOptions().setRequestHandler(cache))
                .setRuntime(RuntimeConnection.forInProcess().setBaseDirectory(folder.toString())));
    }

    /** The first start takes a few seconds, so it happens before the first talk needs it. */
    @EventListener(ApplicationReadyEvent.class)
    void warmUp() {
        Thread.ofVirtual().name("copilot-start").start(() -> {
            try {
                result(client.start());
                log.info("The Copilot SDK is running");
            } catch (RuntimeException e) {
                log.error("The Copilot SDK does not start", e);
            }
            try {
                token();
                log.info("The sign-in to Azure works");
            } catch (ModelException e) {
                log.error("{}, so nobody can talk. On your own computer, run \"azd auth login\" or \"az login\" and start the app again. The details: {}", e.getMessage(), String.valueOf(e.getCause().getMessage()));
            }
        });
    }

    @PreDestroy
    void stop() {
        client.close();
    }

    /** Opens a session for a single request. It can use exactly these tools. */
    CopilotSession open(String purpose, String instructions, List<ToolDefinition> tools, String effort) {
        return open(purpose, properties.textDeployment(), instructions, tools, effort, false);
    }

    /**
     * @param purpose   for what it is, to know later what has cost how much
     * @param streaming true if the answer is needed piece by piece while it is being written
     */
    CopilotSession open(String purpose, String model, String instructions, List<ToolDefinition> tools, String effort, boolean streaming) {
        CopilotSession session = create(purpose, model, instructions, tools, effort, streaming);
        calls.put(session.getSessionId(), PaidCall.begin(telemetry, purpose, model));
        return session;
    }

    /** Opens a session for several requests. Each of them has to begin with {@link #nextRequest}. */
    CopilotSession prepare(String purpose, String instructions, List<ToolDefinition> tools, String effort) {
        return create(purpose, properties.textDeployment(), instructions, tools, effort, false);
    }

    private CopilotSession create(String purpose, String model, String instructions, List<ToolDefinition> tools, String effort, boolean streaming) {
        NamedProviderConfig foundry = new NamedProviderConfig()
                .setName(FOUNDRY)
                .setType("openai")
                .setWireApi("responses")
                .setBaseUrl(properties.openAiEndpoint() + "/openai/v1/")
                .setBearerTokenProvider(request -> CompletableFuture.supplyAsync(this::token));
        CopilotSession session = result(client.createSession(new CreateSessionOptions()
                .setModel(model)
                .setEvents(new SessionEventOptions().setStreaming(streaming))
                .setSystemMessage(new SystemMessageConfig().setMode(SystemMessageMode.REPLACE).setContent(instructions))
                .setTools(new SessionToolOptions()
                        .setDefinitions(tools)
                        .setAvailableTools(tools.stream().map(tool -> "custom:" + tool.name()).toList()))
                .setInference(new SessionInferenceOptions()
                        .setReasoningEffort(effort)
                        .setDefaultProvider(FOUNDRY)
                        .setProviders(List.of(foundry)))
                // The SDK would connect to GitHub before every single question. That takes 0.9 seconds and helps nobody here.
                .setMcp(new SessionMcpOptions().setDisabledServers(List.of(GITHUB_TOOLS)))
                .setGitHub(new SessionGitHubOptions()
                        .setCapi(new CapiSessionOptions().setEnabled(false))
                        .setTelemetryEnabled(false))));
        String id = session.getSessionId();
        session.on(AssistantMessageDeltaEvent.class, event -> calls.get(id).begins());
        session.on(AssistantUsageEvent.class, event -> calls.get(id).within(() -> expenses.tokens(purpose, model, number(event.getData().inputTokens()),
                number(event.getData().cacheReadTokens()), number(event.getData().cacheWriteTokens()),
                cache.isKeptAllDay(id), number(event.getData().outputTokens()))));
        return session;
    }

    void nextRequest(CopilotSession session, String purpose) {
        calls.put(session.getSessionId(), PaidCall.begin(telemetry, purpose, properties.textDeployment()));
    }

    void requestIsOver(CopilotSession session) {
        calls.get(session.getSessionId()).end();
    }

    /** What a tool does belongs to the request in which the agent has used it. */
    String useTool(CopilotSession session, String name, Supplier<String> tool) {
        AtomicReference<String> result = new AtomicReference<>();
        calls.get(session.getSessionId()).within(() -> result.set(telemetry.tool(name, tool)));
        return result.get();
    }

    private static long number(Long tokens) {
        return tokens == null ? 0 : tokens;
    }

    /**
     * The service remembers the instructions, because they are used again.
     *
     * @param rules   the beginning of the instructions that is the same in other sessions
     * @param allDay  for 12 hours and not only for 30 minutes. That costs twice as much, but only once a day
     */
    void keepInstructions(CopilotSession session, String rules, boolean allDay) {
        cache.keepInstructionsOf(session.getSessionId(), rules, allDay);
    }

    /** Ends a session and deletes its protocol, because it contains what the family has said. */
    void discard(CopilotSession session) {
        String id = session.getSessionId();
        session.close();
        PaidCall call = calls.remove(id);
        if (call != null) {
            call.end();
        }
        cache.forget(id);
        client.deleteSession(id).exceptionally(error -> {
            log.warn("The protocol of a session could not be deleted: {}", error.getMessage());
            return null;
        });
    }

    private String token() {
        return login.token();
    }

    /** Waits for a result of the SDK and translates its errors into ours. */
    static <T> T result(CompletableFuture<T> future) {
        try {
            return future.get();
        } catch (ExecutionException e) {
            String message = String.valueOf(e.getCause() == null ? e.getMessage() : e.getCause().getMessage());
            throw new ModelException("The agent failed: " + message, message.contains("content_filter")
                    || message.contains("content management policy"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelException("Interrupted while waiting for the agent", e);
        }
    }
}
