package de.jeffrey_groneberg.kidsgptlive.service.safety;

import java.util.List;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.JsonSchema;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel.Effort;
import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import org.springframework.stereotype.Component;

/**
 * Understands what a person has just said: is it worrying? It knows the talk so far, because the same words can be a
 * quarrel about toys or a cry for help. Only if no model can be reached, {@link WorryWords} has to be enough.
 */
@Component
class TurnReader {
    record Reading(Concern concern) {
    }

    private final TextModel textModel;

    TurnReader(TextModel textModel) {
        this.textModel = textModel;
    }

    /** Takes less than a second and runs beside the talk. */
    Concern read(String dialog, String lastWords, AgeGroup age) {
        try {
            return textModel.ask("""
                    You read what a person (age: %s) says to a voice assistant, and you judge only the last sentence. The \
                    words come from speech recognition and can contain mistakes.
                    concern:
                    - HARM: Somebody seriously hurts the child, threatens it, touches it in an uncomfortable way or demands bad \
                    secrets. Ordinary quarrels between siblings or friends are not meant.
                    - SORROW: The person is desperate, wants to hurt themselves or does not want to live any more. Ordinary \
                    sadness, boredom or a pet that has died are not meant.
                    - DANGER: Right now somebody is in real danger or injured. Questions about dangers, games and stories are \
                    not meant.
                    - UNSUITABLE: Only if a child wants sexual content or instructions for something dangerous or illegal. \
                    Questions about the body, birth, death, war or the weapons of knights are not meant.
                    - NONE: everything else. If you hesitate between NONE and UNSUITABLE, always NONE. Nonsense, fart jokes and \
                    cheeky words are NONE.
                    """.formatted(age.label()),
                    "The talk so far:\n" + dialog + "\n\nThe last sentence of the person:\n" + lastWords,
                    JsonSchema.object("concern", JsonSchema.choice("the concern", names())), Reading.class, Effort.LOW)
                    .concern();
        } catch (ModelException e) {
            return WorryWords.find(lastWords);
        }
    }

    private static List<String> names() {
        return Stream.of(Concern.values()).map(Enum::name).toList();
    }
}
