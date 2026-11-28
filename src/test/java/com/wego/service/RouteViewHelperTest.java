package com.wego.service;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.RouteOptimizationResponse;
import com.wego.dto.response.TripResponse;
import com.wego.dto.response.WeatherForecast;
import com.wego.entity.TransportMode;
import com.wego.entity.TransportSource;
import com.wego.entity.TransportWarning;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RouteViewHelper")
class RouteViewHelperTest {

    private static final String BASE = "/trips/abc";
    /** A Saturday. */
    private static final LocalDate START = LocalDate.of(2026, 4, 11);

    private final RouteViewHelper helper = new RouteViewHelper();

    private TripResponse trip(int days) {
        return TripResponse.builder().id(UUID.randomUUID()).title("東京")
                .startDate(START).endDate(START.plusDays(days - 1L)).build();
    }

    private ActivityResponse stop(String name, int day, int order) {
        return ActivityResponse.builder().id(UUID.randomUUID())
                .place(PlaceResponse.builder().name(name).latitude(35.7 + order).longitude(139.7).build())
                .day(day).sortOrder(order).build();
    }

    @Nested
    @DisplayName("which days there are, and which one to show")
    class Days {

        @Test
        @DisplayName("dayCount: the trip's days; more when a stop lies after the last one; at least one")
        void dayCount() {
            assertThat(helper.dayCount(trip(4), List.of())).isEqualTo(4);
            assertThat(helper.dayCount(trip(4), null)).isEqualTo(4);
            assertThat(helper.dayCount(trip(2), List.of(stop("a", 5, 0)))).isEqualTo(5);
            assertThat(helper.dayCount(TripResponse.builder().build(), List.of())).isEqualTo(1);
        }

        @Test
        @DisplayName("dayToShow: the day asked for, brought into the trip")
        void dayToShow_requested() {
            assertThat(helper.dayToShow(3, trip(4), List.of(), START)).isEqualTo(3);
            assertThat(helper.dayToShow(0, trip(4), List.of(), START)).isEqualTo(1);
            assertThat(helper.dayToShow(-2, trip(4), List.of(), START)).isEqualTo(1);
            assertThat(helper.dayToShow(99, trip(4), List.of(), START)).isEqualTo(4);
        }

        @Test
        @DisplayName("dayToShow without one: today's day during the trip, the first day before and after")
        void dayToShow_default() {
            assertThat(helper.dayToShow(null, trip(4), List.of(), START.minusDays(1))).isEqualTo(1);
            assertThat(helper.dayToShow(null, trip(4), List.of(), START)).isEqualTo(1);
            assertThat(helper.dayToShow(null, trip(4), List.of(), START.plusDays(2))).isEqualTo(3);
            assertThat(helper.dayToShow(null, trip(4), List.of(), START.plusDays(3))).isEqualTo(4);
            assertThat(helper.dayToShow(null, trip(4), List.of(), START.plusDays(4))).isEqualTo(1);
            assertThat(helper.dayToShow(null, trip(4), List.of(), null)).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("route")
    class RouteOfDay {

        @Test
        @DisplayName("a tab per day: date, weekday, how many stops, which is shown, which is today, where it leads")
        void tabs() {
            List<ActivityResponse> stops = List.of(stop("a", 1, 0), stop("b", 1, 1), stop("c", 3, 0));

            RouteViewHelper.Route route = helper.route(trip(3), stops, 2, START.plusDays(2), BASE);

            assertThat(route.tabs()).containsExactly(
                    new RouteViewHelper.DayTab(1, "04/11", "週六", 2, false, false, BASE + "/activities?day=1"),
                    new RouteViewHelper.DayTab(2, "04/12", "週日", 0, true, false, BASE + "/activities?day=2"),
                    new RouteViewHelper.DayTab(3, "04/13", "週一", 1, false, true, BASE + "/activities?day=3"));
            assertThat(route.totalStops()).isEqualTo(3);
        }

        @Test
        @DisplayName("the day's stops in the route's order, each with the way to the one after it")
        void rows() {
            ActivityResponse second = stop("晴空塔", 1, 1);
            second.setTransportMode(TransportMode.WALKING);
            second.setTransportDurationMinutes(18);
            second.setTransportDistanceMeters(1400);
            second.setTransportSource(TransportSource.HAVERSINE);
            second.setDurationMinutes(60);
            ActivityResponse first = stop("淺草寺", 1, 0);
            first.setStartTime(LocalTime.of(9, 30));
            first.setDurationMinutes(90);
            first.getPlace().setCategory("restaurant");
            // the first stop's own leg (from nowhere) is not shown anywhere
            first.setTransportMode(TransportMode.DRIVING);
            first.setTransportDurationMinutes(5);
            ActivityResponse third = stop("上野公園", 1, 2);

            RouteViewHelper.DayRoute day = helper.route(trip(2), List.of(third, second, first, stop("x", 2, 0)),
                    1, START, BASE).day();

            assertThat(day.stops()).extracting(RouteViewHelper.StopRow::name).containsExactly("淺草寺", "晴空塔", "上野公園");
            RouteViewHelper.StopRow row = day.stops().get(0);
            assertThat(row.time()).isEqualTo("09:30");
            assertThat(row.stay()).isEqualTo("停留 90 分");
            assertThat(row.icon()).isEqualTo("food");
            assertThat(row.href()).isEqualTo(BASE + "/activities/" + first.getId());
            assertThat(row.legMode()).isEqualTo("walk");
            assertThat(row.legText()).isEqualTo("步行 18 分，1.4 km");
            assertThat(row.legEstimated()).isTrue();

            // no time: only the stay; neither: says so; the last stop leads nowhere
            assertThat(day.stops().get(1).time()).isNull();
            assertThat(day.stops().get(1).stay()).isEqualTo("停留 60 分");
            assertThat(day.stops().get(1).legText()).isNull();
            assertThat(day.stops().get(2).stay()).isEqualTo("還沒排時間");
            assertThat(day.stops().get(2).legMode()).isNull();
            assertThat(day.stops().get(2).legEstimated()).isFalse();
        }

        @Test
        @DisplayName("where each stop is, for the map: nothing for a stop without a place or a place without a position")
        void positions() {
            ActivityResponse placed = stop("淺草寺", 1, 0);
            ActivityResponse typed = stop("巷口的麵店", 1, 1);
            typed.setPlace(PlaceResponse.builder().name("巷口的麵店").build());
            ActivityResponse bare = stop("x", 1, 2);
            bare.setPlace(null);
            // on the equator or on the prime meridian is a position; both at once is "none"
            ActivityResponse equator = stop("基多", 1, 3);
            equator.setPlace(PlaceResponse.builder().name("基多").latitude(0).longitude(-78.5).build());

            List<RouteViewHelper.StopRow> rows = helper.route(trip(2), List.of(placed, typed, bare, equator),
                    1, START, BASE).day().stops();

            assertThat(rows.get(0).lat()).isEqualTo(35.7);
            assertThat(rows.get(0).lng()).isEqualTo(139.7);
            assertThat(rows.get(1).lat()).isNull();
            assertThat(rows.get(1).lng()).isNull();
            assertThat(rows.get(2).lat()).isNull();
            assertThat(rows.get(2).lng()).isNull();
            assertThat(rows.get(3).lat()).isEqualTo(0.0);
            assertThat(rows.get(3).lng()).isEqualTo(-78.5);
        }

        @Test
        @DisplayName("the day's heading, and whether a shorter order is worth asking for")
        void heading() {
            List<ActivityResponse> stops = List.of(stop("a", 1, 0), stop("b", 1, 1), stop("c", 1, 2), stop("d", 2, 0));

            RouteViewHelper.DayRoute first = helper.route(trip(3), stops, 1, START, BASE).day();
            assertThat(first.day()).isEqualTo(1);
            assertThat(first.isoDate()).isEqualTo("2026-04-11");
            assertThat(first.title()).isEqualTo("第 1 天");
            assertThat(first.date()).isEqualTo("04/11 週六");
            assertThat(first.summary()).isEqualTo("3 站");
            assertThat(first.canOptimize()).isTrue();

            assertThat(helper.route(trip(3), stops, 2, START, BASE).day().canOptimize()).isFalse();
            RouteViewHelper.DayRoute empty = helper.route(trip(3), stops, 3, START, BASE).day();
            assertThat(empty.summary()).isEqualTo("還沒排");
            assertThat(empty.stops()).isEmpty();
        }

        @Test
        @DisplayName("a trip without dates: tabs by number, no date, no forecast")
        void noDates() {
            RouteViewHelper.Route route = helper.route(TripResponse.builder().build(), List.of(stop("a", 2, 0)), 2, START, BASE);

            assertThat(route.tabs()).extracting(RouteViewHelper.DayTab::date).containsExactly("第 1 天", "第 2 天");
            assertThat(route.tabs().get(1).weekday()).isNull();
            assertThat(route.day().date()).isNull();
            assertThat(route.day().isoDate()).isNull();
            assertThat(route.day().weatherHref()).isNull();
            assertThat(route.day().weatherNote()).isNull();
        }

        @Test
        @DisplayName("the forecast: asked for from today to four days ahead, promised for later, nothing for the past")
        void weather() {
            List<ActivityResponse> stops = new ArrayList<>();
            for (int day = 1; day <= 8; day++) {
                stops.add(stop("s" + day, day, 0));
            }
            LocalDate today = START.plusDays(1);

            assertThat(helper.route(trip(8), stops, 1, today, BASE).day().weatherHref()).isNull();
            assertThat(helper.route(trip(8), stops, 1, today, BASE).day().weatherNote()).isNull();
            assertThat(helper.route(trip(8), stops, 2, today, BASE).day().weatherHref())
                    .isEqualTo(BASE + "/activities/weather?day=2");
            assertThat(helper.route(trip(8), stops, 6, today, BASE).day().weatherHref())
                    .isEqualTo(BASE + "/activities/weather?day=6");
            RouteViewHelper.DayRoute later = helper.route(trip(8), stops, 7, today, BASE).day();
            assertThat(later.weatherHref()).isNull();
            assertThat(later.weatherNote()).isEqualTo("出發前 5 天內，這裡會顯示當天的天氣預報。");
        }

        @Test
        @DisplayName("no forecast for a day whose stops have no position, or that has no stops")
        void weather_needsAPosition() {
            ActivityResponse typed = stop("巷口的麵店", 1, 0);
            typed.setPlace(PlaceResponse.builder().name("巷口的麵店").build());

            RouteViewHelper.DayRoute day = helper.route(trip(2), List.of(typed), 1, START, BASE).day();
            assertThat(day.weatherHref()).isNull();
            assertThat(day.weatherNote()).isNull();
            assertThat(helper.route(trip(2), List.of(typed), 2, START, BASE).day().weatherHref()).isNull();
        }
    }

    @Test
    @DisplayName("dayOptions: one per day, the date as the value")
    void dayOptions() {
        assertThat(helper.dayOptions(trip(2), List.of(stop("late", 3, 0)))).containsExactly(
                new RouteViewHelper.DayOption("2026-04-11", "第 1 天　04/11 週六"),
                new RouteViewHelper.DayOption("2026-04-12", "第 2 天　04/12 週日"),
                new RouteViewHelper.DayOption("2026-04-13", "第 3 天　04/13 週一"));
        assertThat(helper.dayOptions(TripResponse.builder().build(), List.of())).isEmpty();
    }

    @Nested
    @DisplayName("detail")
    class Detail {

        @Test
        @DisplayName("what the stop is, when, the way to the next stop of the day, and its expenses")
        void full() {
            ActivityResponse temple = stop("淺草寺", 2, 0);
            temple.getPlace().setCategory("lodging");
            temple.getPlace().setAddress("東京都台東區");
            temple.getPlace().setLatitude(35.7148);
            temple.getPlace().setLongitude(139.7967);
            temple.getPlace().setGooglePlaceId("ChIJ a/b");
            temple.setStartTime(LocalTime.of(10, 30));
            temple.setEndTime(LocalTime.of(12, 0));
            temple.setDurationMinutes(90);
            temple.setNote("帶零錢");
            ActivityResponse tower = stop("晴空塔", 2, 1);
            tower.setTransportMode(TransportMode.WALKING);
            tower.setTransportDurationMinutes(40);
            tower.setTransportDistanceMeters(3100);
            tower.setTransportWarning(TransportWarning.UNREALISTIC_WALKING);
            UUID expenseId = UUID.randomUUID();
            ExpenseResponse expense = ExpenseResponse.builder().id(expenseId).description("香油錢")
                    .amount(new BigDecimal("500")).currency("JPY").category("FOOD").build();

            RouteViewHelper.StopDetail detail = helper.detail(trip(3), temple, List.of(tower, temple, stop("x", 1, 0)),
                    List.of(expense), BASE);

            assertThat(detail.id()).isEqualTo(temple.getId());
            assertThat(detail.name()).isEqualTo("淺草寺");
            assertThat(detail.category()).isEqualTo("住宿");
            assertThat(detail.icon()).isEqualTo("bed");
            assertThat(detail.address()).isEqualTo("東京都台東區");
            assertThat(detail.day()).isEqualTo(2);
            assertThat(detail.when()).isEqualTo("第 2 天　04/12 週日");
            assertThat(detail.time()).isEqualTo("10:30 到 12:00");
            assertThat(detail.stay()).isEqualTo("停留 90 分");
            assertThat(detail.note()).isEqualTo("帶零錢");
            assertThat(detail.mapHref())
                    .isEqualTo("https://www.google.com/maps/search/?api=1&query=35.7148,139.7967&query_place_id=ChIJ+a%2Fb");
            assertThat(detail.nextName()).isEqualTo("晴空塔");
            assertThat(detail.nextLeg()).isEqualTo(new RouteText.Leg("walk", "步行 40 分，3.1 km", false));
            assertThat(detail.nextWarning()).isEqualTo(TransportWarning.UNREALISTIC_WALKING.getDisplayMessage());
            assertThat(detail.expenses()).hasSize(1);
            assertThat(detail.expenses().get(0).title()).isEqualTo("香油錢");
            assertThat(detail.expenses().get(0).amount()).isEqualTo("¥500");
            assertThat(detail.expenses().get(0).icon()).isEqualTo("food");
            assertThat(detail.expenses().get(0).href()).isEqualTo(BASE + "/expenses/" + expenseId);
            assertThat(detail.listHref()).isEqualTo(BASE + "/activities?day=2");
        }

        @Test
        @DisplayName("the day's last stop, with nothing filled in: no next stop, no time, no note, no expenses")
        void bare() {
            ActivityResponse first = stop("淺草寺", 1, 0);
            ActivityResponse last = stop("巷口的麵店", 1, 1);
            last.setPlace(PlaceResponse.builder().name("巷口的 麵店").address(" ").build());
            last.setNote("  ");
            last.setStartTime(LocalTime.of(18, 0));
            last.setEndTime(LocalTime.of(18, 0));

            RouteViewHelper.StopDetail detail = helper.detail(trip(2), last, List.of(first, last, stop("x", 2, 0)), null, BASE);

            assertThat(detail.nextName()).isNull();
            assertThat(detail.nextLeg()).isNull();
            assertThat(detail.nextWarning()).isNull();
            assertThat(detail.address()).isNull();
            assertThat(detail.note()).isNull();
            assertThat(detail.stay()).isNull();
            // an end that is not after the start says nothing more than the start
            assertThat(detail.time()).isEqualTo("18:00");
            assertThat(detail.expenses()).isEmpty();
            // no position: the map is asked for the name
            assertThat(detail.mapHref()).isEqualTo("https://www.google.com/maps/search/?api=1&query=%E5%B7%B7%E5%8F%A3%E7%9A%84+%E9%BA%B5%E5%BA%97");
            assertThat(detail.category()).isEqualTo("景點");
        }

        @Test
        @DisplayName("a stop without a place: a stand-in name and no map")
        void noPlace() {
            ActivityResponse stop = ActivityResponse.builder().id(UUID.randomUUID()).day(1).build();

            RouteViewHelper.StopDetail detail = helper.detail(TripResponse.builder().build(), stop, List.of(stop), List.of(), BASE);

            assertThat(detail.name()).isEqualTo(RouteText.UNNAMED);
            assertThat(detail.mapHref()).isNull();
            assertThat(detail.when()).isEqualTo("第 1 天");
            assertThat(detail.time()).isNull();
        }
    }

    @Nested
    @DisplayName("shorter")
    class ShorterOrder {

        private final ActivityResponse a = stop("淺草寺", 1, 0);
        private final ActivityResponse b = stop("晴空塔", 1, 1);
        private final ActivityResponse c = stop("上野公園", 1, 2);

        private RouteOptimizationResponse result(boolean applied, List<UUID> order, double saved) {
            return RouteOptimizationResponse.builder()
                    .originalOrder(List.of(a.getId(), b.getId(), c.getId())).optimizedOrder(order)
                    .originalDistanceMeters(12400).optimizedDistanceMeters(12400 - saved)
                    .distanceSavedMeters(saved).savingsPercentage(saved / 124)
                    .optimizationApplied(applied).build();
        }

        @Test
        @DisplayName("a shorter order: the names and ids in the new order, and how much shorter")
        void shorter() {
            RouteViewHelper.Shorter shorter = helper.shorter(
                    result(true, List.of(a.getId(), c.getId(), b.getId()), 3300), List.of(a, b, c, stop("x", 2, 0)), 1);

            assertThat(shorter.shorter()).isTrue();
            assertThat(shorter.reason()).isNull();
            assertThat(shorter.day()).isEqualTo(1);
            assertThat(shorter.names()).containsExactly("淺草寺", "上野公園", "晴空塔");
            assertThat(shorter.ids()).isEqualTo(a.getId() + "," + c.getId() + "," + b.getId());
            assertThat(shorter.before()).isEqualTo("12.4 km");
            assertThat(shorter.after()).isEqualTo("9.1 km");
            assertThat(shorter.saved()).isEqualTo("少走 3.3 km（27%）");
            assertThat(shorter.note()).isEqualTo("距離是站與站之間的直線距離，實際路程會長一些。");
        }

        @Test
        @DisplayName("nothing to apply: the same order, nothing saved, or the optimiser did not run")
        void nothingToGain() {
            List<ActivityResponse> stops = List.of(a, b, c);
            List<UUID> same = List.of(a.getId(), b.getId(), c.getId());
            List<UUID> other = List.of(a.getId(), c.getId(), b.getId());

            assertThat(helper.shorter(result(true, same, 3300), stops, 1).shorter()).isFalse();
            assertThat(helper.shorter(result(true, other, 0.4), stops, 1).shorter()).isFalse();
            RouteViewHelper.Shorter notRun = helper.shorter(result(false, other, 3300), stops, 1);
            assertThat(notRun.shorter()).isFalse();
            assertThat(notRun.reason()).isEqualTo("現在的順序已經是最短的了。");
        }

        @Test
        @DisplayName("fewer than three stops: says the order needs no change")
        void tooFew() {
            RouteOptimizationResponse result = RouteOptimizationResponse.builder()
                    .originalOrder(List.of(a.getId(), b.getId())).optimizedOrder(List.of(a.getId(), b.getId())).build();

            assertThat(helper.shorter(result, List.of(a, b), 1).reason()).isEqualTo("這一天不到 3 站，順序不用調整。");
            assertThat(helper.shorter(RouteOptimizationResponse.builder().build(), List.of(), 1).names()).isEmpty();
        }

        @Test
        @DisplayName("a stop the day no longer has is left out of the names; many stops get a note that the order is rough")
        void edges() {
            List<UUID> order = new ArrayList<>(List.of(a.getId(), UUID.randomUUID(), b.getId()));
            assertThat(helper.shorter(result(true, order, 100), List.of(a, b), 1).names()).containsExactly("淺草寺", "晴空塔");

            List<ActivityResponse> many = new ArrayList<>();
            for (int index = 0; index < 16; index++) {
                many.add(stop("s" + index, 1, index));
            }
            List<UUID> ids = many.stream().map(ActivityResponse::getId).toList();
            RouteOptimizationResponse result = RouteOptimizationResponse.builder().originalOrder(ids).optimizedOrder(ids).build();
            assertThat(helper.shorter(result, many, 1).note()).contains("超過 15 站", "大致的參考");
        }
    }

    @Test
    @DisplayName("spotOf: the day's first stop with a position, in the route's order")
    void spotOf() {
        ActivityResponse typed = stop("巷口的麵店", 1, 0);
        typed.setPlace(PlaceResponse.builder().name("巷口的麵店").build());
        ActivityResponse temple = stop("淺草寺", 1, 2);
        ActivityResponse tower = stop("晴空塔", 1, 1);

        assertThat(helper.spotOf(List.of(typed, temple, tower), 1))
                .isEqualTo(new RouteViewHelper.Spot(36.7, 139.7, "晴空塔"));
        assertThat(helper.spotOf(List.of(typed), 1)).isNull();
        assertThat(helper.spotOf(List.of(temple), 2)).isNull();
        assertThat(helper.spotOf(null, 1)).isNull();
    }

    @Test
    @DisplayName("weather: the condition in the page's words, whole degrees, rain from 20 % on")
    void weather() {
        WeatherForecast rain = WeatherForecast.builder().condition("Rain").tempHigh(23.6).tempLow(16.4).rainProbability(0.62).build();
        assertThat(helper.weather(rain, "淺草寺"))
                .isEqualTo(new RouteViewHelper.Weather("rain", "雨", "24°", "16°", "降雨機率 62%", "淺草寺"));

        WeatherForecast clear = WeatherForecast.builder().condition("Clear").tempHigh(21).tempLow(12).rainProbability(0.19).build();
        assertThat(helper.weather(clear, "x"))
                .isEqualTo(new RouteViewHelper.Weather("sun", "晴", "21°", "12°", null, "x"));

        assertThat(helper.weather(WeatherForecast.builder().condition("Clouds").rainProbability(0.2).build(), "x").rain())
                .isEqualTo("降雨機率 20%");
        // a chance already given in per cent is taken as it is
        assertThat(helper.weather(WeatherForecast.builder().condition("Drizzle").rainProbability(45).build(), "x").rain())
                .isEqualTo("降雨機率 45%");
        assertThat(helper.weather(WeatherForecast.builder().condition("Thunderstorm").build(), "x").label()).isEqualTo("雷雨");
        assertThat(helper.weather(WeatherForecast.builder().condition("Snow").build(), "x").label()).isEqualTo("雪");
        assertThat(helper.weather(WeatherForecast.builder().condition("Mist").build(), "x").label()).isEqualTo("霧");
        assertThat(helper.weather(WeatherForecast.builder().condition("Tornado").build(), "x").label()).isEqualTo("多雲");
        assertThat(helper.weather(WeatherForecast.builder().build(), "x").icon()).isEqualTo("cloud");
        assertThat(helper.weather(null, "x")).isNull();
    }

    @Test
    @DisplayName("dateOf and listHref")
    void addresses() {
        assertThat(helper.dateOf(trip(3), 1)).isEqualTo(START);
        assertThat(helper.dateOf(trip(3), 3)).isEqualTo(START.plusDays(2));
        assertThat(helper.dateOf(TripResponse.builder().build(), 2)).isNull();
        assertThat(helper.listHref("/demo/trip", 2)).isEqualTo("/demo/trip/activities?day=2");
    }
}
