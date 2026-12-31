package de.jeffrey_groneberg.kidsgptlive.model;

/**
 * How much of the daily limit is left.
 *
 * @param spent cents that were spent today
 * @param limit cents that may be spent on one day, or 0 if there is no limit
 */
public record Budget(double spent, int limit) {
    private static final double NEARLY = 0.85;

    public boolean isUsedUp() {
        return limit > 0 && spent >= limit;
    }

    /** There is only enough for one or two more questions. */
    public boolean isNearlyUsedUp() {
        return limit > 0 && spent >= limit * NEARLY;
    }
}
