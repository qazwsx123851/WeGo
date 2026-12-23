package com.wego.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("DateText: how a date or a time is written on a page")
class DateTextTest {

    private static final LocalDate FRIDAY = LocalDate.of(2026, 4, 10);

    @Test
    @DisplayName("a day is month/day with leading zeros; with the year when asked")
    void day() {
        assertThat(DateText.day(FRIDAY)).isEqualTo("04/10");
        assertThat(DateText.fullDay(FRIDAY)).isEqualTo("2026/04/10");
        assertThat(DateText.day(LocalDateTime.of(2026, 12, 4, 23, 59))).isEqualTo("12/04");
    }

    @Test
    @DisplayName("a time is on the 24-hour clock")
    void time() {
        assertThat(DateText.time(LocalTime.of(9, 5))).isEqualTo("09:05");
        assertThat(DateText.time(LocalTime.of(22, 30))).isEqualTo("22:30");
    }

    @Test
    @DisplayName("a moment is written in the zone it was brought to")
    void zoned() {
        Instant moment = Instant.parse("2026-11-29T13:30:00Z");

        assertThat(DateText.day(moment.atZone(ZoneId.of("Asia/Taipei")))).isEqualTo("11/29");
        assertThat(DateText.time(moment.atZone(ZoneId.of("Asia/Taipei")))).isEqualTo("21:30");
        assertThat(DateText.day(moment.atZone(ZoneId.of("Pacific/Auckland")))).isEqualTo("11/30");
    }

    @Test
    @DisplayName("the weekday is 週一 to 週日, whatever the server's locale")
    void weekday() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.US);
            assertThat(DateText.weekday(LocalDate.of(2026, 4, 6))).isEqualTo("週一");
            assertThat(DateText.weekday(FRIDAY)).isEqualTo("週五");
            assertThat(DateText.weekday(LocalDate.of(2026, 4, 12))).isEqualTo("週日");
            assertThat(DateText.weekdayCharacter(LocalDate.of(2026, 4, 11))).isEqualTo('六');
            assertThat(DateText.dayAndWeekday(FRIDAY)).isEqualTo("04/10 週五");
        } finally {
            Locale.setDefault(before);
        }
    }
}
