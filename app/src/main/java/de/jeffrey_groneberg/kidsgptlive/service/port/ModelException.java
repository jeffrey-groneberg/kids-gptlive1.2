package de.jeffrey_groneberg.kidsgptlive.service.port;

/** A model or web service did not do what we asked. */
public class ModelException extends RuntimeException {
    private final boolean contentFiltered;

    public ModelException(String message, boolean contentFiltered) {
        super(message);
        this.contentFiltered = contentFiltered;
    }

    public ModelException(String message, Throwable cause) {
        super(message, cause);
        this.contentFiltered = false;
    }

    /** True when the content filter refused the request, so trying again would not help. */
    public boolean contentFiltered() {
        return contentFiltered;
    }
}
