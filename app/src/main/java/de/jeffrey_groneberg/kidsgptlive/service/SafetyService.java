package de.jeffrey_groneberg.kidsgptlive.service;

import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;

/**
 * Decides what the family may hear and see. If a check cannot be done, the answer is "no": something unchecked never
 * reaches a child.
 */
public interface SafetyService {
    /**
     * Checks a text. Everything passes this before it is heard. It usually takes a tenth of a second.
     *
     * <p>The fast check only knows words, so it sometimes misunderstands half a sentence. If it is not sure, a second,
     * slower check decides by the meaning, which takes about a second.
     *
     * @return why it must not be said, or empty if everything is fine
     */
    Optional<Objection> objectionTo(String text, AgeGroup age);

    /**
     * Checks an answer before its first word is heard, together with the question. If the question touches something delicate, the answer is
     * also understood by its meaning before it is said, which takes a second longer.
     */
    Optional<Objection> objectionToAnswer(String answer, String question, AgeGroup age);

    /** Checks a picture, painted or photographed, before it is shown. */
    Optional<Objection> objectionToPicture(byte[] picture, AgeGroup age);

    /**
     * True if a question touches something for which the fast check will not be sure. Then the answer needs a second look,
     * and the voice should begin a little later instead of breaking off.
     */
    boolean isDelicate(String question, AgeGroup age);

    /**
     * Checks in about a second whether the meaning of a text is right for this age. It finds what the fast check does
     * not see, for example frightening details. An objection is always confirmed by a second, more careful look, because
     * stopping a harmless answer confuses a child.
     *
     * @param question what the text answers. The same words can be fine or not, depending on it.
     */
    Optional<Objection> objectionToMeaning(String text, String question, AgeGroup age);

    /** Understands in less than a second whether something worrying was said, also from the context. */
    Concern concern(String dialog, String lastWords, AgeGroup age);
}
