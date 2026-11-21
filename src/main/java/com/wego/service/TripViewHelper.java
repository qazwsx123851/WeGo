package com.wego.service;

import com.wego.domain.trip.TripPhase;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.TripResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * View helper for Trip-related view logic: the greeting of the trip list, where a trip is
 * in time, and the place the weather is looked up for. What the trip overview shows is in
 * TripOverviewViewHelper.
 *
 * @contract
 *   - post: Provides view-preparation methods; no services, no state
 *   - calledBy: TripController
 */
@Service
@Slf4j
public class TripViewHelper {

    /**
     * Greeting for the trip list, by the time of day.
     *
     * @contract
     *   - pre: time != null
     *   - post: "早安" before 12:00, "午安" before 18:00, otherwise "晚安"
     *   - calledBy: TripController#listTrips
     *
     * @param time The current local time
     * @return The greeting
     */
    public String greetingAt(LocalTime time) {
        int hour = time.getHour();
        if (hour < 12) {
            return "早安";
        } else if (hour < 18) {
            return "午安";
        }
        return "晚安";
    }

    /**
     * Where the trip is in time for the person looking at it.
     *
     * The day comes from the web layer (ViewerTime: the reader's time zone), so the same
     * trip can be under way for one member and not started for another.
     *
     * @contract
     *   - pre: trip != null, today != null
     *   - post: DURING on the first day and on the last day; BEFORE without a first day
     *   - calls: TripPhase#of
     *
     * @param trip the trip
     * @param today the day it is for the reader
     * @return the phase
     */
    public TripPhase phaseOf(TripResponse trip, LocalDate today) {
        return TripPhase.of(trip.getStartDate(), trip.getEndDate(), today);
    }

    /**
     * Holds weather fallback coordinate data.
     */
    public record WeatherCoordinates(double latitude, double longitude) {}

    /**
     * Determines weather fallback coordinates from trip activities.
     *
     * Priority:
     * 1. Today's first activity with coordinates
     * 2. Any activity with coordinates (sorted by day)
     * 3. Default: Taipei 101 (25.0339, 121.5645)
     *
     * @param activities List of activities for the trip
     * @param trip The trip response (for start date reference)
     * @return WeatherCoordinates with lat/lng
     */
    public WeatherCoordinates getWeatherFallbackCoordinates(
            List<ActivityResponse> activities, TripResponse trip) {

        final double defaultLat = 25.0339;
        final double defaultLng = 121.5645;

        LocalDate today = LocalDate.now();
        LocalDate tripStart = trip.getStartDate();
        int todayDayNumber = (int) ChronoUnit.DAYS.between(tripStart, today) + 1;

        // Priority 1: Today's first activity with coordinates
        var todayActivity = activities.stream()
                .filter(a -> a.getDay() == todayDayNumber)
                .filter(a -> a.getPlace() != null)
                .filter(a -> a.getPlace().getLatitude() != 0 || a.getPlace().getLongitude() != 0)
                .min((a, b) -> Integer.compare(a.getSortOrder(), b.getSortOrder()));

        if (todayActivity.isPresent()) {
            var place = todayActivity.get().getPlace();
            log.debug("Weather fallback: today's activity at ({}, {})", place.getLatitude(), place.getLongitude());
            return new WeatherCoordinates(place.getLatitude(), place.getLongitude());
        }

        // Priority 2: Any activity with coordinates
        var anyActivity = activities.stream()
                .filter(a -> a.getPlace() != null)
                .filter(a -> a.getPlace().getLatitude() != 0 || a.getPlace().getLongitude() != 0)
                .min((a, b) -> {
                    int dayCompare = Integer.compare(a.getDay(), b.getDay());
                    return dayCompare != 0 ? dayCompare : Integer.compare(a.getSortOrder(), b.getSortOrder());
                });

        if (anyActivity.isPresent()) {
            var place = anyActivity.get().getPlace();
            log.debug("Weather fallback: first activity at ({}, {})", place.getLatitude(), place.getLongitude());
            return new WeatherCoordinates(place.getLatitude(), place.getLongitude());
        }

        // Priority 3: Default to Taipei 101
        log.debug("Weather fallback: default Taipei 101 ({}, {})", defaultLat, defaultLng);
        return new WeatherCoordinates(defaultLat, defaultLng);
    }
}
