package de.jeffrey_groneberg.kidsgptlive.client.azure;

import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import de.jeffrey_groneberg.kidsgptlive.client.Expenses;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.service.port.ContentRating;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.telemetry.PaidCall;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Azure AI Content Safety: rates texts and pictures in about a tenth of a second. */
@Component
class FoundryContentRating implements ContentRating {
    private final JsonHttp http;
    /** Usually an answer takes 0.1 s, but now and then it does not come at all. Then a second request is faster than waiting. */
    private static final long UNUSUALLY_SLOW = 300;

    /** The same text always gets the same rating, and children like to hear things again. */
    private final Map<String, Harm> known = Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Harm> eldest) {
            return size() > 2000;
        }
    });
    private final ExecutorService threads = Telemetry.threads();
    private final AzureLogin login;
    private final String endpoint;
    private final Expenses expenses;
    private final Telemetry telemetry;

    FoundryContentRating(JsonHttp http, AzureLogin login, AssistProperties properties, Expenses expenses, Telemetry telemetry) {
        this.telemetry = telemetry;
        this.expenses = expenses;
        this.http = http;
        this.login = login;
        this.endpoint = properties.azure().contentSafetyEndpoint() + "/contentsafety/";
    }

    @Override
    public Harm rateText(String text) {
        Harm before = known.get(text);
        if (before != null) {
            return before;
        }
        Harm harm = askForRating(text);
        known.put(text, harm);
        return harm;
    }

    private Harm askForRating(String text) {
        CompletableFuture<Harm> result = new CompletableFuture<>();
        CompletableFuture<Harm> first = ask(text, result);
        try {
            return result.get(UNUSUALLY_SLOW, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException e) {
            CompletableFuture<Harm> second = ask(text, result);
            CompletableFuture.allOf(first, second).whenComplete((nothing, problem) ->
                    result.completeExceptionally(new ModelException("Content Safety does not answer", problem)));
            return waitFor(result);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelException("The check was interrupted", e);
        }
    }

    /** The first successful answer becomes the result. A failure alone decides nothing. */
    private CompletableFuture<Harm> ask(String text, CompletableFuture<Harm> result) {
        return CompletableFuture.supplyAsync(() -> PaidCall.of(telemetry, "checks", "text check", () -> {
                    expenses.pieces("checks", "text check", Math.ceilDiv(Math.max(1, text.length()), 1000));
                    return rate("text:analyze", Map.of("text", text, "outputType", "EightSeverityLevels"), Duration.ofMillis(1500));
                }), threads)
                .whenComplete((harm, problem) -> {
                    if (harm != null) {
                        result.complete(harm);
                    }
                });
    }

    private static Harm waitFor(CompletableFuture<Harm> result) {
        try {
            return result.join();
        } catch (CompletionException e) {
            throw e.getCause() instanceof ModelException problem ? problem : new ModelException("Content Safety failed", e);
        }
    }

    @Override
    public Harm ratePicture(byte[] picture) {
        String base64 = Base64.getEncoder().encodeToString(picture);
        // Pictures are rated on the steps 0, 2, 4 and 6.
        return PaidCall.of(telemetry, "checks", "picture check", () -> {
            expenses.pieces("checks", "picture check", 1);
            return rate("image:analyze", Map.of("image", Map.of("content", base64)), Duration.ofSeconds(15));
        });
    }

    private Harm rate(String action, Map<String, Object> body, Duration timeout) {
        JsonNode answer = http.post(endpoint + action + "?api-version=2024-09-01",
                Map.of("Authorization", login.bearer()), body, timeout);
        JsonNode ratings = answer.path("categoriesAnalysis");
        return new Harm(severity(ratings, "Hate"), severity(ratings, "Sexual"), severity(ratings, "Violence"),
                severity(ratings, "SelfHarm"));
    }

    private int severity(JsonNode ratings, String category) {
        for (JsonNode rating : ratings) {
            if (category.equals(rating.path("category").asString())) {
                return rating.path("severity").asInt();
            }
        }
        throw new ModelException("Content Safety gave no rating for " + category + " " + List.of(ratings), false);
    }
}
