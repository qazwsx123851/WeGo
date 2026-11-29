package com.wego.domain.trip;

import java.time.LocalDate;

/**
 * Where a trip is in time for the person looking at it: not started yet, under way, or over.
 *
 * The trip overview shows different things in each phase, the trip list groups by it, and
 * a trip card places its plane by it (docs/ui-design-guide.md, sections 5 and 6.3).
 */
public enum TripPhase {

    /** Before the first day. */
    BEFORE,

    /** From the first day to the last day, both included. */
    DURING,

    /** After the last day. */
    AFTER;

    /**
     * Tells the phase of a trip on a given day.
     *
     * @contract
     *   - pre: today != null
     *   - post: BEFORE when the trip has no first day yet (nothing to be "during")
     *   - post: DURING on the first day and on the last day
     *   - post: a trip without a last day is treated as a one-day trip
     *
     * @param startDate the trip's first day, may be null
     * @param endDate the trip's last day, may be null
     * @param today the day it is for the person looking
     * @return the phase
     */
    public static TripPhase of(LocalDate startDate, LocalDate endDate, LocalDate today) {
        if (startDate == null || today.isBefore(startDate)) {
            return BEFORE;
        }
        LocalDate lastDay = endDate != null ? endDate : startDate;
        return today.isAfter(lastDay) ? AFTER : DURING;
    }
}
