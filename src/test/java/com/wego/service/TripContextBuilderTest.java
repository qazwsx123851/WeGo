package com.wego.service;

import com.wego.entity.Activity;
import com.wego.entity.Place;
import com.wego.entity.Trip;
import com.wego.repository.ActivityRepository;
import com.wego.repository.PlaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What the assistant is told about a trip.
 */
@ExtendWith(MockitoExtension.class)
class TripContextBuilderTest {

    @Mock
    private ActivityRepository activityRepository;

    @Mock
    private PlaceRepository placeRepository;

    @InjectMocks
    private TripContextBuilder builder;

    private UUID tripId;
    private UUID userId;
    private Trip trip;

    @BeforeEach
    void setUp() {
        tripId = UUID.randomUUID();
        userId = UUID.randomUUID();

        trip = Trip.builder()
                .id(tripId)
                .title("東京五日遊")
                .description("日本旅行")
                .startDate(LocalDate.now().minusDays(2))
                .endDate(LocalDate.now().plusDays(2))
                .ownerId(userId)
                .build();
    }

    @Nested
    @DisplayName("Temporal context")
    class TemporalContext {

        @Test
        @DisplayName("should show trip progress with day count and time period")
        void shouldShowTripProgress() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(14, 0));

            assertThat(context).contains("第 3 天（共 5 天）");
            assertThat(context).contains("當前時段: 下午");
        }

        @Test
        @DisplayName("should show last day hint")
        void shouldShowLastDayHint() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(trip,
                    trip.getEndDate(), LocalTime.of(10, 0));

            assertThat(context).contains("最後一天");
            assertThat(context).contains("當前時段: 上午");
        }

        @Test
        @DisplayName("should show first day hint")
        void shouldShowFirstDayHint() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(trip,
                    trip.getStartDate(), LocalTime.of(8, 0));

            assertThat(context).contains("旅程首日");
            assertThat(context).contains("當前時段: 上午");
        }

        @Test
        @DisplayName("should show evening period")
        void shouldShowEveningPeriod() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(1), LocalTime.of(19, 0));

            assertThat(context).contains("當前時段: 傍晚/晚上");
        }

        @Test
        @DisplayName("should show days until start for future trip")
        void shouldShowDaysUntilStart() {
            Trip futureTrip = Trip.builder()
                    .id(tripId).title("未來旅行")
                    .startDate(LocalDate.now().plusDays(10))
                    .endDate(LocalDate.now().plusDays(15))
                    .ownerId(userId).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(futureTrip);

            assertThat(context).contains("尚未出發");
            assertThat(context).contains("天後開始");
        }

        @Test
        @DisplayName("should show days since end for past trip")
        void shouldShowDaysSinceEnd() {
            Trip pastTrip = Trip.builder()
                    .id(tripId).title("過去旅行")
                    .startDate(LocalDate.now().minusDays(10))
                    .endDate(LocalDate.now().minusDays(5))
                    .ownerId(userId).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(pastTrip);

            assertThat(context).contains("已結束");
            assertThat(context).contains("天前");
        }
    }

    @Nested
    @DisplayName("Schedule gap detection")
    class ScheduleGapDetection {

        @Test
        @DisplayName("should detect gap between activities with spatial anchors")
        void shouldDetectGapWithSpatialAnchors() {
            UUID placeId1 = UUID.randomUUID();
            UUID placeId2 = UUID.randomUUID();

            Activity a1 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(60).placeId(placeId1).build();
            Activity a2 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(14, 0)).durationMinutes(60).placeId(placeId2).build();

            Place p1 = Place.builder().id(placeId1).name("淺草寺").latitude(35.0).longitude(139.0).build();
            Place p2 = Place.builder().id(placeId2).name("東京鐵塔").latitude(35.0).longitude(139.0).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(a1, a2));
            when(placeRepository.findAllById(any())).thenReturn(List.of(p1, p2));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            assertThat(context).contains("空檔提示");
            assertThat(context).contains("10:00-14:00");
            assertThat(context).contains("淺草寺 → 東京鐵塔之間");
        }

        @Test
        @DisplayName("should mark large gaps over 3 hours")
        void shouldMarkLargeGaps() {
            UUID placeId1 = UUID.randomUUID();

            Activity a1 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(60).placeId(placeId1).build();

            Place p1 = Place.builder().id(placeId1).name("淺草寺").latitude(35.0).longitude(139.0).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(a1));
            when(placeRepository.findAllById(any())).thenReturn(List.of(p1));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            // Gap after 10:00 to 21:00 = 11 hours, definitely > 3h
            assertThat(context).contains("超過3小時");
            assertThat(context).contains("淺草寺之後");
        }

        @Test
        @DisplayName("should detect empty day")
        void shouldDetectEmptyDay() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            assertThat(context).contains("今天整天尚無活動安排");
        }

        @Test
        @DisplayName("should not show gaps when schedule is full")
        void shouldNotShowGapsWhenFull() {
            UUID placeId1 = UUID.randomUUID();
            // Activity spans 09:00-20:00 (no gap >= 2h before 21:00)
            Activity a1 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(660).placeId(placeId1).build();

            Place p1 = Place.builder().id(placeId1).name("All day").latitude(35.0).longitude(139.0).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(a1));
            when(placeRepository.findAllById(any())).thenReturn(List.of(p1));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            assertThat(context).doesNotContain("空檔提示");
        }

        @Test
        @DisplayName("should handle overlapping activities without false gaps")
        void shouldHandleOverlappingActivities() {
            UUID placeId1 = UUID.randomUUID();
            UUID placeId2 = UUID.randomUUID();

            // Activity A: 09:00-11:00, Activity B: 10:00-12:00 (overlap)
            Activity a1 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(120).placeId(placeId1).build();
            Activity a2 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(10, 0)).durationMinutes(120).placeId(placeId2).build();

            Place p1 = Place.builder().id(placeId1).name("A").latitude(35.0).longitude(139.0).build();
            Place p2 = Place.builder().id(placeId2).name("B").latitude(35.0).longitude(139.0).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(a1, a2));
            when(placeRepository.findAllById(any())).thenReturn(List.of(p1, p2));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            // Overlapping → negative gap → no gap between them
            assertThat(context).doesNotContain("A → B之間");
        }

        @Test
        @DisplayName("should handle activities without duration using default 60 min")
        void shouldHandleActivitiesWithoutDuration() {
            UUID placeId1 = UUID.randomUUID();
            UUID placeId2 = UUID.randomUUID();

            // Activity without duration at 09:00, next at 14:00
            Activity a1 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).placeId(placeId1).build();
            Activity a2 = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(14, 0)).durationMinutes(60).placeId(placeId2).build();

            Place p1 = Place.builder().id(placeId1).name("淺草寺").latitude(35.0).longitude(139.0).build();
            Place p2 = Place.builder().id(placeId2).name("東京鐵塔").latitude(35.0).longitude(139.0).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(a1, a2));
            when(placeRepository.findAllById(any())).thenReturn(List.of(p1, p2));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            // Default 60 min → a1 ends at 10:00, gap 10:00-14:00 = 4h
            assertThat(context).contains("空檔提示");
            assertThat(context).contains("10:00-14:00");
            assertThat(context).contains("淺草寺 → 東京鐵塔之間");
        }

        @Test
        @DisplayName("should not detect gaps for future trips")
        void shouldNotDetectGapsForFutureTrips() {
            Trip futureTrip = Trip.builder()
                    .id(tripId).title("未來旅行")
                    .startDate(LocalDate.now().plusDays(10))
                    .endDate(LocalDate.now().plusDays(15))
                    .ownerId(userId).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            String context = builder.build(futureTrip);

            assertThat(context).doesNotContain("空檔提示");
        }
    }

    @Nested
    @DisplayName("Compact activity format")
    class CompactActivityFormat {

        @Test
        @DisplayName("should use geo: URI coordinates instead of address")
        void shouldUseGeoCoordinates() {
            UUID placeId = UUID.randomUUID();
            Activity activity = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(120).placeId(placeId).build();
            Place place = Place.builder().id(placeId).name("淺草寺")
                    .address("東京都台東區淺草2-3-1")
                    .latitude(35.7148).longitude(139.7967).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(activity));
            when(placeRepository.findAllById(any())).thenReturn(List.of(place));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            assertThat(context).contains("淺草寺");
            assertThat(context).contains("geo:35.7148,139.7967");
            assertThat(context).doesNotContain("東京都台東區淺草2-3-1");
        }

        @Test
        @DisplayName("should include time range instead of duration")
        void shouldIncludeTimeRange() {
            UUID placeId = UUID.randomUUID();
            Activity activity = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(120).placeId(placeId).build();
            Place place = Place.builder().id(placeId).name("淺草寺")
                    .latitude(35.7148).longitude(139.7967).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(activity));
            when(placeRepository.findAllById(any())).thenReturn(List.of(place));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            assertThat(context).contains("09:00-11:00");
            assertThat(context).doesNotContain("120分鐘");
        }

        @Test
        @DisplayName("should mark today with star")
        void shouldMarkTodayWithStar() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());

            // Day 3 is today (trip started 2 days ago)
            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            // No activities so no day header with star, but verify temporal context
            assertThat(context).contains("第 3 天（共 5 天）");
        }

        @Test
        @DisplayName("should include category when present")
        void shouldIncludeCategory() {
            UUID placeId = UUID.randomUUID();
            Activity activity = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(60).placeId(placeId).build();
            Place place = Place.builder().id(placeId).name("淺草寺")
                    .latitude(35.7148).longitude(139.7967).category("temple").build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(activity));
            when(placeRepository.findAllById(any())).thenReturn(List.of(place));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            assertThat(context).contains("[temple]");
        }

        @Test
        @DisplayName("should mark today day header with star")
        void shouldMarkTodayDayHeader() {
            UUID placeId = UUID.randomUUID();
            Activity activity = Activity.builder().tripId(tripId).day(3)
                    .startTime(LocalTime.of(9, 0)).durationMinutes(60).placeId(placeId).build();
            Place place = Place.builder().id(placeId).name("淺草寺")
                    .latitude(35.7148).longitude(139.7967).build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(activity));
            when(placeRepository.findAllById(any())).thenReturn(List.of(place));

            String context = builder.build(trip,
                    trip.getStartDate().plusDays(2), LocalTime.of(10, 0));

            assertThat(context).contains("★今天");
        }
    }

    @Nested
    @DisplayName("Trip context edge cases")
    class TripContextEdgeCases {

        @Test
        @DisplayName("should still include activities when today is outside trip range")
        void shouldIncludeActivitiesEvenWhenOutOfRange() {
            Trip futureTrip = Trip.builder()
                    .id(tripId)
                    .title("未來旅行")
                    .startDate(LocalDate.now().plusDays(10))
                    .endDate(LocalDate.now().plusDays(15))
                    .ownerId(userId)
                    .build();

            UUID placeId = UUID.randomUUID();
            Activity activity = Activity.builder()
                    .tripId(tripId)
                    .day(1)
                    .startTime(LocalTime.of(10, 0))
                    .durationMinutes(90)
                    .placeId(placeId)
                    .build();

            Place place = Place.builder()
                    .id(placeId)
                    .name("富士山")
                    .latitude(35.3606)
                    .longitude(138.7274)
                    .build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(activity));
            when(placeRepository.findAllById(List.of(placeId)))
                    .thenReturn(List.of(place));

            String context = builder.build(futureTrip);

            assertThat(context).contains("尚未出發");
            assertThat(context).contains("富士山");
            assertThat(context).contains("各日行程");
        }
    }
}
