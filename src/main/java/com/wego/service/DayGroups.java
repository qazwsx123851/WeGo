package com.wego.service;

import com.wego.util.DateText;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * A list shown under the days its items belong to: the newest day first, and what has
 * no day at the end under 「沒有日期」.
 */
final class DayGroups {

    static final String NO_DATE = "沒有日期";

    private DayGroups() {
    }

    /**
     * @contract
     *   - pre: items, dayOf, group != null; today may be null
     *   - post: one group per day that has items, newest day first; then one for the items
     *           without a day, if there are any
     *   - post: within a group the items keep the order they came in
     *
     * @param dayOf the day an item belongs to, or null
     * @param group makes a group from its heading and its items
     */
    static <T, G> List<G> of(Collection<T> items, Function<T, LocalDate> dayOf, LocalDate today,
                             BiFunction<String, List<T>, G> group) {
        Map<LocalDate, List<T>> byDay = new TreeMap<>(Comparator.reverseOrder());
        List<T> undated = new ArrayList<>();
        for (T item : items) {
            LocalDate day = dayOf.apply(item);
            if (day != null) {
                byDay.computeIfAbsent(day, key -> new ArrayList<>()).add(item);
            } else {
                undated.add(item);
            }
        }
        List<G> groups = new ArrayList<>();
        byDay.forEach((day, list) -> groups.add(group.apply(heading(day, today), list)));
        if (!undated.isEmpty()) {
            groups.add(group.apply(NO_DATE, undated));
        }
        return List.copyOf(groups);
    }

    /**
     * @contract
     *   - pre: day != null; today may be null
     *   - post: 「04/10 週五」; with the year in front when day is not in today's year
     */
    static String heading(LocalDate day, LocalDate today) {
        boolean anotherYear = today != null && day.getYear() != today.getYear();
        return (anotherYear ? DateText.fullDay(day) : DateText.day(day)) + " " + DateText.weekday(day);
    }
}
