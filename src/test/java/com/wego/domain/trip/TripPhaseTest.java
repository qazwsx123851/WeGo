package com.wego.domain.trip;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("TripPhase")
class TripPhaseTest {

    private static final LocalDate START = LocalDate.of(2026, 4, 10);
    private static final LocalDate END = LocalDate.of(2026, 4, 13);

    @Test
    @DisplayName("the day before the first day is BEFORE")
    void of_dayBeforeStart_shouldBeBefore() {
        assertThat(TripPhase.of(START, END, START.minusDays(1))).isEqualTo(TripPhase.BEFORE);
    }

    @Test
    @DisplayName("the first day is DURING")
    void of_firstDay_shouldBeDuring() {
        assertThat(TripPhase.of(START, END, START)).isEqualTo(TripPhase.DURING);
    }

    @Test
    @DisplayName("a day in the middle is DURING")
    void of_middleDay_shouldBeDuring() {
        assertThat(TripPhase.of(START, END, START.plusDays(2))).isEqualTo(TripPhase.DURING);
    }

    @Test
    @DisplayName("the last day is DURING")
    void of_lastDay_shouldBeDuring() {
        assertThat(TripPhase.of(START, END, END)).isEqualTo(TripPhase.DURING);
    }

    @Test
    @DisplayName("the day after the last day is AFTER")
    void of_dayAfterEnd_shouldBeAfter() {
        assertThat(TripPhase.of(START, END, END.plusDays(1))).isEqualTo(TripPhase.AFTER);
    }

    @Test
    @DisplayName("a one-day trip is DURING on that day only")
    void of_oneDayTrip_shouldBeDuringThatDayOnly() {
        assertThat(TripPhase.of(START, START, START.minusDays(1))).isEqualTo(TripPhase.BEFORE);
        assertThat(TripPhase.of(START, START, START)).isEqualTo(TripPhase.DURING);
        assertThat(TripPhase.of(START, START, START.plusDays(1))).isEqualTo(TripPhase.AFTER);
    }

    @Test
    @DisplayName("a trip without a last day counts as one day")
    void of_noEndDate_shouldCountAsOneDay() {
        assertThat(TripPhase.of(START, null, START)).isEqualTo(TripPhase.DURING);
        assertThat(TripPhase.of(START, null, START.plusDays(1))).isEqualTo(TripPhase.AFTER);
    }

    @Test
    @DisplayName("a trip without a first day is BEFORE")
    void of_noStartDate_shouldBeBefore() {
        assertThat(TripPhase.of(null, null, START)).isEqualTo(TripPhase.BEFORE);
        assertThat(TripPhase.of(null, END, END.plusDays(5))).isEqualTo(TripPhase.BEFORE);
    }
}
