package de.jeffrey_groneberg.kidsgptlive.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.model.Purpose;

/**
 * What the assistant costs, in cents.
 *
 * @param limit    for one day, or 0 if there is none
 * @param offToday today the limit does not count
 * @param days     the last days, the newest one is today
 */
public record UsageDto(int limit, boolean offToday, double thisMonth, List<DayDto> days) {
    /** @param cents for each purpose for which something was spent */
    public record DayDto(LocalDate date, Map<Purpose, Double> cents) {
    }
}
