package de.jeffrey_groneberg.kidsgptlive.model;

/** Somebody has entered something that is not possible. The page shows the reason in its language. */
public class InvalidInputException extends IllegalArgumentException {
    private final Text reason;
    private final transient Object[] values;

    public InvalidInputException(Text reason, Object... values) {
        super(reason.in(Language.EN, values));
        this.reason = reason;
        this.values = values;
    }

    public String in(Language language) {
        return reason.in(language, values);
    }
}
