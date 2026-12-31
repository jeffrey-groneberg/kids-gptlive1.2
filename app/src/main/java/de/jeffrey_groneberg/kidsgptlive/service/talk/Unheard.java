package de.jeffrey_groneberg.kidsgptlive.service.talk;

/**
 * Notices that somebody speaks to the assistant, but not a single word is understood. A small child does not know what is wrong then: it
 * talks again and again, and nothing happens. So it has to be told, but only once until somebody is understood again, because it can also be
 * a television.
 */
final class Unheard {
    /** A cough is shorter. */
    private static final long LONG_ENOUGH = 700;
    /** By then every speech recognition has written down what it has understood. */
    private static final long RECOGNITION_TAKES = 3500;
    /** Everybody is misunderstood once. */
    private static final int ATTEMPTS = 2;

    private long spokeAt;
    private int attempts;
    private boolean told;

    void understood() {
        spokeAt = 0;
        attempts = 0;
        told = false;
    }

    /**
     * Has to be asked all the time.
     *
     * @param voiceLasts how long somebody has been speaking, or 0 if nobody does
     * @param busy       the assistant speaks or does something, so what is heard is perhaps not meant for it
     * @return true if the person should be told now
     */
    boolean shouldBeTold(long voiceLasts, boolean busy, long now) {
        if (busy) {
            spokeAt = 0;
        } else if (voiceLasts >= LONG_ENOUGH) {
            spokeAt = now;
        } else if (spokeAt > 0 && now - spokeAt > RECOGNITION_TAKES) {
            spokeAt = 0;
            attempts++;
            if (attempts >= ATTEMPTS && !told) {
                told = true;
                return true;
            }
        }
        return false;
    }
}
