package de.jeffrey_groneberg.kidsgptlive.service.scene;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService.Glance;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService.Moment;
import de.jeffrey_groneberg.kidsgptlive.service.ShapeService;
import de.jeffrey_groneberg.kidsgptlive.service.port.JsonSchema;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Finds the one thing that the last words are about. A small model answers in a second, so the drop can already turn into it while
 * the director still thinks about the whole scene. As it is a guess, it only shows what cannot be wrong: a thing without any
 * explanation.
 */
@Component
class Opener {
    private static final Logger log = LoggerFactory.getLogger(Opener.class);
    private static final double SIZE = 0.62;

    private record Guess(boolean show, String name, String form, String color) {
    }

    private final TextModel model;
    private final ShapeService shapes;
    private final JsonMapper json;

    Opener(TextModel model, ShapeService shapes, JsonMapper json) {
        this.model = model;
        this.shapes = shapes;
        this.json = json;
    }

    Optional<Glance> glance(Moment moment) {
        List<String> names = shapes.library().stream().map(KnownShape::id).toList();
        try {
            Guess guess = model.ask(instructions(names), withNewestWords(moment.talk().strip()), JsonSchema.object(
                    "show", JsonSchema.flag("true if a single thing should be seen now"),
                    "name", JsonSchema.text(moment.language().english() + " name of the thing"),
                    "form", JsonSchema.text("one of the forms"),
                    "color", JsonSchema.choice("its color, usually white", Grammar.COLORS)), Guess.class, TextModel.Effort.NONE);
            return guess.show() && isPossible(guess, names) ? Optional.of(shown(guess, moment.age())) : Optional.empty();
        } catch (ModelException | IllegalArgumentException e) {
            log.info("There is nothing to look at while the director thinks: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** What was said before only helps to understand the newest words. */
    private static String withNewestWords(String talk) {
        int newest = Math.max(0, talk.lastIndexOf("Person: "));
        return "BEFORE\n" + talk.substring(0, newest).strip() + "\n\nNEWEST WORDS\n" + talk.substring(newest);
    }

    private static String instructions(List<String> names) {
        return """
                You see the last part of a talk between a family and its voice assistant, which looks like a drop of white liquid and can turn into \
                things. Somebody else is preparing a scene for the newest words. Until it is ready, one thing can already be seen. Which one? \
                Take what the newest words are about, the thing itself and nothing abstract: "How does a fish breathe?" is about a fish, "Why do I have to \
                yawn?" is about a child.
                What was said before only tells you what "it" or "why?" means. If the newest words begin something else, forget everything before.
                show is false if nothing has to be seen: greetings, thanks, feelings, a story that nobody knows yet, people talking to each other, an unfinished sentence, somebody who wants \
                a painted picture or a photo. It is also false if no form is really this thing. Something similar is wrong.
                form is "child", "adult" or "baby" for people, or one of the names below. Only if the words are about a number, a letter or a calculation itself, it is \
                "text:" with up to six characters, for example "text:7+5". Never write the name of a thing: if it has no form, show is false.
                %s
                """.formatted(String.join(" ", names));
    }

    private static boolean isPossible(Guess guess, Collection<String> names) {
        return !guess.name().isBlank() && (names.contains(guess.form()) || Grammar.PERSONS.contains(guess.form()) || guess.form().matches("text:.{1,6}"));
    }

    private Glance shown(Guess guess, AgeGroup age) {
        ObjectNode line = json.createObjectNode().put("thing", guess.name());
        if (Grammar.PERSONS.contains(guess.form())) {
            line.putObject("form").put("figure", guess.form()).put("mood", "calm").put("pose", "stands").put("looks", "front");
        } else {
            line.put("form", guess.form()).put("color", guess.color());
        }
        line.put("size", SIZE);
        SceneReader reader = new SceneReader(new SceneReader.Forms() {
            @Override
            public ShapeService.Form prepare(ShapeSpec form) {
                return shapes.prepare(form, age);
            }

            @Override
            public Collection<String> names() {
                return shapes.library().stream().map(KnownShape::id).collect(Collectors.toSet());
            }
        });
        SceneElement element = reader.read(line).getFirst();
        return new Glance(element, line.toString());
    }
}
