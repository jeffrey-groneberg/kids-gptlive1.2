package de.jeffrey_groneberg.kidsgptlive.model;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** The languages of the app. Whoever adds one gets shown by the compiler which texts are missing, see {@link Text}. */
public enum Language {
    DE("German"),
    EN("English");

    private final String english;

    Language(String english) {
        this.english = english;
    }

    /** Its name for the models. Their instructions exist only once, and this word says what they should speak and write. */
    public String english() {
        return english;
    }

    /** The first one that somebody understands. For everybody else it is English. */
    public static Language of(Collection<Locale> understood) {
        return understood.stream().flatMap(locale -> List.of(values()).stream()
                .filter(language -> language.name().equalsIgnoreCase(locale.getLanguage()))).findFirst().orElse(EN);
    }
}
