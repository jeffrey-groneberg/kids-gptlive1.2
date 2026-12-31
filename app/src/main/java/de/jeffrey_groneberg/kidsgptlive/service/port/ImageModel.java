package de.jeffrey_groneberg.kidsgptlive.service.port;

/** Turns descriptions into PNG pictures. Every call takes several seconds and costs money. */
public interface ImageModel {
    /** Paints a square picture. */
    byte[] paint(String description);

    /** Paints a single object without a background. */
    byte[] paintCutOut(String description);
}
