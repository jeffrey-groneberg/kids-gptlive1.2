package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.List;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.ShapeService;
import de.jeffrey_groneberg.kidsgptlive.service.port.JsonSchema;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel.Effort;
import org.springframework.stereotype.Component;

/** Gives a finished talk a title, a summary and a shape, so that the family finds it again and can continue it. */
@Component
class Summarizer {
    private static final String NO_SHAPE = "none";

    record Description(String title, String summary, String shape) {
    }

    private final TextModel textModel;
    private final ShapeService shapes;
    private final HistoryService history;

    Summarizer(TextModel textModel, ShapeService shapes, HistoryService history) {
        this.textModel = textModel;
        this.shapes = shapes;
        this.history = history;
    }

    void describe(String talkId, String dialog, Language language) {
        List<String> ids = Stream.concat(Stream.of(NO_SHAPE), shapes.library().stream().map(KnownShape::id)).toList();
        Description description = textModel.ask("""
                Describe a talk between a person and a voice assistant, so that it can be found and continued later. Leave out \
                names and everything confidential. Write in %s.
                """.formatted(language.english()), dialog,
                JsonSchema.object(
                        "title", JsonSchema.text("a title of at most four words that a child understands"),
                        "summary", JsonSchema.text("what it was about and what is still open, at most three sentences"),
                        "shape", JsonSchema.choice("the shape that fits best, or none", ids)),
                Description.class, Effort.NONE);
        history.describe(talkId, description.title(), description.summary(),
                NO_SHAPE.equals(description.shape()) ? null : description.shape());
    }
}
