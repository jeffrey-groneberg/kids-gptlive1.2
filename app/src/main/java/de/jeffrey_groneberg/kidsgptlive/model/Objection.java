package de.jeffrey_groneberg.kidsgptlive.model;

/** Why something is not said or shown. The family always hears the reason. */
public enum Objection {
    MEAN("es ziemlich gemein klingt", "it sounds quite mean", true),
    SCARY("es zu gruselig oder zu brutal ist", "it is too scary or too cruel", true),
    GROWN_UP("es etwas für Erwachsene ist", "it is something for grown-ups", false),
    DANGEROUS("es gefährlich sein kann", "it can be dangerous", false),
    PRIVATE("es zu privat ist", "it is too private", true),
    /** The filter of the model service does not tell its reason. */
    FILTER("mein Aufpasser es gestoppt hat", "my minder has stopped it", true),
    /** The check itself was not possible. Nobody did anything wrong. */
    UNCHECKED("ich es gerade nicht prüfen konnte", "I could not check it just now", false);

    private final String german;
    private final String english;
    private final boolean betterPossible;

    Objection(String german, String english, boolean betterPossible) {
        this.german = german;
        this.english = english;
        this.betterPossible = betterPossible;
    }

    /** The reason as the end of a sentence: "I'm not going to show it because ..." */
    public String because(Language language) {
        return switch (language) {
            case DE -> german;
            case EN -> english;
        };
    }

    /** True if the same thing can be said in a way that is right for children. */
    public boolean betterPossible() {
        return betterPossible;
    }
}
