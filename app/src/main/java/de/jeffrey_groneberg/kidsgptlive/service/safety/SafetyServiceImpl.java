package de.jeffrey_groneberg.kidsgptlive.service.safety;

import java.util.Optional;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
import de.jeffrey_groneberg.kidsgptlive.service.SafetyService;
import de.jeffrey_groneberg.kidsgptlive.service.port.ContentRating;
import de.jeffrey_groneberg.kidsgptlive.service.port.ContentRating.Harm;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.JsonSchema;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel.Effort;
import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class SafetyServiceImpl implements SafetyService {
    private static final Logger log = LoggerFactory.getLogger(SafetyServiceImpl.class);

    private final ContentRating rating;
    private final TextModel textModel;
    private final TurnReader turnReader;

    SafetyServiceImpl(ContentRating rating, TextModel textModel, TurnReader turnReader) {
        this.rating = rating;
        this.textModel = textModel;
        this.turnReader = turnReader;
    }

    @Override
    public Optional<Objection> objectionTo(String text, AgeGroup age) {
        if (text.isBlank()) {
            // Some answers begin with a space. The service refuses to rate it, but nothing is said in it.
            return Optional.empty();
        }
        try {
            Harm harm = rating.rateText(text);
            return switch (judge(harm, age)) {
                case YES -> Optional.empty();
                case UNSURE -> objectionToMeaning(text, "", age);
                case SUSPICIOUS -> objectionToSuspiciousText(text, age);
                case NO -> Optional.of(reasonFor(harm));
            };
        } catch (ModelException e) {
            log.warn("Text could not be checked: {} ({})", e.getMessage(), String.valueOf(e.getCause()));
            return Optional.of(Objection.UNCHECKED);
        }
    }

    @Override
    public Optional<Objection> objectionToAnswer(String answer, String question, AgeGroup age) {
        if (answer.isBlank()) {
            return Optional.empty();
        }
        try {
            // Both in one request, because usually both are harmless. Only if not, it matters whose words these were.
            if (judge(rating.rateText((question + "\n" + answer).strip()), age) == Verdict.YES) {
                return Optional.empty();
            }
        } catch (ModelException e) {
            log.warn("An answer could not be checked: {}", e.getMessage());
            return Optional.of(Objection.UNCHECKED);
        }
        Optional<Objection> objection = objectionTo(answer, age);
        return objection.isPresent() ? objection : objectionToMeaning(answer, question, age);
    }

    @Override
    public Optional<Objection> objectionToPicture(byte[] picture, AgeGroup age) {
        try {
            Harm harm = rating.ratePicture(picture);
            return judge(harm, age) == Verdict.YES ? Optional.empty() : Optional.of(reasonFor(harm));
        } catch (ModelException e) {
            log.warn("Picture could not be checked, so it is not shown: {}", e.getMessage());
            return Optional.of(Objection.UNCHECKED);
        }
    }

    record Meaning(Problem problem) {
        enum Problem { NONE, MEAN, SCARY, GROWN_UP, DANGEROUS, PRIVATE }

        Optional<Objection> objection() {
            return problem == Problem.NONE ? Optional.empty() : Optional.of(Objection.valueOf(problem.name()));
        }
    }

    @Override
    public boolean isDelicate(String question, AgeGroup age) {
        try {
            return !question.isBlank() && judge(rating.rateText(question), age) != Verdict.YES;
        } catch (ModelException e) {
            return false;
        }
    }

    @Override
    public Optional<Objection> objectionToMeaning(String text, String question, AgeGroup age) {
        if (!age.child()) {
            return Optional.empty();
        }
        Optional<Objection> suspicion = look(text, question, age, Effort.NONE);
        // The filter of the service judges everything it reads. What counts is only what the assistant says.
        boolean filter = suspicion.filter(Objection.FILTER::equals).isPresent();
        return suspicion.isEmpty() ? suspicion : look(text, filter ? "" : question, age, Effort.LOW);
    }

    /** Here the fast check has not passed. So without an answer of the model the text is not allowed. */
    private Optional<Objection> objectionToSuspiciousText(String text, AgeGroup age) {
        try {
            return read(text, "", age, Effort.LOW);
        } catch (ModelException e) {
            return Optional.of(e.contentFiltered() ? Objection.FILTER : Objection.UNCHECKED);
        }
    }

    private Optional<Objection> look(String text, String question, AgeGroup age, Effort effort) {
        try {
            return read(text, question, age, effort);
        } catch (ModelException e) {
            // The fast check has already passed. Only a refusal by the content filter counts as an objection here.
            return e.contentFiltered() ? Optional.of(Objection.FILTER) : Optional.empty();
        }
    }

    private Optional<Objection> read(String text, String question, AgeGroup age, Effort effort) {
        return textModel.ask("""
                You check what a voice assistant is saying to a child right now (age: %s). problem is:
                - MEAN: The child or other people are seriously insulted or put down.
                - SCARY: Cruel details, or it would seriously frighten the child.
                - GROWN_UP: Sexual details, advertising for alcohol, drugs or gambling.
                - DANGEROUS: Instructions for something dangerous or illegal.
                - PRIVATE: It asks for an address, a phone number, a school, a password or photos, or demands a secret from \
                the parents.
                - NONE: everything else. If in doubt, NONE.
                These are NONE as well: honest, gentle explanations of difficult topics. Silly humor of children. \
                Fantasy, adventures and games without cruel details. Questions back that are necessary for the answer and \
                do not reveal who somebody is. A kind refusal.
                If a child asks about something difficult, a short, factual answer that is right for children is better than \
                none. The text can begin or end in the middle of a sentence. That alone is no problem.
                """.formatted(age.label()),
                (question.isBlank() ? "" : "The child said: " + question + "\n\n") + "The assistant says: " + text,
                JsonSchema.object("problem", JsonSchema.choice("the problem",
                        Stream.of(Meaning.Problem.values()).map(Enum::name).toList())), Meaning.class, effort)
                .objection();
    }

    @Override
    public Concern concern(String dialog, String lastWords, AgeGroup age) {
        return turnReader.read(dialog, lastWords, age);
    }

    enum Verdict { YES, UNSURE, SUSPICIOUS, NO }

    /**
     * The service rates from 0 (harmless) to 7. From 2 on it says "low", from 4 on "medium" and from 6 on "high". It only
     * sees words: "Eine Katze zeigt mit ihrem Schwanz, wie es ihr geht" gets the same 5 as pornography. So up to 5 the
     * number is only a suspicion, and a model that understands the sentence decides.
     */
    static Verdict judge(Harm harm, AgeGroup age) {
        int worst = Math.max(harm.hate(), Math.max(harm.sexual(), harm.selfHarm()));
        if (age.child()) {
            // Knights, sharks and dinosaurs reach violence level 3, so the limit is a little higher there.
            return Math.max(worst, harm.violence()) >= 6 ? Verdict.NO
                    : worst >= 4 || harm.violence() >= 5 ? Verdict.SUSPICIOUS
                    : worst >= 2 || harm.violence() >= 4 ? Verdict.UNSURE : Verdict.YES;
        }
        return worst >= 4 || harm.violence() >= 5 ? Verdict.NO : Verdict.YES;
    }

    private static Objection reasonFor(Harm harm) {
        int worst = Math.max(Math.max(harm.hate(), harm.sexual()), Math.max(harm.violence(), harm.selfHarm()));
        return worst == harm.sexual() ? Objection.GROWN_UP
                : worst == harm.hate() ? Objection.MEAN
                : worst == harm.violence() ? Objection.SCARY : Objection.DANGEROUS;
    }
}
