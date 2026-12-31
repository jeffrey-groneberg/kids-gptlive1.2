package de.jeffrey_groneberg.kidsgptlive.service;

import java.time.Duration;
import java.util.Optional;

/** Protects the parent area and the profiles of adults with a PIN. */
public interface ParentAccessService {
    /** How long the parent area stays open after the PIN was entered. */
    Duration OPEN_FOR = Duration.ofMinutes(15);

    boolean pinChosen();

    /** Sets a new PIN of 4 to 8 digits and closes the parent area everywhere. */
    void choosePin(String pin);

    /** Returns a token when the PIN is right. After several mistakes nobody can try for a few minutes. */
    Optional<String> open(String pin);

    /** True while nobody can try because of too many mistakes. */
    boolean paused();

    /** True when this token was handed out and is still valid. */
    boolean isOpen(String token);

    void close(String token);
}
