package de.jeffrey_groneberg.kidsgptlive.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.model.Budget;
import de.jeffrey_groneberg.kidsgptlive.model.Limit;
import de.jeffrey_groneberg.kidsgptlive.model.Purpose;

/** What the assistant costs, and how much it may cost. */
public interface UsageService {
    /** @param cents for each purpose for which something was spent */
    record Day(LocalDate date, Map<Purpose, Double> cents) {
    }

    /**
     * The last days, the newest one is today. Days without any talk are also in the list.
     *
     * @param count how many days
     */
    List<Day> days(int count);

    /** Everything since the first day of this month. */
    double thisMonth();

    Budget budget();

    Limit limit();

    /** @param cents for one day, or 0 for no limit. It counts at once, also in a running talk */
    void limit(int cents);

    /** Today is an exception: there is no limit until midnight. Or the exception is over after all. */
    void limitOffToday(boolean off);
}
