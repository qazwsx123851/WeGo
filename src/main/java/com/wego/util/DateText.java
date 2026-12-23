package com.wego.util;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;

/**
 * How a date or a time is written on a page.
 *
 * Every page writes them the same way; this is where that way is kept.
 *
 * @contract
 *   - invariant: the text does not depend on the server's locale or time zone: a moment
 *                is first brought to the reader's zone by whoever calls
 */
public final class DateText {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM/dd");
    private static final DateTimeFormatter FULL_DAY = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final String WEEKDAYS = "一二三四五六日";

    private DateText() {
    }

    /**
     * @contract
     *   - pre: when has a month and a day
     *   - post: 「04/10」
     */
    public static String day(TemporalAccessor when) {
        return DAY.format(when);
    }

    /**
     * @contract
     *   - pre: when has a year, a month and a day
     *   - post: 「2026/04/10」
     */
    public static String fullDay(TemporalAccessor when) {
        return FULL_DAY.format(when);
    }

    /**
     * @contract
     *   - pre: when has an hour and a minute
     *   - post: 「09:05」, on the 24-hour clock
     */
    public static String time(TemporalAccessor when) {
        return TIME.format(when);
    }

    /**
     * @contract
     *   - pre: day != null
     *   - post: 「週五」
     */
    public static String weekday(LocalDate day) {
        return "週" + weekdayCharacter(day);
    }

    /**
     * @contract
     *   - pre: day != null
     *   - post: 「五」: one of 一二三四五六日
     */
    public static char weekdayCharacter(LocalDate day) {
        return WEEKDAYS.charAt(day.getDayOfWeek().getValue() - 1);
    }

    /**
     * @contract
     *   - pre: day != null
     *   - post: 「04/10 週五」
     */
    public static String dayAndWeekday(LocalDate day) {
        return day(day) + " " + weekday(day);
    }
}
