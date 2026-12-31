package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Link;
import de.jeffrey_groneberg.kidsgptlive.service.port.JsonSchema;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel.Effort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Decides which page of a web search may be opened with one tap. It knows the address, the title and what the page is about.
 * Behind the first page begins the normal web, so when in doubt there is no link.
 */
@Component
class LinkCheck {
    private static final Logger log = LoggerFactory.getLogger(LinkCheck.class);
    private static final int MOST = 5;

    private record Choice(int number) {
    }

    private final TextModel model;

    LinkCheck(TextModel model) {
        this.model = model;
    }

    /** @return the best page for this age, or empty */
    Optional<Link> best(List<Link> links, String question, AgeGroup age) {
        List<Link> possible = links.stream().filter(LinkCheck::isOrdinary).distinct().limit(MOST).toList();
        if (possible.isEmpty()) {
            return Optional.empty();
        }
        if (!age.child()) {
            return Optional.of(possible.getFirst());
        }
        try {
            int number = model.ask("""
                    A child has asked something, and these pages belong to the answer. Age: %s. Which page may the child open \
                    alone? Choose the best one and give its number. Suitable are pages for children, news for children, encyclopedias, \
                    museums, zoos, schools, nature conservation and public broadcasters. Not suitable are shops, social networks, \
                    video platforms, forums, pages with games and purchases, tabloids, pages with a login or a lot of advertising, and \
                    everything that you do not know for sure. If none is suitable: 0.
                    """.formatted(age.label()), "Question: " + question + "\n" + IntStream.range(0, possible.size())
                            .mapToObj(i -> (i + 1) + ". " + possible.get(i).title() + " - " + possible.get(i).address()).collect(Collectors.joining("\n")),
                    JsonSchema.object("number", JsonSchema.integer("number of the page, or 0")), Choice.class, Effort.LOW).number();
            log.info("Number {} may be opened of {}", number, possible.stream().map(link -> URI.create(link.address()).getHost()).toList());
            return number < 1 || number > possible.size() ? Optional.empty() : Optional.of(possible.get(number - 1));
        } catch (ModelException e) {
            return Optional.empty();
        }
    }

    /** An address with a name on the public web, without any tricks. */
    private static boolean isOrdinary(Link link) {
        try {
            URI address = URI.create(link.address());
            String host = address.getHost() == null ? "" : address.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(address.getScheme()) && address.getUserInfo() == null && address.getPort() == -1
                    && host.matches("([a-z0-9-]+\\.)+[a-z]{2,}") && !host.contains("xn--");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
