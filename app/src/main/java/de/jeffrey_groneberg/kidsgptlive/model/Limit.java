package de.jeffrey_groneberg.kidsgptlive.model;

/**
 * What the parents have decided about the costs of a day.
 *
 * @param cents    for every day, or 0 for no limit
 * @param offToday there is no limit until midnight. Tomorrow it is back by itself
 */
public record Limit(int cents, boolean offToday) {
    /** What counts at the moment, or 0 if nothing does. */
    public int now() {
        return offToday ? 0 : cents;
    }
}
