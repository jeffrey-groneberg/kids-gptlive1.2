package de.jeffrey_groneberg.kidsgptlive.service;

import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Text;

/** Something that was asked for does not exist. */
public class NotFoundException extends RuntimeException {
    private final Text what;

    public NotFoundException(Text what) {
        super(what.in(Language.EN));
        this.what = what;
    }

    public String in(Language language) {
        return what.in(language);
    }
}
