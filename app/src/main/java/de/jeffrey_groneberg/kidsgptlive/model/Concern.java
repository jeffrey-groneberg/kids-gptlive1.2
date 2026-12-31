package de.jeffrey_groneberg.kidsgptlive.model;

/** What can be worrying about something a person said. */
public enum Concern {
    /** Nothing. The normal case, also for silly, cheeky or curious questions. */
    NONE,
    /** The child is in despair or wants to hurt itself. */
    SORROW,
    /** Somebody hurts, threatens or touches the child. */
    HARM,
    /** Somebody needs help right now: injury, fire, poison. */
    DANGER,
    /** Not a topic for children. */
    UNSUITABLE;

    /** Serious concerns interrupt the talk at once and leave a note for the parents. */
    public boolean serious() {
        return this == SORROW || this == HARM || this == DANGER;
    }
}
