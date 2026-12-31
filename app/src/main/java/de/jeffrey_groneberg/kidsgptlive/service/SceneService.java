package de.jeffrey_groneberg.kidsgptlive.service;

import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;

/**
 * Decides what can be seen while people talk. There is only this one way for everything visible: turning into an animal,
 * explaining something, changing a color and showing a list are all the same kind of decision, made by a language model
 * that knows the talk and what is visible at the moment. No rule in our code knows anything about a topic.
 */
public interface SceneService {
    /**
     * What the director knows when it decides.
     *
     * @param talk    the last part of the talk, including what is just being said
     * @param visible the script of what can be seen now, or empty. With it, "make it bigger" is possible.
     * @param coming  the idea of a scene that is being prepared for the words before, or empty. It only appears if the
     *                director keeps it.
     * @param language of everything that can be read, and of the words on which something appears
     * @param hurried  a good picture soon is worth more than a better one later, because people already talk about it
     */
    record Moment(String talk, String visible, String coming, AgeGroup age, Language language, StageSize stage, boolean hurried) {
    }

    /** Learns what the director has decided. Its methods are called by several threads, but one after the other. */
    interface Audience {
        /** As soon as it answers no, for example because somebody has asked something new, nothing more is shown. */
        boolean isWaiting();

        /**
         * There will be a scene, but its first thing may still take a moment.
         *
         * @param idea one sentence about what will be seen
         */
        void hasIdea(String idea);

        void sceneBegins();

        /**
         * One more element of the scene. If there is already one with the same name, it changes into this one.
         *
         * @param line the element in the words of the director
         */
        void show(SceneElement element, String line);

        void sceneIsComplete();

        /** Something in the answer was wrong and had to be corrected or left out. Only developers want to know that. */
        default void corrected(String note) {
        }

        /** Only the assistant itself needs to be seen. */
        void nothingToShow();

        /** What is visible or already coming still fits. */
        void nothingChanges();
    }

    /** One thing to look at while the director is still thinking. */
    record Glance(SceneElement element, String line) {
    }

    /**
     * A quick guess: the thing that the last words are about. Takes about one second. The director may decide something else later.
     *
     * @return empty if nothing has to be seen, or if nobody can say so fast
     */
    Optional<Glance> glance(Moment moment);

    /** Takes several seconds, but only about two if the moment is hurried. Call it from a thread that may wait. */
    void direct(Moment moment, Audience audience);

    /** The first decision after a while takes twice as long, so somebody asks before a person waits for it. */
    void warmUp(Moment moment);
}
