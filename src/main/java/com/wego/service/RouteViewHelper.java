package com.wego.service;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.RouteOptimizationResponse;
import com.wego.dto.response.TripResponse;
import com.wego.dto.response.WeatherForecast;
import com.wego.util.MoneyFormat;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Turns the stops of a trip into what the route page shows (templates/activity/list.html
 * and activity/fragments.html): one day at a time, the stops in order with the way from
 * each to the next, a stop's details, and the preview of a shorter order.
 *
 * The real page and the demo page both build their model here, so the same template works
 * for both; only where the stops come from differs.
 *
 * @contract
 *   - calledBy: ActivityWebController, DemoActivityController
 */
@Component
public class RouteViewHelper {

    /** How many days ahead a forecast reaches, today included (WeatherService). */
    public static final int FORECAST_DAYS = 5;

    /** A day needs this many stops before their order can be made shorter. */
    public static final int STOPS_TO_OPTIMIZE = 3;

    /** From this many stops on, the optimiser's order is only an approximation (RouteOptimizer). */
    private static final int STOPS_FOR_ROUGH_ORDER = 15;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM/dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final String WEEKDAYS = "一二三四五六日";

    /**
     * A day of the trip, as a tab.
     *
     * @param day 1 for the first day
     * @param date 「04/10」
     * @param weekday 「週五」
     * @param stops how many stops the day has
     * @param selected the day the page shows
     * @param today the day is today
     * @param href the page showing this day
     */
    public record DayTab(int day, String date, String weekday, int stops, boolean selected, boolean today,
                         String href) {}

    /**
     * A stop in the list.
     *
     * @param time 「09:30」, or null when the stop has no time
     * @param stay 「停留 90 分」, 「還沒排時間」 when there is neither a time nor a duration,
     *             else null
     * @param legMode the icon of the way to the next stop (also the rail's style), or null
     *                when there is nothing to say about it
     * @param legText 「步行 6 分，450 m」
     * @param legEstimated the time to the next stop comes from the straight-line distance
     * @param lat where the stop is, for the map; null when it has no place or the place
     *            has no position (a place typed by hand is kept at 0, 0)
     * @param lng see {@code lat}; the two are null together
     */
    public record StopRow(UUID id, String name, String time, String stay, String icon, String line, String href,
                          String legMode, String legText, boolean legEstimated, Double lat, Double lng) {}

    /**
     * The day the page shows.
     *
     * @param isoDate the day's date, 2027-04-11
     * @param title 「第 2 天」
     * @param date 「04/11 週日」
     * @param summary 「3 站」 or 「還沒排」
     * @param canOptimize the day has enough stops for a shorter order to exist
     * @param weatherHref where the day's forecast comes from, or null when there is none to
     *                    ask for (no stop with a position, or a date no forecast reaches)
     * @param weatherNote what the page says in place of a forecast that is still to come
     */
    public record DayRoute(int day, String isoDate, String title, String date, String summary, List<StopRow> stops,
                           boolean canOptimize, String weatherHref, String weatherNote) {}

    /**
     * The route page.
     *
     * @param tabs every day of the trip
     * @param day the day shown
     * @param totalStops the stops of the whole trip
     */
    public record Route(List<DayTab> tabs, DayRoute day, int totalStops) {}

    /** A day to choose in the form: its date as the value, 「第 2 天　04/11 週日」 as the text. */
    public record DayOption(String value, String label) {}

    /** An expense recorded at a stop. */
    public record ExpenseLine(String title, String amount, String icon, String line, String href) {}

    /**
     * A stop's details.
     *
     * @param category 「餐飲」
     * @param when 「第 2 天　04/11 週日」
     * @param time 「10:30 到 12:00」, 「10:30」, or null
     * @param stay 「停留 90 分」 or null
     * @param mapHref the place on a map, or null when there is nothing to look for
     * @param nextName the stop after this one, or null on the day's last stop
     * @param nextLeg the way there, or null
     * @param nextWarning what is doubtful about that way, or null
     * @param listHref the page of the stop's day
     */
    public record StopDetail(UUID id, String name, String icon, String line, String category, String address,
                             int day, String when, String time, String stay, String note, String mapHref,
                             String nextName, RouteText.Leg nextLeg, String nextWarning,
                             List<ExpenseLine> expenses, String listHref) {}

    /**
     * The preview of a shorter order for a day.
     *
     * @param shorter true when the new order is shorter than the present one
     * @param reason why there is nothing to apply, when shorter is false
     * @param names the stops in the new order
     * @param ids the same stops, as the value the form sends back
     * @param before 「12.4 km」, the present order
     * @param after 「9.1 km」
     * @param saved 「少走 3.3 km（27%）」
     * @param note what the numbers leave out
     */
    public record Shorter(int day, boolean shorter, String reason, List<String> names, String ids, String before,
                          String after, String saved, String note) {}

    /**
     * A day's forecast.
     *
     * @param icon sun, cloud or rain
     * @param label 「晴」「多雲」「雨」
     * @param high 「24°」
     * @param low 「17°」
     * @param rain 「降雨機率 40%」, or null when it will not rain
     * @param place the stop the forecast is for
     */
    public record Weather(String icon, String label, String high, String low, String rain, String place) {}

    /** A position on the map and the stop it belongs to. */
    public record Spot(double latitude, double longitude, String name) {}

    /**
     * How many days the route has: the trip's days, or more when a stop lies after the
     * trip's last day (the dates were shortened after it was added) so that no stop is out
     * of reach.
     *
     * @contract
     *   - post: at least 1
     *
     * @param trip the trip
     * @param activities every stop of the trip
     * @return the number of days
     */
    public int dayCount(TripResponse trip, List<ActivityResponse> activities) {
        int days = 1;
        if (trip.getStartDate() != null && trip.getEndDate() != null) {
            days = Math.max(1, (int) ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate()) + 1);
        }
        int last = orEmpty(activities).stream().mapToInt(ActivityResponse::getDay).max().orElse(1);
        return Math.max(days, last);
    }

    /**
     * Which day to show.
     *
     * @contract
     *   - post: the day asked for, brought into 1 … dayCount
     *   - post: without one: today's day during the trip, else day 1
     *
     * @param requested the day in the address, may be null
     * @param trip the trip
     * @param activities every stop of the trip
     * @param today the viewer's date
     * @return the day, 1-based
     */
    public int dayToShow(Integer requested, TripResponse trip, List<ActivityResponse> activities, LocalDate today) {
        int days = dayCount(trip, activities);
        if (requested != null) {
            return Math.min(Math.max(requested, 1), days);
        }
        LocalDate start = trip.getStartDate();
        if (start != null && today != null && !today.isBefore(start)) {
            long day = ChronoUnit.DAYS.between(start, today) + 1;
            if (day <= days) {
                return (int) day;
            }
        }
        return 1;
    }

    /**
     * The route page for one day.
     *
     * @contract
     *   - pre: day is within 1 … dayCount (see {@link #dayToShow})
     *   - post: the stops are in the order of the route; each row carries the way to the
     *           stop after it, which the route keeps with that next stop
     *   - post: weatherHref is set only for a day within the forecast's reach that has a
     *           stop with a position
     *
     * @param trip the trip
     * @param activities every stop of the trip
     * @param day the day to show
     * @param today the viewer's date
     * @param tripBase the address the trip's pages start with (/trips/{id}, /demo/trip)
     * @return what the page shows
     */
    public Route route(TripResponse trip, List<ActivityResponse> activities, int day, LocalDate today,
                       String tripBase) {
        List<ActivityResponse> all = orEmpty(activities);
        int days = dayCount(trip, all);
        Map<Integer, Long> stopsPerDay = all.stream()
                .collect(Collectors.groupingBy(ActivityResponse::getDay, Collectors.counting()));

        List<DayTab> tabs = new ArrayList<>();
        for (int number = 1; number <= days; number++) {
            LocalDate date = dateOf(trip, number);
            tabs.add(new DayTab(number,
                    date != null ? DATE.format(date) : "第 " + number + " 天",
                    date != null ? weekday(date) : null,
                    stopsPerDay.getOrDefault(number, 0L).intValue(),
                    number == day,
                    date != null && date.equals(today),
                    listHref(tripBase, number)));
        }

        List<ActivityResponse> stops = stopsOf(all, day);
        List<StopRow> rows = new ArrayList<>();
        for (int index = 0; index < stops.size(); index++) {
            ActivityResponse stop = stops.get(index);
            RouteText.Leg leg = index + 1 < stops.size() ? RouteText.legTo(stops.get(index + 1)) : null;
            rows.add(row(stop, leg, tripBase));
        }

        LocalDate date = dateOf(trip, day);
        String weatherHref = null;
        String weatherNote = null;
        if (date != null && today != null && !date.isBefore(today) && spotOf(all, day) != null) {
            if (date.isBefore(today.plusDays(FORECAST_DAYS))) {
                weatherHref = tripBase + "/activities/weather?day=" + day;
            } else {
                weatherNote = "出發前 " + FORECAST_DAYS + " 天內，這裡會顯示當天的天氣預報。";
            }
        }

        DayRoute shown = new DayRoute(day,
                date != null ? date.toString() : null,
                "第 " + day + " 天",
                date != null ? DATE.format(date) + " " + weekday(date) : null,
                rows.isEmpty() ? "還沒排" : rows.size() + " 站",
                rows,
                rows.size() >= STOPS_TO_OPTIMIZE,
                weatherHref,
                weatherNote);
        return new Route(tabs, shown, all.size());
    }

    /**
     * The days to choose from in the form.
     *
     * @contract
     *   - post: one option per day of the route (see {@link #dayCount}), in order; the
     *           value is the date (yyyy-MM-dd)
     *   - post: empty when the trip has no start date
     *
     * @param trip the trip
     * @param activities every stop of the trip
     * @return the options
     */
    public List<DayOption> dayOptions(TripResponse trip, List<ActivityResponse> activities) {
        List<DayOption> options = new ArrayList<>();
        if (trip.getStartDate() == null) {
            return options;
        }
        int days = dayCount(trip, activities);
        for (int number = 1; number <= days; number++) {
            LocalDate date = dateOf(trip, number);
            options.add(new DayOption(date.toString(),
                    "第 " + number + " 天　" + DATE.format(date) + " " + weekday(date)));
        }
        return options;
    }

    /**
     * A stop's details.
     *
     * @contract
     *   - post: nextName, nextLeg and nextWarning describe the stop after this one on the
     *           same day; all null on the day's last stop
     *   - post: expenses is never null
     *
     * @param trip the trip
     * @param stop the stop
     * @param activities every stop of the trip
     * @param expenses the expenses recorded at the stop, may be null
     * @param tripBase the address the trip's pages start with
     * @return what the sheet shows
     */
    public StopDetail detail(TripResponse trip, ActivityResponse stop, List<ActivityResponse> activities,
                             List<ExpenseResponse> expenses, String tripBase) {
        PlaceResponse place = stop.getPlace();
        CategoryLook look = CategoryLook.ofPlace(place != null ? place.getCategory() : null);

        List<ActivityResponse> sameDay = stopsOf(orEmpty(activities), stop.getDay());
        ActivityResponse next = null;
        for (int index = 0; index + 1 < sameDay.size(); index++) {
            if (stop.getId() != null && stop.getId().equals(sameDay.get(index).getId())) {
                next = sameDay.get(index + 1);
                break;
            }
        }

        String time = null;
        if (stop.getStartTime() != null) {
            time = TIME.format(stop.getStartTime());
            if (stop.getEndTime() != null && stop.getEndTime().isAfter(stop.getStartTime())) {
                time += " 到 " + TIME.format(stop.getEndTime());
            }
        }

        LocalDate date = dateOf(trip, stop.getDay());
        String when = "第 " + stop.getDay() + " 天"
                + (date != null ? "　" + DATE.format(date) + " " + weekday(date) : "");

        List<ExpenseLine> lines = orEmpty(expenses).stream()
                .map(expense -> {
                    CategoryLook expenseLook = CategoryLook.ofExpense(expense.getCategory());
                    return new ExpenseLine(expense.getDescription(),
                            MoneyFormat.format(expense.getAmount(), expense.getCurrency()),
                            expenseLook.icon(), expenseLook.line(),
                            tripBase + "/expenses/" + expense.getId());
                })
                .toList();

        return new StopDetail(stop.getId(), RouteText.nameOf(stop), look.icon(), look.line(), look.label(),
                place != null && place.getAddress() != null && !place.getAddress().isBlank() ? place.getAddress() : null,
                stop.getDay(), when, time, RouteText.stay(stop.getDurationMinutes()),
                stop.getNote() != null && !stop.getNote().isBlank() ? stop.getNote() : null,
                mapHref(place),
                next != null ? RouteText.nameOf(next) : null,
                next != null ? RouteText.legTo(next) : null,
                next != null && next.hasWarning() ? next.getWarningMessage() : null,
                lines, listHref(tripBase, stop.getDay()));
    }

    /**
     * The preview of a shorter order.
     *
     * @contract
     *   - post: shorter is true only when the optimiser changed the order and the new one
     *           is shorter; otherwise reason says why there is nothing to apply
     *   - post: names and ids follow the optimiser's order; a stop the day no longer has
     *           is left out of names
     *
     * @param result what the optimiser found
     * @param activities every stop of the trip
     * @param day the day it was asked for
     * @return what the sheet shows
     */
    public Shorter shorter(RouteOptimizationResponse result, List<ActivityResponse> activities, int day) {
        Map<UUID, ActivityResponse> byId = stopsOf(orEmpty(activities), day).stream()
                .filter(stop -> stop.getId() != null)
                .collect(Collectors.toMap(ActivityResponse::getId, Function.identity(), (first, second) -> first));
        List<UUID> order = result.getOptimizedOrder() != null ? result.getOptimizedOrder() : List.of();
        List<String> names = order.stream().map(byId::get).filter(stop -> stop != null).map(RouteText::nameOf).toList();
        String ids = order.stream().map(UUID::toString).collect(Collectors.joining(","));

        boolean changed = result.isOptimizationApplied()
                && result.getDistanceSavedMeters() >= 1
                && !order.equals(result.getOriginalOrder());
        String reason = null;
        if (!changed) {
            reason = order.size() < STOPS_TO_OPTIMIZE
                    ? "這一天不到 " + STOPS_TO_OPTIMIZE + " 站，順序不用調整。"
                    : "現在的順序已經是最短的了。";
        }
        String saved = "少走 " + RouteText.distance((int) Math.round(result.getDistanceSavedMeters()))
                + "（" + Math.round(result.getSavingsPercentage()) + "%）";
        return new Shorter(day, changed, reason, names, ids,
                RouteText.distance((int) Math.round(result.getOriginalDistanceMeters())),
                RouteText.distance((int) Math.round(result.getOptimizedDistanceMeters())),
                saved,
                order.size() > STOPS_FOR_ROUGH_ORDER
                        ? "距離是站與站之間的直線距離。這一天超過 " + STOPS_FOR_ROUGH_ORDER + " 站，算出來的順序只是大致的參考。"
                        : "距離是站與站之間的直線距離，實際路程會長一些。");
    }

    /**
     * Where the day's forecast is asked for: its first stop with a position.
     *
     * @contract
     *   - post: null when no stop of the day has a position (0, 0 counts as none: a place
     *           typed by hand is stored that way)
     *
     * @param activities every stop of the trip
     * @param day the day
     * @return the position and the stop's name, or null
     */
    public Spot spotOf(List<ActivityResponse> activities, int day) {
        return stopsOf(orEmpty(activities), day).stream()
                .filter(stop -> hasPosition(stop.getPlace()))
                .findFirst()
                .map(stop -> new Spot(stop.getPlace().getLatitude(), stop.getPlace().getLongitude(),
                        RouteText.nameOf(stop)))
                .orElse(null);
    }

    /**
     * A forecast in the page's words.
     *
     * @contract
     *   - post: null for a null forecast
     *   - post: temperatures are whole degrees; rain is null under 20 %
     *
     * @param forecast the day's forecast, may be null
     * @param place the stop it is for
     * @return what the strip shows, or null
     */
    public Weather weather(WeatherForecast forecast, String place) {
        if (forecast == null) {
            return null;
        }
        String condition = forecast.getCondition() == null ? "" : forecast.getCondition().toLowerCase(Locale.ROOT);
        String icon;
        String label;
        switch (condition) {
            case "clear" -> { icon = "sun"; label = "晴"; }
            case "rain" -> { icon = "rain"; label = "雨"; }
            case "drizzle" -> { icon = "rain"; label = "毛毛雨"; }
            case "thunderstorm" -> { icon = "rain"; label = "雷雨"; }
            case "snow" -> { icon = "cloud"; label = "雪"; }
            case "mist", "fog", "haze", "smoke", "dust", "sand", "ash" -> { icon = "cloud"; label = "霧"; }
            default -> { icon = "cloud"; label = "多雲"; }
        }
        long chance = Math.round(forecast.getRainProbability() <= 1
                ? forecast.getRainProbability() * 100 : forecast.getRainProbability());
        return new Weather(icon, label,
                Math.round(forecast.getTempHigh()) + "°",
                Math.round(forecast.getTempLow()) + "°",
                chance >= 20 ? "降雨機率 " + chance + "%" : null,
                place);
    }

    /**
     * @contract
     *   - post: null when the trip has no start date
     *
     * @param trip the trip
     * @param day 1 for the first day
     * @return the day's date
     */
    public LocalDate dateOf(TripResponse trip, int day) {
        return trip.getStartDate() != null ? trip.getStartDate().plusDays(day - 1L) : null;
    }

    /**
     * @param tripBase the address the trip's pages start with
     * @param day the day to show
     * @return the route page of that day
     */
    public String listHref(String tripBase, int day) {
        return tripBase + "/activities?day=" + day;
    }

    private StopRow row(ActivityResponse stop, RouteText.Leg leg, String tripBase) {
        CategoryLook look = CategoryLook.ofPlace(stop.getPlace() != null ? stop.getPlace().getCategory() : null);
        String time = stop.getStartTime() != null ? TIME.format(stop.getStartTime()) : null;
        String stay = RouteText.stay(stop.getDurationMinutes());
        if (time == null && stay == null) {
            stay = "還沒排時間";
        }
        boolean placed = stop.getPlace() != null
                && (stop.getPlace().getLatitude() != 0 || stop.getPlace().getLongitude() != 0);
        return new StopRow(stop.getId(), RouteText.nameOf(stop), time, stay, look.icon(), look.line(),
                tripBase + "/activities/" + stop.getId(),
                leg != null ? leg.icon() : null,
                leg != null ? leg.text() : null,
                leg != null && leg.estimated(),
                placed ? stop.getPlace().getLatitude() : null,
                placed ? stop.getPlace().getLongitude() : null);
    }

    private static List<ActivityResponse> stopsOf(List<ActivityResponse> activities, int day) {
        return activities.stream()
                .filter(stop -> stop.getDay() == day)
                .sorted(Comparator.comparingInt(ActivityResponse::getSortOrder))
                .toList();
    }

    private static boolean hasPosition(PlaceResponse place) {
        return place != null && (place.getLatitude() != 0 || place.getLongitude() != 0);
    }

    private static String mapHref(PlaceResponse place) {
        if (place == null) {
            return null;
        }
        String query;
        if (hasPosition(place)) {
            query = place.getLatitude() + "," + place.getLongitude();
        } else if (place.getName() != null && !place.getName().isBlank()) {
            query = URLEncoder.encode(place.getName(), StandardCharsets.UTF_8);
        } else {
            return null;
        }
        String href = "https://www.google.com/maps/search/?api=1&query=" + query;
        if (place.getGooglePlaceId() != null && !place.getGooglePlaceId().isBlank()) {
            href += "&query_place_id=" + URLEncoder.encode(place.getGooglePlaceId(), StandardCharsets.UTF_8);
        }
        return href;
    }

    private static String weekday(LocalDate date) {
        return "週" + WEEKDAYS.charAt(date.getDayOfWeek().getValue() - 1);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list != null ? list : List.of();
    }
}
