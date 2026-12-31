package de.jeffrey_groneberg.kidsgptlive.service.port;

/** Rates how harmful texts and pictures are. */
public interface ContentRating {
    /** Severity from 0 (harmless) to 7 (severe) in each category. */
    record Harm(int hate, int sexual, int violence, int selfHarm) {
    }

    /** @throws ModelException when the text could not be rated */
    Harm rateText(String text);

    /** @throws ModelException when the picture could not be rated */
    Harm ratePicture(byte[] picture);
}
