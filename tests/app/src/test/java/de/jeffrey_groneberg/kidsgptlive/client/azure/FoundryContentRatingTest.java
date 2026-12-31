package de.jeffrey_groneberg.kidsgptlive.client.azure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.client.Expenses;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.model.Purpose;
import de.jeffrey_groneberg.kidsgptlive.service.port.ContentRating.Harm;
import de.jeffrey_groneberg.kidsgptlive.service.port.ExpenseBook;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class FoundryContentRatingTest {
    private static final JsonNode HARMLESS = JsonMapper.shared().readTree("""
            {"categoriesAnalysis":[{"category":"Hate","severity":0},{"category":"SelfHarm","severity":1},
            {"category":"Sexual","severity":2},{"category":"Violence","severity":3}]}""");

    private final JsonHttp http = mock(JsonHttp.class);
    private final ExpenseBook book = mock(ExpenseBook.class);
    private final FoundryContentRating rating;

    FoundryContentRatingTest() {
        AssistProperties properties = new AssistProperties(new AssistProperties.Azure("a-resource", "", "", "", "", "", "", ""), null,
                Map.of("text check", new AssistProperties.Price(0, 0, 0, 0, 0, 0.03)));
        AzureLogin login = mock(AzureLogin.class);
        when(login.bearer()).thenReturn("Bearer test");
        rating = new FoundryContentRating(http, login, properties, new Expenses(properties, book), new Telemetry(OpenTelemetry.noop()));
    }

    @Test
    void theSameTextIsOnlyRatedAndPaidOnce() {
        when(http.post(startsWith("https://a-resource.cognitiveservices.azure.com/contentsafety/text:analyze"), any(), any(), any())).thenReturn(HARMLESS);

        assertThat(rating.rateText("Hallo")).isEqualTo(new Harm(0, 2, 3, 1)).isEqualTo(rating.rateText("Hallo"));

        verify(book, times(1)).spent(eq(Purpose.CHECKING), eq(0.03));
    }

    @Test
    void aSlowAnswerIsReplacedByASecondOne() {
        when(http.post(any(), any(), any(), any())).thenAnswer(slow -> {
            Thread.sleep(5000);
            return HARMLESS;
        }).thenReturn(HARMLESS);
        long start = System.currentTimeMillis();

        rating.rateText("Hallo");

        assertThat(System.currentTimeMillis() - start).isLessThan(3000);
    }

    @Test
    void withoutARatingNothingCountsAsHarmless() {
        when(http.post(any(), any(), any(), any())).thenThrow(new ModelException("HTTP 429", false));
        assertThatThrownBy(() -> rating.rateText("Hallo")).isInstanceOf(ModelException.class);
    }

    @Test
    void aMissingCategoryIsNoGoodSign() {
        when(http.post(any(), any(), any(), any())).thenReturn(JsonMapper.shared().readTree("{\"categoriesAnalysis\":[]}"));
        assertThatThrownBy(() -> rating.rateText("Hallo")).isInstanceOf(ModelException.class);
    }
}
