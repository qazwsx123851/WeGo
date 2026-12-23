package com.wego.service;

import com.wego.entity.Activity;
import com.wego.entity.Place;
import com.wego.entity.Trip;
import com.wego.repository.ActivityRepository;
import com.wego.repository.PlaceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.wego.entity.TransportMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.wego.util.Text;

/**
 * Writes a trip down for the assistant: its name and dates, where the trip stands today,
 * every stop of every day, and the free stretches of today.
 *
 * What it writes goes into the user message, never into the system prompt, and every
 * field a person typed is flattened to one line first ({@link Text#oneLine}): a stop named
 * like an instruction stays data.
 *
 * @contract
 *   - invariant: reads only; asks nothing about who may see the trip (the caller has)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TripContextBuilder {

    private static final int GAP_THRESHOLD_MINUTES = 120;
    private static final int LARGE_GAP_THRESHOLD_MINUTES = 180;
    private static final LocalTime DAY_START = LocalTime.of(9, 0);
    private static final LocalTime DAY_END = LocalTime.of(21, 0);

    private final ActivityRepository activityRepository;
    private final PlaceRepository placeRepository;

    /**
     * The trip as it is now, by the server's clock.
     */
    String build(Trip trip) {
        return build(trip, LocalDate.now(), LocalTime.now());
    }

    /**
     * Builds trip context as structured data for the user message.
     * Includes ALL activities across all days so the AI can answer
     * questions about any date, not just today.
     * All user-controlled fields are sanitized to prevent prompt injection.
     *
     * @contract
     *   - pre: trip, today, currentTime are not null
     *   - post: returns structured context string with temporal info, activities, gaps
     */
    public String build(Trip trip, LocalDate today, LocalTime currentTime) {
        StringBuilder sb = new StringBuilder();
        sb.append("行程名稱: ").append(Text.oneLine(trip.getTitle(), 100)).append("\n");

        if (trip.getDescription() != null && !trip.getDescription().isBlank()) {
            sb.append("行程說明: ").append(Text.oneLine(trip.getDescription(), 200)).append("\n");
        }

        sb.append("日期: ").append(trip.getStartDate()).append(" ~ ").append(trip.getEndDate()).append("\n");

        // Enhanced temporal context
        sb.append(temporal(trip, today, currentTime));

        List<Activity> activities = activityRepository.findByTripIdOrderByDayAscSortOrderAsc(trip.getId());
        Map<UUID, Place> placeMap = fetchPlaceMap(activities);

        appendAllActivities(sb, trip, today, activities, placeMap);

        // Schedule gap detection (only for active trips)
        boolean isWithinRange = !today.isBefore(trip.getStartDate()) && !today.isAfter(trip.getEndDate());
        if (isWithinRange) {
            int todayDayNumber = (int) ChronoUnit.DAYS.between(trip.getStartDate(), today) + 1;
            appendScheduleGaps(sb, todayDayNumber, activities, placeMap);
        }

        return sb.toString();
    }

    /**
     * Builds temporal awareness context: trip progress, time of day, trip phase.
     */
    String temporal(Trip trip, LocalDate today, LocalTime currentTime) {
        int totalDays = (int) ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate()) + 1;
        StringBuilder sb = new StringBuilder();

        boolean isWithinRange = !today.isBefore(trip.getStartDate()) && !today.isAfter(trip.getEndDate());

        if (isWithinRange) {
            long dayNumber = ChronoUnit.DAYS.between(trip.getStartDate(), today) + 1;
            sb.append("旅程進度: 第 ").append(dayNumber).append(" 天（共 ").append(totalDays).append(" 天）");

            if (dayNumber == 1) {
                sb.append(" — 旅程首日");
            } else if (dayNumber == totalDays) {
                sb.append(" — 最後一天");
            } else if (dayNumber > totalDays * 0.7) {
                sb.append(" — 旅程後段");
            }
            sb.append("\n");

            String period;
            if (currentTime.isBefore(LocalTime.of(11, 0))) {
                period = "上午";
            } else if (currentTime.isBefore(LocalTime.of(14, 0))) {
                period = "中午";
            } else if (currentTime.isBefore(LocalTime.of(17, 0))) {
                period = "下午";
            } else {
                period = "傍晚/晚上";
            }
            sb.append("當前時段: ").append(period).append("\n");
        } else if (today.isBefore(trip.getStartDate())) {
            long daysUntil = ChronoUnit.DAYS.between(today, trip.getStartDate());
            sb.append("旅程狀態: 尚未出發（").append(daysUntil).append(" 天後開始，共 ").append(totalDays).append(" 天）\n");
        } else {
            long daysSince = ChronoUnit.DAYS.between(trip.getEndDate(), today);
            sb.append("旅程狀態: 已結束（").append(daysSince).append(" 天前），共 ").append(totalDays).append(" 天）\n");
        }

        return sb.toString();
    }

    /**
     * Batch fetches Places for all activities (avoid N+1).
     */
    private Map<UUID, Place> fetchPlaceMap(List<Activity> activities) {
        List<UUID> placeIds = activities.stream()
                .map(Activity::getPlaceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        return placeIds.isEmpty()
                ? Map.of()
                : placeRepository.findAllById(placeIds).stream()
                    .collect(Collectors.toMap(Place::getId, Function.identity()));
    }

    private void appendAllActivities(StringBuilder sb, Trip trip, LocalDate today,
                                     List<Activity> activities, Map<UUID, Place> placeMap) {
        if (activities.isEmpty()) {
            sb.append("\n尚無安排活動\n");
            return;
        }

        boolean isWithinRange = !today.isBefore(trip.getStartDate()) && !today.isAfter(trip.getEndDate());
        int todayDayNumber = isWithinRange
                ? (int) ChronoUnit.DAYS.between(trip.getStartDate(), today) + 1
                : -1;

        Map<Integer, List<Activity>> byDay = activities.stream()
                .collect(Collectors.groupingBy(Activity::getDay, LinkedHashMap::new, Collectors.toList()));

        sb.append("\n各日行程:\n");
        for (var entry : byDay.entrySet()) {
            int day = entry.getKey();
            LocalDate date = trip.getStartDate().plusDays(day - 1);
            String marker = (day == todayDayNumber) ? " ★今天" : "";
            sb.append("【Day").append(day).append(" ").append(date).append(marker).append("】\n");

            for (Activity activity : entry.getValue()) {
                appendCompactActivity(sb, activity, placeMap);
            }
        }
    }

    /**
     * Appends a single activity in compact token-efficient format.
     * Uses place name + geo: lat/lng instead of full address.
     */
    private void appendCompactActivity(StringBuilder sb, Activity activity, Map<UUID, Place> placeMap) {
        sb.append("- ");
        if (activity.getStartTime() != null) {
            sb.append(formatTime(activity.getStartTime()));
            if (activity.getDurationMinutes() != null) {
                sb.append("-").append(formatTime(activity.getStartTime().plusMinutes(activity.getDurationMinutes())));
            }
            sb.append(" ");
        }

        Place place = activity.getPlaceId() != null ? placeMap.get(activity.getPlaceId()) : null;
        if (place != null) {
            sb.append(Text.oneLine(place.getName(), 80));
            sb.append(" (geo:").append(String.format("%.4f,%.4f", place.getLatitude(), place.getLongitude())).append(")");

            if (place.getCategory() != null && !place.getCategory().isBlank()) {
                sb.append(" [").append(Text.oneLine(place.getCategory(), 30)).append("]");
            }
        } else {
            sb.append("(未指定地點)");
        }

        if (activity.getTransportMode() != null && activity.getTransportMode() != TransportMode.WALKING) {
            sb.append(" →").append(activity.getTransportMode().name());
        }

        sb.append("\n");
    }

    /**
     * Detects and appends schedule gaps for the current day.
     * Includes spatial anchors (before/after place names) and large gap markers.
     *
     * @contract
     *   - pre: todayDayNumber corresponds to an active trip day
     *   - post: appends gap summary if gaps >= 2h exist
     */
    void appendScheduleGaps(StringBuilder sb, int todayDayNumber,
                            List<Activity> activities, Map<UUID, Place> placeMap) {
        List<Activity> todayActivities = activities.stream()
                .filter(a -> a.getDay() == todayDayNumber)
                .filter(a -> a.getStartTime() != null)
                .sorted((a, b) -> a.getStartTime().compareTo(b.getStartTime()))
                .toList();

        if (todayActivities.isEmpty()) {
            sb.append("\n空檔提示: 今天整天尚無活動安排\n");
            return;
        }

        List<String> gaps = new ArrayList<>();

        // Gap before first activity
        Activity first = todayActivities.get(0);
        if (first.getStartTime().isAfter(DAY_START)) {
            long minutesBefore = ChronoUnit.MINUTES.between(DAY_START, first.getStartTime());
            if (minutesBefore >= GAP_THRESHOLD_MINUTES) {
                String placeName = getPlaceName(first, placeMap);
                String label = formatTime(DAY_START) + "-" + formatTime(first.getStartTime())
                        + " 空檔（" + placeName + "之前";
                if (minutesBefore >= LARGE_GAP_THRESHOLD_MINUTES) {
                    label += "，超過3小時";
                }
                label += "）";
                gaps.add(label);
            }
        }

        // Gaps between activities
        for (int i = 0; i < todayActivities.size() - 1; i++) {
            Activity current = todayActivities.get(i);
            Activity next = todayActivities.get(i + 1);
            LocalTime currentEnd = current.getStartTime().plusMinutes(getEffectiveDuration(current));
            long gapMinutes = ChronoUnit.MINUTES.between(currentEnd, next.getStartTime());
            if (gapMinutes >= GAP_THRESHOLD_MINUTES) {
                String currentName = getPlaceName(current, placeMap);
                String nextName = getPlaceName(next, placeMap);
                String label = formatTime(currentEnd) + "-" + formatTime(next.getStartTime())
                        + " 空檔（" + currentName + " → " + nextName + "之間";
                if (gapMinutes >= LARGE_GAP_THRESHOLD_MINUTES) {
                    label += "，超過3小時";
                }
                label += "）";
                gaps.add(label);
            }
        }

        // Gap after last activity
        Activity last = todayActivities.get(todayActivities.size() - 1);
        LocalTime lastEnd = last.getStartTime().plusMinutes(getEffectiveDuration(last));
        if (lastEnd.isBefore(DAY_END)) {
            long minutesAfter = ChronoUnit.MINUTES.between(lastEnd, DAY_END);
            if (minutesAfter >= GAP_THRESHOLD_MINUTES) {
                String placeName = getPlaceName(last, placeMap);
                String label = formatTime(lastEnd) + "-" + formatTime(DAY_END)
                        + " 空檔（" + placeName + "之後";
                if (minutesAfter >= LARGE_GAP_THRESHOLD_MINUTES) {
                    label += "，超過3小時";
                }
                label += "）";
                gaps.add(label);
            }
        }

        if (!gaps.isEmpty()) {
            sb.append("\n空檔提示:\n");
            for (String gap : gaps) {
                sb.append("- ").append(gap).append("\n");
            }
        }
    }

    private int getEffectiveDuration(Activity activity) {
        return (activity.getDurationMinutes() != null) ? activity.getDurationMinutes() : 60;
    }

    private String getPlaceName(Activity activity, Map<UUID, Place> placeMap) {
        Place place = activity.getPlaceId() != null ? placeMap.get(activity.getPlaceId()) : null;
        return place != null ? Text.oneLine(place.getName(), 50) : "未指定地點";
    }

    private String formatTime(LocalTime time) {
        return String.format("%02d:%02d", time.getHour(), time.getMinute());
    }
}
