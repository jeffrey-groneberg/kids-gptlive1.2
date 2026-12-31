package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.service.port.JsonSchema;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel.Effort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Understands whether somebody still wants what the assistant is saying and doing. Children change their minds all the
 * time, and they do not always say "stop".
 */
@Component
class WishReader {
    private static final Logger log = LoggerFactory.getLogger(WishReader.class);

    enum Speech {
        GO_ON,
        /** The person wants to say something, or wants to hear something else. */
        MAKE_ROOM,
        /** The person wants silence, and no answer to that. */
        BE_QUIET
    }

    /** @param unwanted the numbers of the works that nobody wants any more */
    record Wishes(Speech speech, List<Integer> unwanted) {
        static final Wishes GO_ON = new Wishes(Speech.GO_ON, List.of());
    }

    private final TextModel textModel;

    WishReader(TextModel textModel) {
        this.textModel = textModel;
    }

    /**
     * Takes less than a second.
     *
     * @param speech what the assistant is saying at the moment, or an empty text
     * @param works  what is going on, one short description each
     * @return the unwanted works are positions in the list
     */
    Wishes read(String dialog, String speech, List<String> works) {
        try {
            Wishes wishes = textModel.ask("""
                    A voice assistant is talking with a person right now, mostly a child, or is doing something for them. You \
                    decide only by the last sentence of the person what they do not want any more. The sentence comes from \
                    speech recognition and may still be incomplete.

                    speech is what the assistant should do with its voice:
                    - BE_QUIET: The person only wants it to be silent or to stop, and nothing else.
                    - MAKE_ROOM: They ask or want something new, disagree, change something or tell something themselves.
                    - GO_ON: They are only listening, agree, marvel, laugh or speak along. Or somebody in the room is talking to \
                    somebody else, or a television is on. Or the sentence is the question that the assistant is answering right now.

                    unwanted: the numbers of the works that are not wanted any more. That is so if the person calls them off or \
                    decides for something else instead. An old question is not wanted any more either if the person replaces it \
                    with a new one. Something stays wanted with impatience, praise, nonsense, a question in between or a change \
                    to the same thing, and always if the last sentence expresses exactly this wish. If in doubt, it stays wanted. \
                    Mostly the list is empty.
                    """,
                    "The talk:\n" + dialog + "\nThe assistant is just saying: " + (speech.isBlank() ? "nothing" : speech)
                            + "\nIt is working on this:\n" + (works.isEmpty() ? "nothing" : IntStream.range(0, works.size())
                            .mapToObj(i -> i + 1 + ". " + works.get(i)).collect(Collectors.joining("\n"))),
                    JsonSchema.object("speech", JsonSchema.choice("what the voice should do", Stream.of(Speech.values()).map(Enum::name).toList()),
                            "unwanted", JsonSchema.list(JsonSchema.integer("number of a work"), "everything that nobody wants any more")),
                    Wishes.class, Effort.NONE);
            return new Wishes(wishes.speech(), wishes.unwanted().stream().map(number -> number - 1)
                    .filter(i -> i >= 0 && i < works.size()).distinct().toList());
        } catch (ModelException e) {
            log.warn("It is not clear what is still wanted: {}", e.getMessage());
            return Wishes.GO_ON;
        }
    }

    record Fit(boolean answersEverything) {
    }

    /**
     * The voice model sometimes begins to answer while the person is only thinking about the next word.
     *
     * @param answer the beginning of the answer, which nobody has heard yet
     * @return false if it was given to half a sentence and does not fit any more
     */
    boolean fits(String dialog, String answer) {
        try {
            return textModel.ask("""
                    A child is talking with a voice assistant and sometimes pauses in the middle of a sentence. The assistant has \
                    already begun to answer before the child was finished. You get the talk and the beginning of this answer. The \
                    words of the child come from speech recognition.
                    answersEverything: yes if the answer fits to what the child has said in the end, even if it is not complete \
                    yet. No if it only fits to half a sentence or to an older wish, or if it asks for something that the child \
                    has said in the meantime.
                    """,
                    "The talk:\n" + dialog + "\nThe beginning of the answer: " + answer,
                    JsonSchema.object("answersEverything", JsonSchema.flag("the answer fits to all that was said")), Fit.class, Effort.NONE)
                    .answersEverything();
        } catch (ModelException e) {
            log.warn("It is not clear whether the answer fits: {}", e.getMessage());
            return true;
        }
    }
}
