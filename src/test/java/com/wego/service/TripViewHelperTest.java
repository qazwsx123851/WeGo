package com.wego.service;

import com.wego.domain.trip.TripPhase;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.TripResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for TripViewHelper.
 * Tests view-preparation logic extracted from controllers.
 */
class TripViewHelperTest {

    private final TripViewHelper tripViewHelper = new TripViewHelper();

    @Nested
    @DisplayName("greetingAt")
    class GreetingAt {

        @Test
        @DisplayName("morning until noon")
        void greetingAt_morning_shouldBeGoodMorning() {
            assertThat(tripViewHelper.greetingAt(LocalTime.of(0, 0))).isEqualTo("早安");
            assertThat(tripViewHelper.greetingAt(LocalTime.of(11, 59))).isEqualTo("早安");
        }

        @Test
        @DisplayName("afternoon from noon until six")
        void greetingAt_afternoon_shouldBeGoodAfternoon() {
            assertThat(tripViewHelper.greetingAt(LocalTime.of(12, 0))).isEqualTo("午安");
            assertThat(tripViewHelper.greetingAt(LocalTime.of(17, 59))).isEqualTo("午安");
        }

        @Test
        @DisplayName("evening from six")
        void greetingAt_evening_shouldBeGoodEvening() {
            assertThat(tripViewHelper.greetingAt(LocalTime.of(18, 0))).isEqualTo("晚安");
            assertThat(tripViewHelper.greetingAt(LocalTime.of(23, 59))).isEqualTo("晚安");
        }
    }

    @Nested
    @DisplayName("getWeatherFallbackCoordinates")
    class GetWeatherFallbackCoordinates {

        @Test
        @DisplayName("should return default Taipei coordinates when no activities")
        void getWeatherFallbackCoordinates_noActivities_shouldReturnDefault() {
            TripResponse trip = TripResponse.builder()
                    .startDate(LocalDate.now())
                    .build();

            TripViewHelper.WeatherCoordinates result =
                    tripViewHelper.getWeatherFallbackCoordinates(List.of(), trip);

            assertThat(result.latitude()).isEqualTo(25.0339);
            assertThat(result.longitude()).isEqualTo(121.5645);
        }

        @Test
        @DisplayName("should use today's activity coordinates when available")
        void getWeatherFallbackCoordinates_todayActivity_shouldUseTodayCoords() {
            TripResponse trip = TripResponse.builder()
                    .startDate(LocalDate.now())
                    .build();

            PlaceResponse place = PlaceResponse.builder()
                    .latitude(35.6762)
                    .longitude(139.6503)
                    .build();

            ActivityResponse activity = ActivityResponse.builder()
                    .day(1)
                    .sortOrder(1)
                    .place(place)
                    .build();

            TripViewHelper.WeatherCoordinates result =
                    tripViewHelper.getWeatherFallbackCoordinates(List.of(activity), trip);

            assertThat(result.latitude()).isEqualTo(35.6762);
            assertThat(result.longitude()).isEqualTo(139.6503);
        }

        @Test
        @DisplayName("should fallback to any activity when no today activity")
        void getWeatherFallbackCoordinates_noTodayActivity_shouldUseAny() {
            TripResponse trip = TripResponse.builder()
                    .startDate(LocalDate.now().minusDays(5))
                    .build();

            PlaceResponse place = PlaceResponse.builder()
                    .latitude(34.6937)
                    .longitude(135.5023)
                    .build();

            // Day 1 activity (5 days ago, not today)
            ActivityResponse activity = ActivityResponse.builder()
                    .day(1)
                    .sortOrder(1)
                    .place(place)
                    .build();

            TripViewHelper.WeatherCoordinates result =
                    tripViewHelper.getWeatherFallbackCoordinates(List.of(activity), trip);

            assertThat(result.latitude()).isEqualTo(34.6937);
            assertThat(result.longitude()).isEqualTo(135.5023);
        }

        @Test
        @DisplayName("should skip activities with zero coordinates")
        void getWeatherFallbackCoordinates_zeroCoords_shouldSkip() {
            TripResponse trip = TripResponse.builder()
                    .startDate(LocalDate.now())
                    .build();

            PlaceResponse zeroPlace = PlaceResponse.builder()
                    .latitude(0)
                    .longitude(0)
                    .build();

            ActivityResponse activity = ActivityResponse.builder()
                    .day(1)
                    .sortOrder(1)
                    .place(zeroPlace)
                    .build();

            TripViewHelper.WeatherCoordinates result =
                    tripViewHelper.getWeatherFallbackCoordinates(List.of(activity), trip);

            // Should return default since zero coords are skipped
            assertThat(result.latitude()).isEqualTo(25.0339);
            assertThat(result.longitude()).isEqualTo(121.5645);
        }

        @Test
        @DisplayName("should skip activities with null place")
        void getWeatherFallbackCoordinates_nullPlace_shouldSkip() {
            TripResponse trip = TripResponse.builder()
                    .startDate(LocalDate.now())
                    .build();

            ActivityResponse activity = ActivityResponse.builder()
                    .day(1)
                    .sortOrder(1)
                    .place(null)
                    .build();

            TripViewHelper.WeatherCoordinates result =
                    tripViewHelper.getWeatherFallbackCoordinates(List.of(activity), trip);

            assertThat(result.latitude()).isEqualTo(25.0339);
            assertThat(result.longitude()).isEqualTo(121.5645);
        }
    }

    @Nested
    @DisplayName("phaseOf")
    class PhaseOf {

        private final TripResponse trip = TripResponse.builder()
                .startDate(LocalDate.of(2026, 4, 10))
                .endDate(LocalDate.of(2026, 4, 13))
                .build();

        @Test
        @DisplayName("before the first day: not started")
        void beforeTheFirstDay() {
            assertThat(tripViewHelper.phaseOf(trip, LocalDate.of(2026, 4, 9))).isEqualTo(TripPhase.BEFORE);
        }

        @Test
        @DisplayName("the first day and the last day are both part of the trip")
        void firstAndLastDay() {
            assertThat(tripViewHelper.phaseOf(trip, LocalDate.of(2026, 4, 10))).isEqualTo(TripPhase.DURING);
            assertThat(tripViewHelper.phaseOf(trip, LocalDate.of(2026, 4, 13))).isEqualTo(TripPhase.DURING);
        }

        @Test
        @DisplayName("after the last day: over")
        void afterTheLastDay() {
            assertThat(tripViewHelper.phaseOf(trip, LocalDate.of(2026, 4, 14))).isEqualTo(TripPhase.AFTER);
        }

    }
}
