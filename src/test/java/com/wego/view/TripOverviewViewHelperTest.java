package com.wego.view;

import com.wego.domain.trip.TripPhase;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.DocumentResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.TodoStatus;
import com.wego.entity.TransportMode;
import com.wego.entity.TransportSource;
import com.wego.view.TripOverviewViewHelper.DayState;
import com.wego.view.TripOverviewViewHelper.Input;
import com.wego.view.TripOverviewViewHelper.Overview;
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
import static org.assertj.core.api.Assertions.within;

/**
 * What the trip overview shows, by where the trip is in time for the reader.
 *
 * The trip in these tests runs from 2026-04-10 (a Friday) to 2026-04-13.
 */
@DisplayName("TripOverviewViewHelper")
class TripOverviewViewHelperTest {

    private static final LocalDate START = LocalDate.of(2026, 4, 10);
    private static final LocalDate END = LocalDate.of(2026, 4, 13);
    private static final String BASE = "/trips/t1";
    private static final LocalTime NOON = LocalTime.NOON;

    private final TripOverviewViewHelper helper = new TripOverviewViewHelper();

    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();
    private final UUID zhe = UUID.randomUUID();

    private TripResponse trip() {
        return trip(START, END);
    }

    private TripResponse trip(LocalDate start, LocalDate end) {
        return TripResponse.builder()
                .id(UUID.randomUUID())
                .title("東京四天三夜自由行")
                .startDate(start)
                .endDate(end)
                .baseCurrency("JPY")
                .members(List.of(
                        TripResponse.MemberSummary.builder().userId(ming).nickname("小明").build(),
                        TripResponse.MemberSummary.builder().userId(mika).nickname("美香").build(),
                        TripResponse.MemberSummary.builder().userId(zhe).nickname("阿哲").isGhost(true).build()))
                .build();
    }

    private Overview on(LocalDate today) {
        return at(today, NOON, List.of());
    }

    private Overview at(LocalDate today, LocalTime now, List<ActivityResponse> stops) {
        return helper.build(new Input(trip(), BASE, today, now, stops, List.of(), List.of(), List.of(), null, null));
    }

    private ActivityResponse stop(int day, int order, String name, String start, Integer minutes) {
        return ActivityResponse.builder()
                .id(UUID.randomUUID())
                .day(day)
                .sortOrder(order)
                .place(PlaceResponse.builder().name(name).build())
                .startTime(start != null ? LocalTime.parse(start) : null)
                .durationMinutes(minutes)
                .build();
    }

    private TodoResponse todo(String title, TodoStatus status, LocalDate due) {
        return TodoResponse.builder().id(UUID.randomUUID()).title(title).status(status).dueDate(due).build();
    }

    private ExpenseResponse expense(String amount, String currency, LocalDate date) {
        return ExpenseResponse.builder().id(UUID.randomUUID()).amount(new BigDecimal(amount))
                .currency(currency).expenseDate(date).build();
    }

    @Nested
    @DisplayName("the phase")
    class Phase {

        @Test
        @DisplayName("the day before the trip is before it; only that part is built")
        void dayBefore() {
            Overview overview = on(START.minusDays(1));

            assertThat(overview.phase()).isEqualTo(TripPhase.BEFORE);
            assertThat(overview.phaseLabel()).isEqualTo("出發前");
            assertThat(overview.before()).isNotNull();
            assertThat(overview.during()).isNull();
            assertThat(overview.after()).isNull();
        }

        @Test
        @DisplayName("the first day and the last day are both during the trip")
        void firstAndLastDay() {
            Overview first = on(START);
            Overview last = on(END);

            assertThat(first.phase()).isEqualTo(TripPhase.DURING);
            assertThat(first.phaseLabel()).isEqualTo("旅途中");
            assertThat(first.during().day()).isEqualTo(1);
            assertThat(first.before()).isNull();
            assertThat(last.phase()).isEqualTo(TripPhase.DURING);
            assertThat(last.during().day()).isEqualTo(4);
        }

        @Test
        @DisplayName("the day after the last day the trip is over")
        void dayAfter() {
            Overview overview = on(END.plusDays(1));

            assertThat(overview.phase()).isEqualTo(TripPhase.AFTER);
            assertThat(overview.phaseLabel()).isEqualTo("回程後");
            assertThat(overview.after()).isNotNull();
            assertThat(overview.during()).isNull();
        }

        @Test
        @DisplayName("the same moment is two different days for two readers: each gets their own phase")
        void readersInDifferentZones() {
            // 2026-04-09 23:30 in Taipei is already 2026-04-10 00:30 in Tokyo
            assertThat(on(LocalDate.of(2026, 4, 9)).phase()).isEqualTo(TripPhase.BEFORE);
            assertThat(on(LocalDate.of(2026, 4, 10)).phase()).isEqualTo(TripPhase.DURING);
        }

        @Test
        @DisplayName("a trip without dates has not started and has no figures")
        void noDates() {
            Overview overview = helper.build(new Input(trip(null, null), BASE, START, NOON,
                    null, null, null, null, null, null));

            assertThat(overview.phase()).isEqualTo(TripPhase.BEFORE);
            assertThat(overview.stats()).isEmpty();
            assertThat(overview.before().days()).isEmpty();
            assertThat(overview.before().todos().total()).isZero();
        }

        @Test
        @DisplayName("the members' names are in the trip's order")
        void memberNames() {
            assertThat(on(START).memberNames()).containsExactly("小明", "美香", "阿哲");
        }
    }

    @Nested
    @DisplayName("the board")
    class Board {

        @Test
        @DisplayName("before: the days to go lead, then the two dates")
        void before() {
            var stats = on(START.minusDays(12)).stats();

            assertThat(stats).extracting(TripOverviewViewHelper.Stat::label).containsExactly("還有", "出發", "回程");
            assertThat(stats.get(0).value()).isEqualTo("12");
            assertThat(stats.get(0).unit()).isEqualTo("天");
            assertThat(stats.get(0).lead()).isTrue();
            assertThat(stats.get(1).value()).isEqualTo("04/10");
            assertThat(stats.get(2).value()).isEqualTo("04/13");
            assertThat(stats.get(1).lead()).isFalse();
        }

        @Test
        @DisplayName("the day before leaving there is 1 day to go")
        void oneDayToGo() {
            assertThat(on(START.minusDays(1)).stats().get(0).value()).isEqualTo("1");
        }

        @Test
        @DisplayName("during: which day it is leads, then the length and the way home")
        void during() {
            var stats = on(START.plusDays(1)).stats();

            assertThat(stats).extracting(TripOverviewViewHelper.Stat::label).containsExactly("今天", "共", "回程");
            assertThat(stats.get(0).prefix()).isEqualTo("第");
            assertThat(stats.get(0).value()).isEqualTo("2");
            assertThat(stats.get(0).lead()).isTrue();
            assertThat(stats.get(1).value()).isEqualTo("4");
        }

        @Test
        @DisplayName("after: the dates and the length, none of them leading")
        void after() {
            var stats = on(END.plusDays(30)).stats();

            assertThat(stats).extracting(TripOverviewViewHelper.Stat::label).containsExactly("出發", "回程", "共");
            assertThat(stats).noneMatch(TripOverviewViewHelper.Stat::lead);
        }

        @Test
        @DisplayName("a trip in another year says the year once, in the label; the figures stay short")
        void otherYear() {
            var stats = on(LocalDate.of(2027, 1, 5)).stats();

            assertThat(stats).extracting(TripOverviewViewHelper.Stat::label).containsExactly("2026 年出發", "回程", "共");
            assertThat(stats.get(0).value()).isEqualTo("04/10");
            assertThat(stats.get(1).value()).isEqualTo("04/13");
        }

        @Test
        @DisplayName("a trip over New Year says the year of the way home")
        void overNewYear() {
            TripResponse trip = trip(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2));

            var before = helper.build(new Input(trip, BASE, LocalDate.of(2026, 12, 1), NOON,
                    null, null, null, null, null, null)).stats();
            var during = helper.build(new Input(trip, BASE, LocalDate.of(2026, 12, 31), NOON,
                    null, null, null, null, null, null)).stats();
            var lastDay = helper.build(new Input(trip, BASE, LocalDate.of(2027, 1, 2), NOON,
                    null, null, null, null, null, null)).stats();

            assertThat(before).extracting(TripOverviewViewHelper.Stat::label).containsExactly("還有", "出發", "2027 年回程");
            assertThat(during).extracting(TripOverviewViewHelper.Stat::label).containsExactly("今天", "共", "2027 年回程");
            // On the last day the way home is this year again
            assertThat(lastDay).extracting(TripOverviewViewHelper.Stat::label).containsExactly("今天", "共", "回程");
        }
    }

    @Nested
    @DisplayName("before the trip")
    class BeforeTrip {

        private final LocalDate today = START.minusDays(5); // 2026-04-05

        private TripOverviewViewHelper.Before before(List<ActivityResponse> stops, List<TodoResponse> todos) {
            return helper.build(new Input(trip(), BASE, today, NOON, stops, todos, null, null, null, null)).before();
        }

        @Test
        @DisplayName("todos: the open ones are counted and the two most pressing are listed")
        void todos_mostPressingFirst() {
            var todos = before(List.of(), List.of(
                    todo("買保險", TodoStatus.PENDING, null),
                    todo("訂餐廳", TodoStatus.COMPLETED, today.minusDays(3)),
                    todo("換日圓", TodoStatus.IN_PROGRESS, today.plusDays(2)),
                    todo("訂門票", TodoStatus.PENDING, today.minusDays(1)))).todos();

            assertThat(todos.total()).isEqualTo(4);
            assertThat(todos.open()).isEqualTo(3);
            assertThat(todos.next()).extracting(TripOverviewViewHelper.TodoLine::title).containsExactly("訂門票", "換日圓");
            assertThat(todos.next().get(0).due()).isEqualTo("04/04");
            assertThat(todos.next().get(0).overdue()).isTrue();
            assertThat(todos.next().get(1).overdue()).isFalse();
        }

        @Test
        @DisplayName("todos: due today is not overdue; todos without a date keep the service's order")
        void todos_dueTodayAndUndated() {
            var todos = before(List.of(), List.of(
                    todo("第一件", TodoStatus.PENDING, null),
                    todo("第二件", TodoStatus.PENDING, null),
                    todo("今天到期", TodoStatus.PENDING, today))).todos();

            assertThat(todos.next()).extracting(TripOverviewViewHelper.TodoLine::title).containsExactly("今天到期", "第一件");
            assertThat(todos.next().get(0).overdue()).isFalse();
            assertThat(todos.next().get(1).due()).isNull();
        }

        @Test
        @DisplayName("todos: all done leaves nothing to list")
        void todos_allDone() {
            var todos = before(List.of(), List.of(todo("訂餐廳", TodoStatus.COMPLETED, null))).todos();

            assertThat(todos.total()).isEqualTo(1);
            assertThat(todos.open()).isZero();
            assertThat(todos.next()).isEmpty();
        }

        @Test
        @DisplayName("days: one for every day of the trip, with its stops and its way to the route")
        void days() {
            var before = before(List.of(
                    stop(1, 0, "淺草寺", "11:30", 90), stop(1, 1, "上野公園", "15:00", 120),
                    stop(3, 0, "築地", null, null)), List.of());

            assertThat(before.days()).hasSize(4);
            assertThat(before.days()).extracting(TripOverviewViewHelper.DayChip::stops).containsExactly(2, 0, 1, 0);
            assertThat(before.emptyDays()).isEqualTo(2);
            assertThat(before.days().get(0).date()).isEqualTo("04/10");
            assertThat(before.days().get(0).weekday()).isEqualTo("週五");
            assertThat(before.days().get(3).weekday()).isEqualTo("週一");
            assertThat(before.days().get(2).href()).isEqualTo("/trips/t1/activities?day=3");
        }

        @Test
        @DisplayName("days: a very long trip shows its first days only")
        void days_longTrip() {
            var overview = helper.build(new Input(trip(START, START.plusDays(199)), BASE, today, NOON,
                    List.of(), List.of(), null, null, null, null));

            assertThat(overview.before().days()).hasSize(TripOverviewViewHelper.DAYS_SHOWN);
        }

        @Test
        @DisplayName("waiting: the members who have a place in the trip but no account yet")
        void waiting() {
            assertThat(before(List.of(), List.of()).waiting()).containsExactly("阿哲");
        }
    }

    @Nested
    @DisplayName("during the trip")
    class DuringTrip {

        private final LocalDate today = START.plusDays(1); // day 2

        private final List<ActivityResponse> stops = List.of(
                stop(1, 0, "淺草寺", "11:30", 90),
                stop(2, 0, "明治神宮", "09:30", 90),
                stop(2, 1, "竹下通", "11:30", null),
                stop(2, 2, "澀谷 Sky", "14:00", 90),
                stop(3, 1, "teamLab", "10:30", 150),
                stop(3, 0, "築地場外市場", "08:00", 120));

        private TripOverviewViewHelper.During during(String now) {
            return at(today, LocalTime.parse(now), stops).during();
        }

        @Test
        @DisplayName("before the first stop: it is the next one, and there is no way to it yet")
        void ahead() {
            var during = during("08:00");

            assertThat(during.state()).isEqualTo(DayState.AHEAD);
            assertThat(during.now()).isNull();
            assertThat(during.next().name()).isEqualTo("明治神宮");
            assertThat(during.next().label()).isEqualTo("下一站");
            assertThat(during.next().time()).isEqualTo("09:30");
            assertThat(during.next().sub()).isEqualTo("停留 90 分");
            assertThat(during.leg()).isNull();
            assertThat(during.note()).isNull();
            assertThat(during.stops()).isEqualTo(3);
        }

        @Test
        @DisplayName("at a stop: from the minute it starts until it ends")
        void now() {
            var atStart = during("09:30");
            var lastMinute = during("10:59");

            assertThat(atStart.state()).isEqualTo(DayState.NOW);
            assertThat(atStart.now().name()).isEqualTo("明治神宮");
            assertThat(atStart.now().label()).isEqualTo("現在");
            assertThat(atStart.now().sub()).isEqualTo("停留到 11:00");
            assertThat(atStart.now().href()).startsWith("/trips/t1/activities/");
            assertThat(atStart.next().name()).isEqualTo("竹下通");
            assertThat(lastMinute.state()).isEqualTo(DayState.NOW);
        }

        @Test
        @DisplayName("between two stops: only the next one")
        void between() {
            var during = during("11:00");

            assertThat(during.state()).isEqualTo(DayState.BETWEEN);
            assertThat(during.now()).isNull();
            assertThat(during.next().name()).isEqualTo("竹下通");
        }

        @Test
        @DisplayName("a stop without an end lasts until the next one begins")
        void noEnd_untilNextStop() {
            var during = during("13:59");

            assertThat(during.state()).isEqualTo(DayState.NOW);
            assertThat(during.now().name()).isEqualTo("竹下通");
            assertThat(during.now().sub()).isNull();
            assertThat(during.next().name()).isEqualTo("澀谷 Sky");
        }

        @Test
        @DisplayName("after the last stop: the day is done and tomorrow's first stop is shown")
        void done_showsTomorrow() {
            var during = during("16:00");

            assertThat(during.state()).isEqualTo(DayState.DONE);
            assertThat(during.note()).isEqualTo("今天的 3 站都走完了。");
            assertThat(during.now()).isNull();
            assertThat(during.next().label()).isEqualTo("明天");
            assertThat(during.next().name()).isEqualTo("築地場外市場");
            assertThat(during.next().time()).isEqualTo("08:00");
            assertThat(during.leg()).isNull();
        }

        @Test
        @DisplayName("on the last day there is no tomorrow")
        void done_lastDay() {
            var during = at(END, LocalTime.of(23, 0), List.of(stop(4, 0, "東京車站", "14:00", 60))).during();

            assertThat(during.state()).isEqualTo(DayState.DONE);
            assertThat(during.next()).isNull();
        }

        @Test
        @DisplayName("nothing planned today")
        void none() {
            var during = at(END, NOON, stops).during();

            assertThat(during.state()).isEqualTo(DayState.NONE);
            assertThat(during.note()).isEqualTo("今天還沒有排行程。");
            assertThat(during.now()).isNull();
            assertThat(during.next()).isNull();
            assertThat(during.routeHref()).isEqualTo("/trips/t1/activities?day=4");
        }

        @Test
        @DisplayName("stops without times: now cannot be told")
        void untimed() {
            var during = at(today, NOON, List.of(stop(2, 0, "明治神宮", null, null), stop(2, 1, "竹下通", null, 60))).during();

            assertThat(during.state()).isEqualTo(DayState.UNTIMED);
            assertThat(during.note()).isEqualTo("今天排了 2 站，還沒有設定時間。");
            assertThat(during.now()).isNull();
            assertThat(during.next()).isNull();
        }

        @Test
        @DisplayName("a stop that runs past midnight lasts for the rest of the day")
        void pastMidnight() {
            var during = at(today, LocalTime.of(23, 50), List.of(stop(2, 0, "居酒屋", "23:00", 120))).during();

            assertThat(during.state()).isEqualTo(DayState.NOW);
            assertThat(during.now().sub()).isNull();
        }

        @Test
        @DisplayName("the way to the next stop is the one stored with that stop")
        void leg() {
            ActivityResponse sky = stop(2, 2, "澀谷 Sky", "14:00", 90);
            sky.setTransportMode(TransportMode.TRANSIT);
            sky.setTransportDurationMinutes(10);
            sky.setTransportDistanceMeters(2000);
            sky.setTransportSource(TransportSource.HAVERSINE);
            ActivityResponse cross = stop(2, 3, "澀谷十字路口", "16:00", 30);
            cross.setTransportMode(TransportMode.WALKING);
            cross.setTransportDurationMinutes(2);
            cross.setTransportDistanceMeters(150);
            cross.setTransportSource(TransportSource.GOOGLE_API);
            List<ActivityResponse> day = List.of(stop(2, 0, "明治神宮", "09:30", 90), sky, cross);

            var toSky = at(today, LocalTime.of(12, 0), day).during();
            var toCross = at(today, LocalTime.of(14, 30), day).during();

            assertThat(toSky.leg().text()).isEqualTo("大眾運輸 10 分，2 km");
            assertThat(toSky.leg().icon()).isEqualTo("train");
            assertThat(toSky.leg().estimated()).isTrue();
            assertThat(toCross.leg().text()).isEqualTo("步行 2 分，150 m");
            assertThat(toCross.leg().estimated()).isFalse();
        }

        @Test
        @DisplayName("a leg that is not worked out is not shown; a distance is written to one decimal")
        void leg_notCalculatedAndDistance() {
            ActivityResponse skipped = stop(2, 1, "竹下通", "11:30", 60);
            skipped.setTransportMode(TransportMode.NOT_CALCULATED);
            skipped.setTransportDurationMinutes(5);
            ActivityResponse far = stop(2, 2, "成田機場", "15:00", 60);
            far.setTransportMode(TransportMode.DRIVING);
            far.setTransportDurationMinutes(75);
            far.setTransportDistanceMeters(65450);
            List<ActivityResponse> day = List.of(stop(2, 0, "明治神宮", "09:30", 90), skipped, far);

            assertThat(at(today, LocalTime.of(11, 10), day).during().leg()).isNull();
            assertThat(at(today, LocalTime.of(13, 0), day).during().leg().text()).isEqualTo("開車 75 分，65.5 km");
        }

        @Test
        @DisplayName("a stop looks like its place's category; a place without a name still has one to show")
        void stopLook() {
            ActivityResponse lunch = stop(2, 0, "Bills 表參道", "12:30", 60);
            lunch.getPlace().setCategory("restaurant");
            ActivityResponse unnamed = stop(2, 1, null, "14:00", 60);

            var during = at(today, LocalTime.of(12, 45), List.of(lunch, unnamed)).during();

            assertThat(during.now().icon()).isEqualTo("food");
            assertThat(during.now().line()).isEqualTo("food");
            assertThat(during.next().name()).isEqualTo("還沒命名的地點");
            assertThat(during.next().icon()).isEqualTo("sight");
        }

        @Test
        @DisplayName("documents: the ones attached to today or to one of today's stops")
        void tickets() {
            ActivityResponse shrine = stop(2, 0, "明治神宮", "09:30", 90);
            DocumentResponse byDay = DocumentResponse.builder().id(UUID.randomUUID()).originalFileName("jr-pass.pdf")
                    .description("JR Pass 兌換券").relatedDay(2).mimeType("application/pdf").category("tickets").build();
            DocumentResponse byStop = DocumentResponse.builder().id(UUID.randomUUID()).originalFileName("ticket.png")
                    .relatedActivityId(shrine.getId()).relatedActivityName("明治神宮").mimeType("image/png").build();
            DocumentResponse otherDay = DocumentResponse.builder().id(UUID.randomUUID()).originalFileName("hotel.pdf")
                    .relatedDay(1).build();
            DocumentResponse loose = DocumentResponse.builder().id(UUID.randomUUID()).originalFileName("insurance.pdf").build();

            var during = helper.build(new Input(trip(), BASE, today, NOON, List.of(shrine), null, null,
                    List.of(byDay, byStop, otherDay, loose), null, null)).during();

            assertThat(during.tickets()).extracting(TripOverviewViewHelper.Ticket::title)
                    .containsExactly("JR Pass 兌換券", "ticket.png");
            assertThat(during.tickets().get(0).sub()).isEqualTo("PDF");
            assertThat(during.tickets().get(1).sub()).isEqualTo("圖片　明治神宮");
            // named and drawn as on the document page, and leading to the document itself
            assertThat(during.tickets()).extracting(TripOverviewViewHelper.Ticket::icon).containsExactly("ticket", "file");
            assertThat(during.tickets().get(0).href()).isEqualTo("/trips/t1/documents/" + byDay.getId());
        }

        @Test
        @DisplayName("spent today: only today's expenses, added per currency and never converted")
        void spent() {
            var during = helper.build(new Input(trip(), BASE, today, NOON, List.of(), null, List.of(
                    expense("2000", "JPY", today), expense("2400", "JPY", today),
                    expense("320", "TWD", today), expense("90000", "JPY", today.minusDays(1))),
                    null, null, null)).during();

            assertThat(during.spent()).containsExactly("¥4,400", "NT$320");
            assertThat(during.spentCount()).isEqualTo(3);
        }

        @Test
        @DisplayName("nothing spent today: zero in the trip's currency")
        void spent_nothing() {
            var during = at(today, NOON, List.of()).during();

            assertThat(during.spent()).containsExactly("¥0");
            assertThat(during.spentCount()).isZero();
        }
    }

    @Nested
    @DisplayName("after the trip")
    class AfterTrip {

        private final LocalDate today = END.plusDays(3);

        private SettlementResponse.SettlementItemResponse debt(UUID from, String fromName, String amount) {
            return SettlementResponse.SettlementItemResponse.builder()
                    .fromUserId(from).fromUserName(fromName).toUserId(ming).toUserName("小明")
                    .amount(new BigDecimal(amount)).build();
        }

        private TripOverviewViewHelper.After after(SettlementResponse settlement, CategoryBreakdownResponse categories) {
            return helper.build(new Input(trip(), BASE, today, NOON, null, null, null, null, settlement, categories)).after();
        }

        private CategoryBreakdownResponse.CategoryItem item(String category, String amount) {
            return CategoryBreakdownResponse.CategoryItem.builder().category(category).amount(new BigDecimal(amount)).build();
        }

        @Test
        @DisplayName("who still pays whom, the total, and each person's part")
        void debtsAndTotals() {
            var after = after(SettlementResponse.builder()
                    .settlements(List.of(debt(mika, "美香", "26833"), debt(zhe, "阿哲", "26934")))
                    .totalExpenses(new BigDecimal("173200")).baseCurrency("JPY").expenseCount(12).build(), null);

            assertThat(after.debtCount()).isEqualTo(2);
            assertThat(after.debts().get(0).from()).isEqualTo("美香");
            assertThat(after.debts().get(0).to()).isEqualTo("小明");
            assertThat(after.debts().get(0).amount()).isEqualTo("¥26,833");
            // The avatar colours are the members' places in the trip
            assertThat(after.debts().get(0).fromTone()).isEqualTo(1);
            assertThat(after.debts().get(0).toTone()).isZero();
            assertThat(after.debts().get(1).fromTone()).isEqualTo(2);
            assertThat(after.hasExpenses()).isTrue();
            assertThat(after.total()).isEqualTo("¥173,200");
            assertThat(after.people()).isEqualTo(3);
            assertThat(after.perPerson()).isEqualTo("¥57,733");
        }

        @Test
        @DisplayName("more debts than fit: the first ones are listed and all are counted")
        void manyDebts() {
            List<SettlementResponse.SettlementItemResponse> debts = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                debts.add(debt(mika, "美香", "100"));
            }
            var after = after(SettlementResponse.builder().settlements(debts)
                    .totalExpenses(new BigDecimal("500")).expenseCount(5).build(), null);

            assertThat(after.debts()).hasSize(TripOverviewViewHelper.DEBTS_SHOWN);
            assertThat(after.debtCount()).isEqualTo(5);
        }

        @Test
        @DisplayName("everything paid: no debts, the totals stay")
        void settled() {
            var after = after(SettlementResponse.builder().settlements(List.of())
                    .totalExpenses(new BigDecimal("9000")).expenseCount(2).build(), null);

            assertThat(after.debts()).isEmpty();
            assertThat(after.debtCount()).isZero();
            assertThat(after.hasExpenses()).isTrue();
            assertThat(after.total()).isEqualTo("¥9,000");
        }

        @Test
        @DisplayName("nothing recorded, or the settlement could not be loaded: zero, and nothing to settle")
        void noExpenses() {
            var empty = after(SettlementResponse.builder().settlements(List.of())
                    .totalExpenses(BigDecimal.ZERO).expenseCount(0).build(), null);
            var missing = after(null, null);

            assertThat(empty.hasExpenses()).isFalse();
            assertThat(empty.total()).isEqualTo("¥0");
            assertThat(empty.shares()).isEmpty();
            assertThat(missing.hasExpenses()).isFalse();
            assertThat(missing.debts()).isEmpty();
            assertThat(missing.perPerson()).isEqualTo("¥0");
        }

        @Test
        @DisplayName("where the money went: largest first, pieces laid end to end across the bar")
        void shares() {
            var shares = after(null, CategoryBreakdownResponse.builder().categories(List.of(
                    item("FOOD", "3000"), item("ACCOMMODATION", "6000"), item("SHOPPING", "0"),
                    item("TRANSPORT", "1000"))).build()).shares();

            assertThat(shares).extracting(ExpenseChartViewHelper.Share::label).containsExactly("住宿", "餐飲", "交通");
            assertThat(shares).extracting(ExpenseChartViewHelper.Share::percent).containsExactly("60%", "30%", "10%");
            assertThat(shares.get(0).amount()).isEqualTo("¥6,000");
            assertThat(shares.get(0).line()).isEqualTo("stay");
            assertThat(shares.get(0).x()).isZero();
            assertThat(shares.get(1).x()).isCloseTo(60, within(0.01));
            assertThat(shares.get(2).x()).isCloseTo(90, within(0.01));
            assertThat(shares.get(2).x() + shares.get(2).width()).isCloseTo(100, within(0.05));
        }

        @Test
        @DisplayName("a part too small to round to one percent says so instead of 0%")
        void shares_tiny() {
            var shares = after(null, CategoryBreakdownResponse.builder().categories(List.of(
                    item("ACCOMMODATION", "99700"), item("HEALTH", "300"))).build()).shares();

            assertThat(shares.get(1).label()).isEqualTo("健康");
            assertThat(shares.get(1).percent()).isEqualTo("<1%");
        }
    }
}
