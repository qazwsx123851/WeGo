package com.wego.service;

import com.wego.domain.geo.GeoUtils;
import com.wego.dto.response.DirectionResult;
import com.wego.dto.response.TransportCalculationResult;
import com.wego.entity.Activity;
import com.wego.entity.Place;
import com.wego.entity.TransportMode;
import com.wego.entity.TransportSource;
import com.wego.entity.TransportWarning;
import com.wego.repository.ActivityRepository;
import com.wego.repository.PlaceRepository;
import com.wego.service.external.GoogleMapsClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import com.wego.dto.response.RecalculationResult;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.stream.Collectors;

/**
 * Service for calculating transport information between activities.
 *
 * Calculates travel duration and distance using Google Maps Directions API,
 * with fallback to Haversine formula when API is unavailable.
 * Tracks calculation source and determines appropriate warnings.
 *
 * @contract
 *   - All calculations are based on Place coordinates
 *   - Falls back to Haversine distance if Google API fails
 *   - First activity of each day has null transport info (no previous activity)
 *   - Tracks source (GOOGLE_API, HAVERSINE, MANUAL, NOT_APPLICABLE)
 *   - Determines warnings based on distance and mode thresholds
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransportCalculationService {

    // Warning thresholds (meters)
    private static final double WALKING_WARNING_THRESHOLD_METERS = 5_000;      // 5 km
    private static final double BICYCLING_WARNING_THRESHOLD_METERS = 30_000;   // 30 km
    private static final double LONG_DISTANCE_WARNING_THRESHOLD_METERS = 100_000; // 100 km


    private final GoogleMapsClient googleMapsClient;
    private final PlaceRepository placeRepository;
    private final ActivityRepository activityRepository;

    /** Waits between two calls to the directions service; a test replaces it so it need not wait. */
    private LongConsumer pause = TransportCalculationService::sleep;
    private static final long PAUSE_BETWEEN_CALLS_MILLIS = 100;

    void setPause(LongConsumer pause) {
        this.pause = pause;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** What working out one leg — from the stop before to a stop — came to. */
    private enum Leg { NOTHING_TO_WORK_OUT, KEPT_AS_TYPED, FROM_THE_SERVICE, ESTIMATED }

    /** How the distance and time between two places are found. */
    @FunctionalInterface
    private interface Between {
        TransportCalculationResult of(Place from, Place to, TransportMode mode);
    }

    /**
     * Works out how one gets to a stop from the stop before it on the same day.
     *
     * @contract
     *   - pre: activity carries its trip, day and position
     *   - post: the activity's duration, distance, source and warning are set as
     *           {@link #workOutLeg} says; nothing is saved
     *
     * @param activity The activity to calculate transport for, may be null
     * @return the same activity
     */
    public Activity calculateTransportFromPrevious(Activity activity) {
        if (activity == null) {
            return null;
        }
        Activity previous = stopBefore(activity);
        workOutLeg(previous, activity, placesOf(previous == null ? List.of(activity) : List.of(previous, activity)),
                this::askTheService);
        return activity;
    }

    /** The stop of the same day that comes just before, or null for the first of the day. */
    private Activity stopBefore(Activity activity) {
        return activityRepository.findByTripIdAndDayOrderBySortOrderAsc(activity.getTripId(), activity.getDay()).stream()
                .filter(other -> other.getSortOrder() < activity.getSortOrder())
                .reduce((earlier, later) -> later)
                .orElse(null);
    }

    /**
     * One leg: the one rule for every way of recalculating.
     *
     * @contract
     *   - post: the first stop of a day, a stop whose mode is "not calculated", a stop
     *           without a place or whose places have no usable coordinates: no duration,
     *           no distance, source NOT_APPLICABLE
     *   - post: a mode that cannot be calculated (flight, high-speed rail): the duration
     *           someone typed is kept as it is; with none typed there is none, and none
     *           is estimated
     *   - post: otherwise what `between` finds
     */
    private Leg workOutLeg(Activity previous, Activity current, Map<UUID, Place> places, Between between) {
        TransportMode mode = current.getTransportMode() != null ? current.getTransportMode() : TransportMode.WALKING;
        if (previous == null || mode == TransportMode.NOT_CALCULATED) {
            return nothingToWorkOut(current);
        }
        if (!mode.supportsAutoCalculation()) {
            boolean typed = current.getTransportSource() == TransportSource.MANUAL
                    && current.getTransportDurationMinutes() != null;
            return typed ? Leg.KEPT_AS_TYPED : nothingToWorkOut(current);
        }
        Place from = places.get(previous.getPlaceId());
        Place to = places.get(current.getPlaceId());
        if (!hasValidCoordinates(from) || !hasValidCoordinates(to)) {
            return nothingToWorkOut(current);
        }

        TransportCalculationResult result = between.of(from, to, mode);
        applyResultToActivity(current, result);
        return result.getSource() == TransportSource.GOOGLE_API ? Leg.FROM_THE_SERVICE : Leg.ESTIMATED;
    }

    private Leg nothingToWorkOut(Activity activity) {
        activity.setTransportDurationMinutes(null);
        activity.setTransportDistanceMeters(null);
        activity.setTransportSource(TransportSource.NOT_APPLICABLE);
        activity.setTransportWarning(TransportWarning.NONE);
        return Leg.NOTHING_TO_WORK_OUT;
    }

    private Map<UUID, Place> placesOf(List<Activity> activities) {
        List<UUID> placeIds = activities.stream()
                .map(Activity::getPlaceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (placeIds.isEmpty()) {
            return Map.of();
        }
        return placeRepository.findAllById(placeIds).stream()
                .collect(Collectors.toMap(Place::getId, Function.identity()));
    }

    /** Calls `leg` with each stop and the stop before it on the same day (null for the first). */
    private static void forEachLeg(List<Activity> activities, BiConsumer<Activity, Activity> leg) {
        activities.stream().collect(Collectors.groupingBy(Activity::getDay)).values().forEach(day -> {
            day.sort(Comparator.comparingInt(Activity::getSortOrder));
            Activity previous = null;
            for (Activity current : day) {
                leg.accept(previous, current);
                previous = current;
            }
        });
    }

    private TransportCalculationResult askTheService(Place from, Place to, TransportMode mode) {
        return calculateTransportWithWarnings(
                from.getLatitude(), from.getLongitude(), to.getLatitude(), to.getLongitude(), mode);
    }

    /** The straight line between two places and how long it takes at the mode's usual speed. */
    private TransportCalculationResult estimate(double originLat, double originLng, double destLat, double destLng,
                                                TransportMode mode) {
        double distanceMeters = calculateDistanceMeters(originLat, originLng, destLat, destLng);
        return result(distanceMeters, estimateDurationSeconds(distanceMeters, mode), mode, TransportSource.HAVERSINE);
    }

    private TransportCalculationResult result(double distanceMeters, int durationSeconds, TransportMode mode,
                                              TransportSource source) {
        return TransportCalculationResult.builder()
                .distanceMeters((int) distanceMeters)
                .durationMinutes(durationSeconds / 60)
                .distanceText(formatDistance(distanceMeters))
                .durationText(formatDuration(durationSeconds))
                .transportMode(mode)
                .source(source)
                .warning(determineWarning(distanceMeters, mode, source))
                .build();
    }

    /**
     * Calculates transport with full warning and source tracking.
     *
     * @contract
     *   - pre: valid coordinates
     *   - post: returns TransportCalculationResult with source and warning set
     *
     * @param originLat Origin latitude
     * @param originLng Origin longitude
     * @param destLat Destination latitude
     * @param destLng Destination longitude
     * @param mode Transport mode
     * @return Calculation result with source and warning
     */
    public TransportCalculationResult calculateTransportWithWarnings(
            double originLat, double originLng,
            double destLat, double destLng,
            TransportMode mode) {

        // Handle modes that don't support auto-calculation (FLIGHT, HIGH_SPEED_RAIL)
        // These modes require manual input - do NOT use Haversine estimation
        if (!mode.supportsAutoCalculation()) {
            log.debug("Mode {} does not support auto-calculation, returning NOT_APPLICABLE (requires manual input)", mode);
            return TransportCalculationResult.builder()
                    .distanceMeters(null)
                    .durationMinutes(null)
                    .distanceText(null)
                    .durationText(null)
                    .transportMode(mode)
                    .source(TransportSource.NOT_APPLICABLE)
                    .warning(TransportWarning.NONE)
                    .build();
        }

        try {
            DirectionResult directions = googleMapsClient.getDirections(originLat, originLng, destLat, destLng, mode);
            return result(directions.getDistanceMeters(), directions.getDurationSeconds(), mode, TransportSource.GOOGLE_API);
        } catch (RuntimeException e) {
            log.warn("No directions from the service, estimating instead: {}", e.toString());
            return estimate(originLat, originLng, destLat, destLng, mode);
        }
    }

    /**
     * Determines the appropriate warning based on distance, mode, and source.
     *
     * Warning thresholds:
     * - WALKING > 5 km → UNREALISTIC_WALKING
     * - BICYCLING > 30 km → UNREALISTIC_BICYCLING
     * - Any mode > 100 km → VERY_LONG_DISTANCE
     * - Haversine source → ESTIMATED_DISTANCE
     *
     * @contract
     *   - pre: distanceMeters >= 0
     *   - post: returns appropriate TransportWarning
     *
     * @param distanceMeters Distance in meters
     * @param mode Transport mode
     * @param source Calculation source
     * @return Appropriate warning, or NONE if no issues
     */
    public TransportWarning determineWarning(double distanceMeters, TransportMode mode, TransportSource source) {
        // Check for very long distance first (highest priority)
        if (distanceMeters > LONG_DISTANCE_WARNING_THRESHOLD_METERS) {
            return TransportWarning.VERY_LONG_DISTANCE;
        }

        // Check mode-specific unrealistic distances
        if (mode == TransportMode.WALKING && distanceMeters > WALKING_WARNING_THRESHOLD_METERS) {
            return TransportWarning.UNREALISTIC_WALKING;
        }

        if (mode == TransportMode.BICYCLING && distanceMeters > BICYCLING_WARNING_THRESHOLD_METERS) {
            return TransportWarning.UNREALISTIC_BICYCLING;
        }

        // Check if using Haversine fallback (estimated)
        if (source == TransportSource.HAVERSINE) {
            return TransportWarning.ESTIMATED_DISTANCE;
        }

        return TransportWarning.NONE;
    }

    /**
     * Works out every leg of the stops given (after a day was put in another order).
     *
     * @contract
     *   - pre: the stops of whole days; their order in the list does not matter
     *   - post: every stop is set as {@link #workOutLeg} says; nothing is saved
     *
     * @param activities List of activities to calculate transport for, may be null
     * @return the same list
     */
    public List<Activity> batchCalculateTransport(List<Activity> activities) {
        if (activities == null) {
            return null;
        }
        Map<UUID, Place> places = placesOf(activities);
        forEachLeg(activities, (previous, current) -> workOutLeg(previous, current, places, this::askTheService));
        log.debug("Batch calculated transport for {} activities", activities.size());
        return activities;
    }

    /**
     * Works out every leg of a trip again, asking the directions service a limited number
     * of times.
     *
     * @contract
     *   - pre: maxApiCalls >= 0 (0 = no limit)
     *   - post: every stop is set as {@link #workOutLeg} says; nothing is saved
     *   - post: the service is asked at most maxApiCalls times, whether it answers or
     *           not; the legs after that are estimated
     *   - post: there is a pause before every call but the first
     *
     * @param activities List of activities to recalculate, may be null
     * @param maxApiCalls Maximum number of API calls allowed (0 = unlimited)
     * @return what was done, in numbers and as a sentence
     */
    public RecalculationResult batchRecalculateWithRateLimit(List<Activity> activities, int maxApiCalls) {
        if (activities == null || activities.isEmpty()) {
            return RecalculationResult.builder()
                    .totalActivities(0)
                    .message("沒有活動需要計算")
                    .build();
        }

        Map<UUID, Place> places = placesOf(activities);
        LimitedCalls calls = new LimitedCalls(maxApiCalls);
        Map<Leg, Integer> counted = new EnumMap<>(Leg.class);
        forEachLeg(activities, (previous, current) ->
                counted.merge(workOutLeg(previous, current, places, calls), 1, Integer::sum));

        int fromService = counted.getOrDefault(Leg.FROM_THE_SERVICE, 0);
        int estimated = counted.getOrDefault(Leg.ESTIMATED, 0);
        int skipped = counted.getOrDefault(Leg.NOTHING_TO_WORK_OUT, 0);
        int typed = counted.getOrDefault(Leg.KEPT_AS_TYPED, 0);
        String message = String.format(
                "處理完成：%d 個景點中，%d 個使用 Google API，%d 個使用估算，%d 個跳過",
                activities.size(), fromService, estimated, skipped)
                + (calls.limitReached ? "（已達 API 呼叫上限）" : "");
        log.info("Batch recalculation complete: total={}, api={}, fallback={}, skipped={}, manual={}",
                activities.size(), fromService, estimated, skipped, typed);

        return RecalculationResult.builder()
                .totalActivities(activities.size())
                .recalculatedCount(fromService + estimated)
                .apiSuccessCount(fromService)
                .fallbackCount(estimated)
                .skippedCount(skipped)
                .manualCount(typed)
                .rateLimitReached(calls.limitReached)
                .message(message)
                .build();
    }

    /**
     * Asks the directions service a limited number of times, pausing between calls; past
     * the limit it estimates. A call counts whether or not the service answers: a service
     * that is down is not asked again and again.
     */
    private final class LimitedCalls implements Between {

        private final int max;
        private int made;
        private boolean limitReached;

        private LimitedCalls(int max) {
            this.max = max;
        }

        @Override
        public TransportCalculationResult of(Place from, Place to, TransportMode mode) {
            if (max > 0 && made >= max) {
                limitReached = true;
                return estimate(from.getLatitude(), from.getLongitude(), to.getLatitude(), to.getLongitude(), mode);
            }
            if (made > 0) {
                pause.accept(PAUSE_BETWEEN_CALLS_MILLIS);
            }
            made++;
            return askTheService(from, to, mode);
        }
    }

    /**
     * Sets manual transport duration for an activity.
     *
     * Used when transport mode is FLIGHT, HIGH_SPEED_RAIL, or user wants to override.
     *
     * @contract
     *   - pre: activity != null
     *   - pre: durationMinutes >= 0
     *   - post: activity.transportDurationMinutes = durationMinutes
     *   - post: activity.transportSource = MANUAL
     *
     * @param activity The activity to update
     * @param durationMinutes Manual duration in minutes
     * @return Updated activity
     */
    public Activity setManualTransportDuration(Activity activity, Integer durationMinutes) {
        if (activity == null) {
            return null;
        }

        activity.setTransportDurationMinutes(durationMinutes);
        activity.setTransportDistanceMeters(null); // Distance not applicable for manual input
        activity.setTransportSource(TransportSource.MANUAL);
        activity.setTransportWarning(TransportWarning.NONE);

        log.debug("Set manual transport duration for activity {}: {} minutes",
                activity.getId(), durationMinutes);

        return activity;
    }

    /**
     * Applies calculation result to activity fields.
     */
    private void applyResultToActivity(Activity activity, TransportCalculationResult result) {
        activity.setTransportDurationMinutes(result.getDurationMinutes());
        activity.setTransportDistanceMeters(result.getDistanceMeters());
        activity.setTransportSource(result.getSource());
        activity.setTransportWarning(result.getWarning());
    }

    /**
     * Calculates distance between two coordinates using Haversine formula.
     *
     * @return Distance in meters
     */
    private double calculateDistanceMeters(double lat1, double lng1, double lat2, double lng2) {
        return GeoUtils.haversineDistanceMeters(lat1, lng1, lat2, lng2);
    }

    /**
     * Estimates travel duration based on distance and transport mode.
     *
     * @return Duration in seconds
     */
    private int estimateDurationSeconds(double distanceMeters, TransportMode mode) {
        double speedKmh = mode.usualSpeedKmh();
        if (speedKmh == 0) {
            return 0;
        }

        double hours = (distanceMeters / 1000.0) / speedKmh;
        return (int) (hours * 3600);
    }

    /**
     * Formats distance for human-readable display.
     */
    private String formatDistance(double meters) {
        if (meters >= 1000) {
            return String.format("%.1f km", meters / 1000);
        }
        return String.format("%.0f m", meters);
    }

    /**
     * Formats duration for human-readable display.
     */
    private String formatDuration(int seconds) {
        int minutes = seconds / 60;
        if (minutes >= 60) {
            int hours = minutes / 60;
            int mins = minutes % 60;
            return mins > 0 ? hours + " 小時 " + mins + " 分鐘" : hours + " 小時";
        }
        return minutes + " 分鐘";
    }

    /**
     * Checks if a place has valid coordinates within valid range.
     *
     * @param place The place to validate
     * @return true if coordinates are valid, false otherwise
     */
    private boolean hasValidCoordinates(Place place) {
        if (place == null) {
            return false;
        }
        double lat = place.getLatitude();
        double lng = place.getLongitude();

        // Check valid latitude range: -90 to 90
        // Check valid longitude range: -180 to 180
        // Also check that coordinates are not both zero (likely unset)
        return lat >= -90 && lat <= 90 &&
                lng >= -180 && lng <= 180 &&
                (lat != 0 || lng != 0);
    }
}
