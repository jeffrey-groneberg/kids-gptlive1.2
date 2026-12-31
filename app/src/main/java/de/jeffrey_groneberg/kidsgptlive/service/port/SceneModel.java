package de.jeffrey_groneberg.kidsgptlive.service.port;

import java.util.Optional;

/** Invents scenes that explain something. Its answer arrives line by line, so the first things are visible early. */
public interface SceneModel {
    /** Receives the answer while it is being written. */
    interface Reader {
        /** @return false when no more lines are needed; then the model is stopped */
        boolean line(String line);

        /** Asked once at the end: what the model has to correct, or empty. */
        Optional<String> criticism();
    }

    /**
     * @param rules the long part. It is the same in every home, so a service that remembers it has to learn it only once for all of them
     * @param home  what is different, for example the size of the display
     */
    record Instructions(String rules, String home) {
    }

    /** QUICK begins after about two seconds. THOROUGH explains clearly better, but needs some seconds more. */
    enum Thinking { QUICK, THOROUGH }

    /**
     * Returns when the last line has arrived, also those of the correction.
     *
     * @throws ModelException when the model gives no answer
     */
    void invent(Instructions instructions, String request, Thinking thinking, Reader reader);
}
