package de.jeffrey_groneberg.kidsgptlive.client;

import java.util.Locale;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.model.Purpose;
import de.jeffrey_groneberg.kidsgptlive.service.port.ExpenseBook;
import de.jeffrey_groneberg.kidsgptlive.telemetry.PaidCall;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes down what every call to a paid service costs, so that nobody has to guess. The prices are in {@code application.yaml}. The
 * invoice of Azure is what counts in the end, but it only arrives a day later and does not know which part of the app was so expensive.
 */
@Component
public class Expenses {
    private static final Logger log = LoggerFactory.getLogger(Expenses.class);

    private final Map<String, AssistProperties.Price> prices;
    private final ExpenseBook book;

    public Expenses(AssistProperties properties, ExpenseBook book) {
        this.prices = properties.prices();
        this.book = book;
    }

    /**
     * A language model has answered.
     *
     * @param purpose for what it was asked, for example "scene"
     * @param read    all tokens that it has read, also those from the cache and those that were stored there
     * @param written what it has written, also its thoughts
     */
    public void tokens(String purpose, String model, long read, long fromCache, long stored, boolean allDay, long written) {
        AssistProperties.Price price = priceOf(model);
        double cents = ((read - fromCache - stored) * price.read() + fromCache * price.cached() + stored * (allDay ? price.storedAllDay() : price.stored()) + written * price.written()) / 10_000;
        add(purpose, model, cents, Map.of("input", (double) read, "cached", (double) fromCache, "stored", (double) stored, "output", (double) written),
                "%s has read %d, %d of them from the cache, and written %d%s".formatted(model, read, fromCache, written, stored == 0 ? "" : ". Stored: " + stored));
    }

    /** Anything that has a price per piece: a second of sound, a check, a picture. */
    public void pieces(String purpose, String what, double count) {
        add(purpose, what, count * priceOf(what).piece(), Map.of(unitOf(purpose), count), "%s x %.1f".formatted(what, count));
    }

    private void add(String purpose, String what, double cents, Map<String, Double> usage, String why) {
        book.spent(meaningOf(purpose), cents);
        PaidCall.paid(cents, usage);
        log.info("Cost {} {} cents: {}", purpose, String.format(Locale.ROOT, "%.4f", cents), why);
    }

    private static String unitOf(String purpose) {
        return purpose.equals("voice") ? "seconds" : "pieces";
    }

    /** The log knows every single step. For parents, five purposes are enough. */
    private static Purpose meaningOf(String purpose) {
        return switch (purpose) {
            case "voice" -> Purpose.TALKING;
            case "scene" -> Purpose.SHOWING;
            case "painted pictures" -> Purpose.PAINTING;
            case "web search" -> Purpose.SEARCHING;
            default -> Purpose.CHECKING;
        };
    }

    private AssistProperties.Price priceOf(String what) {
        AssistProperties.Price price = prices.get(what);
        if (price == null) {
            log.warn("Nobody knows what {} costs. Its price is missing in application.yaml", what);
            return new AssistProperties.Price(0, 0, 0, 0, 0, 0);
        }
        return price;
    }
}
