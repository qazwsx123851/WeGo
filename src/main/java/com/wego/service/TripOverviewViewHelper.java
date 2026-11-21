package com.wego.service;

import com.wego.domain.trip.TripPhase;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.DocumentResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.TodoStatus;
import com.wego.entity.TransportSource;
import com.wego.util.MoneyFormat;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Turns a trip into what its overview shows (templates/trip/view.html).
 *
 * The overview is one page with three contents, by where the trip is in time for the
 * person looking at it (docs/ui-design-guide.md, section 5):
 * - before it starts: the days to go, what is still to be done, how full each day is,
 *   who has not joined yet;
 * - while it is under way: the stop one is at and the next one, how to get there, the
 *   documents needed today, what was spent today;
 * - after it is over: what is still owed, what the trip cost, where the money went.
 *
 * No services here: the controller loads what the phase needs and this class shapes it,
 * so the product's trips and the demo trip are shown by the same code.
 *
 * @contract
 *   - calledBy: TripController#showTripDetail, DemoTripController#showDemoTrip
 */
@Component
public class TripOverviewViewHelper {

    /** How many open todos the overview lists before 「全部」. */
    static final int TODOS_SHOWN = 2;

    /** How many open debts the overview lists before 「去結算」. */
    static final int DEBTS_SHOWN = 3;

    /** A trip longer than this shows its first days only: the row of days is a glance, not a calendar. */
    static final int DAYS_SHOWN = 60;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM/dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final String WEEKDAYS = "一二三四五六日";
    private static final int METERS_PER_KM = 1000;

    /**
     * What the overview is built from. The lists a phase does not show may be null.
     *
     * @param trip the trip, with its members
     * @param tripBase where the trip's pages start: /trips/{id}, or /demo/trip
     * @param today the day it is for the reader
     * @param now the time it is for the reader
     * @param activities the trip's stops (before, during)
     * @param todos the trip's todos (before)
     * @param expenses the trip's expenses (during)
     * @param documents the trip's documents (during)
     * @param settlement who owes whom, and the trip's total (after)
     * @param categories the total by category (after)
     */
    public record Input(TripResponse trip, String tripBase, LocalDate today, LocalTime now,
                        List<ActivityResponse> activities, List<TodoResponse> todos,
                        List<ExpenseResponse> expenses, List<DocumentResponse> documents,
                        SettlementResponse settlement, CategoryBreakdownResponse categories) {}

    /**
     * One figure on the trip's board.
     *
     * @param label what the figure is: 「還有」「出發」
     * @param prefix a word in front of the figure (「第」), or null
     * @param value the figure: 「12」「04/10」
     * @param unit what follows it (「天」), or null
     * @param lead true for the figure the phase is about; it is shown large
     */
    public record Stat(String label, String prefix, String value, String unit, boolean lead) {}

    /** An open todo: what, by when (「04/08」 or null), whether that day has passed. */
    public record TodoLine(String title, String due, boolean overdue) {}

    /** The todos at a glance: how many there are, how many are open, the first open ones. */
    public record TodoPeek(long total, long open, List<TodoLine> next) {}

    /** One day of the trip and how many stops it has. */
    public record DayChip(int day, String date, String weekday, int stops, String href) {}

    /**
     * Before the trip.
     *
     * @param todos the todos at a glance
     * @param days every day with its number of stops
     * @param emptyDays how many days have no stop yet
     * @param waiting the names of members who have a place in the trip but have not joined
     */
    public record Before(TodoPeek todos, List<DayChip> days, int emptyDays, List<String> waiting) {}

    /** Where the reader is in today's route. */
    public enum DayState {
        /** Nothing is planned today. */
        NONE,
        /** Stops are planned but none has a time, so "now" cannot be told. */
        UNTIMED,
        /** The first stop is still to come. */
        AHEAD,
        /** At a stop. */
        NOW,
        /** On the way: one stop is over, the next has not begun. */
        BETWEEN,
        /** The last stop is over; "next" is then tomorrow's first stop, when there is one. */
        DONE
    }

    /**
     * A stop on the overview.
     *
     * @param label 「現在」, 「下一站」, or 「明天」 for tomorrow's first stop once today's are over
     * @param time when it starts: 「14:00」
     * @param name the place
     * @param sub 「停留到 15:30」「停留 60 分」, or null
     * @param icon the category's icon
     * @param line the category's line colour
     * @param href where the stop opens
     */
    public record Stop(String label, String time, String name, String sub, String icon, String line, String href) {}

    /** The way to the next stop: 「步行 6 分，450 m」; estimated when it was not looked up. */
    public record Leg(String icon, String text, boolean estimated) {}

    /** A document needed today. */
    public record Ticket(String title, String sub, String icon, String href) {}

    /**
     * During the trip.
     *
     * @param day which day of the trip today is, from 1
     * @param state where the reader is in today's route
     * @param note what to say when there is no stop to show, or null
     * @param now the stop one is at, or null
     * @param next the stop after it; tomorrow's first stop once today's are over; or null
     * @param leg the way to the next stop, or null
     * @param stops how many stops today has
     * @param routeHref today's route
     * @param tickets the documents attached to today or to one of today's stops
     * @param spent what was spent today: 「¥4,500」, 「¥4,500＋NT$320」 with more than one currency
     * @param spentCount how many expenses that is
     */
    public record During(int day, DayState state, String note, Stop now, Stop next, Leg leg, int stops,
                         String routeHref, List<Ticket> tickets, String spent, int spentCount) {}

    /** Who still pays whom. The tones are the avatar colours of the two people. */
    public record Debt(String from, int fromTone, String to, int toTone, String amount) {}

    /**
     * One category's part of the total.
     *
     * @param label the category: 「餐飲」
     * @param icon its icon
     * @param line its line colour
     * @param amount 「¥39,100」
     * @param percent 「23%」; 「&lt;1%」 for a part too small to round to one
     * @param x where its piece of the bar starts, 0 … 100
     * @param width how wide the piece is, 0 … 100
     */
    public record Share(String label, String icon, String line, String amount, String percent,
                        double x, double width) {}

    /**
     * After the trip.
     *
     * @param debts the first open debts
     * @param debtCount how many debts are open
     * @param hasExpenses false when nothing was recorded
     * @param total what the trip cost
     * @param perPerson the total divided by the number of members
     * @param people the number of members
     * @param shares the total by category, largest first
     */
    public record After(List<Debt> debts, int debtCount, boolean hasExpenses, String total, String perPerson,
                        int people, List<Share> shares) {}

    /**
     * The overview. Exactly one of before, during and after is set: the one for the phase.
     *
     * @param phase where the trip is in time
     * @param phaseLabel 「出發前」「旅途中」「回程後」
     * @param stats the figures on the board; none for a trip without dates
     * @param memberNames the members' names, in the trip's order
     */
    public record Overview(TripPhase phase, String phaseLabel, List<Stat> stats, List<String> memberNames,
                           Before before, During during, After after) {}

    /**
     * Builds the overview of a trip.
     *
     * @contract
     *   - pre: input.trip, input.tripBase, input.today and input.now are not null
     *   - post: phase is {@link TripPhase#of} for input.today; the first and the last day
     *           of the trip are both "during"
     *   - post: only the part for that phase is set
     *   - calledBy: TripController#showTripDetail, DemoTripController#showDemoTrip
     *
     * @param input the trip and what was loaded for it
     * @return the overview
     */
    public Overview build(Input input) {
        TripResponse trip = input.trip();
        LocalDate start = trip.getStartDate();
        LocalDate end = trip.getEndDate() != null ? trip.getEndDate() : start;
        TripPhase phase = TripPhase.of(start, trip.getEndDate(), input.today());
        int days = start != null ? (int) ChronoUnit.DAYS.between(start, end) + 1 : 0;

        List<TripResponse.MemberSummary> members = orEmpty(trip.getMembers());
        List<String> memberNames = members.stream().map(TripResponse.MemberSummary::getNickname).toList();

        return new Overview(
                phase,
                switch (phase) {
                    case BEFORE -> "出發前";
                    case DURING -> "旅途中";
                    case AFTER -> "回程後";
                },
                stats(phase, start, end, days, input.today()),
                memberNames,
                phase == TripPhase.BEFORE ? before(input, start, days, members) : null,
                phase == TripPhase.DURING ? during(input, start) : null,
                phase == TripPhase.AFTER ? after(input, members) : null);
    }

    // ========== The board ==========

    private List<Stat> stats(TripPhase phase, LocalDate start, LocalDate end, int days, LocalDate today) {
        if (start == null) {
            return List.of();
        }
        // The year is said once, in the label of the first date that is not in this year:
        // 「2027 年出發 03/15」「回程 03/19」. In the figure it would make the row too long
        // for a phone.
        boolean showsStart = phase != TripPhase.DURING;
        Stat leaves = new Stat(dated("出發", start, today.getYear()), null, DAY.format(start), null, false);
        Stat returns = new Stat(dated("回程", end, showsStart ? start.getYear() : today.getYear()),
                null, DAY.format(end), null, false);
        Stat inAll = new Stat("共", null, String.valueOf(days), "天", false);

        return switch (phase) {
            case BEFORE -> List.of(
                    new Stat("還有", null, String.valueOf(ChronoUnit.DAYS.between(today, start)), "天", true),
                    leaves, returns);
            case DURING -> List.of(
                    new Stat("今天", "第", String.valueOf(ChronoUnit.DAYS.between(start, today) + 1), "天", true),
                    inAll, returns);
            case AFTER -> List.of(leaves, returns, inAll);
        };
    }

    /** 「出發」, or 「2027 年出發」 when the date is in another year than the one the reader has in mind. */
    private String dated(String label, LocalDate date, int yearInMind) {
        return date.getYear() == yearInMind ? label : date.getYear() + " 年" + label;
    }

    private String weekday(LocalDate date) {
        return "週" + WEEKDAYS.charAt(date.getDayOfWeek().getValue() - 1);
    }

    // ========== Before ==========

    private Before before(Input input, LocalDate start, int days, List<TripResponse.MemberSummary> members) {
        List<DayChip> chips = dayChips(input, start, days);
        int emptyDays = (int) chips.stream().filter(chip -> chip.stops() == 0).count();
        List<String> waiting = members.stream()
                .filter(TripResponse.MemberSummary::isGhost)
                .map(TripResponse.MemberSummary::getNickname)
                .toList();
        return new Before(todoPeek(orEmpty(input.todos()), input.today()), chips, emptyDays, waiting);
    }

    /**
     * The open todos, most pressing first: the overdue ones, then by due date, the ones
     * without a date last. Todos that tie keep the order the service gave them.
     */
    private TodoPeek todoPeek(List<TodoResponse> todos, LocalDate today) {
        List<TodoResponse> open = todos.stream()
                .filter(todo -> todo.getStatus() != TodoStatus.COMPLETED)
                .sorted(Comparator.comparing(TodoResponse::getDueDate,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        List<TodoLine> next = open.stream()
                .limit(TODOS_SHOWN)
                .map(todo -> new TodoLine(
                        todo.getTitle(),
                        todo.getDueDate() != null ? DAY.format(todo.getDueDate()) : null,
                        todo.getDueDate() != null && todo.getDueDate().isBefore(today)))
                .toList();
        return new TodoPeek(todos.size(), open.size(), next);
    }

    private List<DayChip> dayChips(Input input, LocalDate start, int days) {
        if (start == null) {
            return List.of();
        }
        Map<Integer, Long> stopsByDay = orEmpty(input.activities()).stream()
                .collect(Collectors.groupingBy(ActivityResponse::getDay, Collectors.counting()));

        List<DayChip> chips = new ArrayList<>();
        for (int day = 1; day <= Math.min(days, DAYS_SHOWN); day++) {
            LocalDate date = start.plusDays(day - 1L);
            chips.add(new DayChip(day, DAY.format(date), weekday(date),
                    stopsByDay.getOrDefault(day, 0L).intValue(), routeHref(input.tripBase(), day)));
        }
        return List.copyOf(chips);
    }

    // ========== During ==========

    private During during(Input input, LocalDate start) {
        int day = (int) ChronoUnit.DAYS.between(start, input.today()) + 1;
        List<ActivityResponse> today = orEmpty(input.activities()).stream()
                .filter(activity -> activity.getDay() == day)
                .sorted(Comparator.comparingInt(ActivityResponse::getSortOrder))
                .toList();
        List<ActivityResponse> timed = today.stream()
                .filter(activity -> activity.getStartTime() != null)
                .sorted(Comparator.comparing(ActivityResponse::getStartTime))
                .toList();

        ActivityResponse current = null;
        ActivityResponse upcoming = null;
        for (int i = 0; i < timed.size(); i++) {
            ActivityResponse stop = timed.get(i);
            if (stop.getStartTime().isAfter(input.now())) {
                upcoming = stop;
                break;
            }
            LocalTime until = endOf(stop);
            if (until == null && i + 1 < timed.size()) {
                // No end given: the stop lasts until the next one begins
                until = timed.get(i + 1).getStartTime();
            }
            current = until == null || input.now().isBefore(until) ? stop : null;
        }

        DayState state;
        String note = null;
        ActivityResponse tomorrow = null;
        if (today.isEmpty()) {
            state = DayState.NONE;
            note = "今天還沒有排行程。";
        } else if (timed.isEmpty()) {
            state = DayState.UNTIMED;
            note = "今天排了 " + today.size() + " 站，還沒有設定時間。";
        } else if (current != null) {
            state = DayState.NOW;
        } else if (upcoming == null) {
            state = DayState.DONE;
            note = "今天的 " + today.size() + " 站都走完了。";
            tomorrow = firstStopOf(input.activities(), day + 1);
        } else {
            state = upcoming == timed.get(0) ? DayState.AHEAD : DayState.BETWEEN;
        }

        Set<UUID> todaysStops = today.stream().map(ActivityResponse::getId).collect(Collectors.toSet());
        List<Ticket> tickets = orEmpty(input.documents()).stream()
                .filter(doc -> (doc.getRelatedDay() != null && doc.getRelatedDay() == day)
                        || (doc.getRelatedActivityId() != null && todaysStops.contains(doc.getRelatedActivityId())))
                .map(doc -> ticket(doc, input.tripBase()))
                .toList();

        List<ExpenseResponse> spentToday = orEmpty(input.expenses()).stream()
                .filter(expense -> input.today().equals(expense.getExpenseDate()))
                .toList();

        return new During(day, state, note,
                current != null ? nowStop(current, input.tripBase()) : null,
                upcoming != null ? nextStop("下一站", upcoming, input.tripBase())
                        : tomorrow != null ? nextStop("明天", tomorrow, input.tripBase()) : null,
                upcoming != null && upcoming != timed.get(0) ? leg(upcoming) : null,
                today.size(),
                routeHref(input.tripBase(), day),
                tickets,
                spent(spentToday, input.trip().getBaseCurrency()),
                spentToday.size());
    }

    /**
     * When a stop ends: its end time, or its start plus how long it lasts. Null when neither
     * is known, or when the stop runs past midnight (it then lasts for the rest of the day).
     */
    private LocalTime endOf(ActivityResponse stop) {
        LocalTime until = stop.getEndTime();
        if (until == null && stop.getDurationMinutes() != null) {
            until = stop.getStartTime().plusMinutes(stop.getDurationMinutes());
        }
        return until != null && until.isAfter(stop.getStartTime()) ? until : null;
    }

    private Stop nowStop(ActivityResponse stop, String tripBase) {
        LocalTime until = endOf(stop);
        return stop("現在", stop, until != null ? "停留到 " + TIME.format(until) : null, tripBase);
    }

    /** The first stop of a day that has a time; null when the day has none (or is past the trip's end). */
    private ActivityResponse firstStopOf(List<ActivityResponse> activities, int day) {
        return orEmpty(activities).stream()
                .filter(activity -> activity.getDay() == day && activity.getStartTime() != null)
                .min(Comparator.comparing(ActivityResponse::getStartTime))
                .orElse(null);
    }

    private Stop nextStop(String label, ActivityResponse stop, String tripBase) {
        String sub = null;
        if (stop.getDurationMinutes() != null && stop.getDurationMinutes() > 0) {
            sub = "停留 " + stop.getDurationMinutes() + " 分";
        } else if (endOf(stop) != null) {
            sub = "到 " + TIME.format(endOf(stop));
        }
        return stop(label, stop, sub, tripBase);
    }

    private Stop stop(String label, ActivityResponse stop, String sub, String tripBase) {
        CategoryLook look = CategoryLook.ofPlace(stop.getPlace() != null ? stop.getPlace().getCategory() : null);
        String name = stop.getPlace() != null && stop.getPlace().getName() != null
                ? stop.getPlace().getName() : "還沒命名的地點";
        return new Stop(label, TIME.format(stop.getStartTime()), name, sub, look.icon(), look.line(),
                tripBase + "/activities/" + stop.getId());
    }

    /** The way to a stop is stored with that stop. */
    private Leg leg(ActivityResponse to) {
        CategoryLook look = CategoryLook.ofTransport(to.getTransportMode());
        if (look == null || to.getTransportDurationMinutes() == null) {
            return null;
        }
        StringBuilder text = new StringBuilder(look.label())
                .append(' ').append(to.getTransportDurationMinutes()).append(" 分");
        Integer meters = to.getTransportDistanceMeters();
        if (meters != null && meters > 0) {
            text.append('，').append(distance(meters));
        }
        return new Leg(look.icon(), text.toString(), to.getTransportSource() == TransportSource.HAVERSINE);
    }

    private String distance(int meters) {
        if (meters < METERS_PER_KM) {
            return meters + " m";
        }
        BigDecimal km = BigDecimal.valueOf(meters).divide(BigDecimal.valueOf(METERS_PER_KM), 1, RoundingMode.HALF_UP);
        return km.stripTrailingZeros().toPlainString() + " km";
    }

    private Ticket ticket(DocumentResponse doc, String tripBase) {
        String title = doc.getDescription() != null && !doc.getDescription().isBlank()
                ? doc.getDescription() : doc.getOriginalFileName();
        String kind = doc.isPdf() ? "PDF" : doc.isImage() ? "圖片" : "檔案";
        String sub = doc.getRelatedActivityName() != null ? kind + "　" + doc.getRelatedActivityName() : kind;
        return new Ticket(title, sub, "ticket", tripBase + "/documents");
    }

    /**
     * Amounts are added per currency and never converted here: the figure is exactly what
     * was typed in, also when today's rate is not known.
     */
    private String spent(List<ExpenseResponse> expenses, String baseCurrency) {
        Map<String, BigDecimal> byCurrency = new LinkedHashMap<>();
        for (ExpenseResponse expense : expenses) {
            if (expense.getAmount() != null) {
                String currency = expense.getCurrency() != null ? expense.getCurrency() : baseCurrency;
                byCurrency.merge(currency, expense.getAmount(), BigDecimal::add);
            }
        }
        if (byCurrency.isEmpty()) {
            return MoneyFormat.format(BigDecimal.ZERO, baseCurrency);
        }
        return byCurrency.entrySet().stream()
                .map(entry -> MoneyFormat.format(entry.getValue(), entry.getKey()))
                .collect(Collectors.joining("＋"));
    }

    // ========== After ==========

    private After after(Input input, List<TripResponse.MemberSummary> members) {
        SettlementResponse settlement = input.settlement();
        String currency = input.trip().getBaseCurrency();
        int people = Math.max(members.size(), 1);

        List<SettlementResponse.SettlementItemResponse> open =
                settlement != null ? orEmpty(settlement.getSettlements()) : List.of();
        List<Debt> debts = open.stream()
                .limit(DEBTS_SHOWN)
                .map(item -> new Debt(
                        item.getFromUserName(), TodoViewHelper.toneOf(item.getFromUserId(), members),
                        item.getToUserName(), TodoViewHelper.toneOf(item.getToUserId(), members),
                        MoneyFormat.format(item.getAmount(), currency)))
                .toList();

        BigDecimal total = settlement != null && settlement.getTotalExpenses() != null
                ? settlement.getTotalExpenses() : BigDecimal.ZERO;
        BigDecimal perPerson = total.divide(BigDecimal.valueOf(people),
                MoneyFormat.fractionDigits(currency), RoundingMode.HALF_UP);

        return new After(debts, open.size(),
                settlement != null && settlement.getExpenseCount() > 0,
                MoneyFormat.format(total, currency),
                MoneyFormat.format(perPerson, currency),
                people,
                shares(input.categories(), currency));
    }

    /** The pieces of the bar, largest first, laid end to end from 0 to 100. */
    private List<Share> shares(CategoryBreakdownResponse breakdown, String currency) {
        if (breakdown == null || breakdown.getCategories() == null) {
            return List.of();
        }
        List<CategoryBreakdownResponse.CategoryItem> items = breakdown.getCategories().stream()
                .filter(item -> item.getAmount() != null && item.getAmount().signum() > 0)
                .sorted(Comparator.comparing(CategoryBreakdownResponse.CategoryItem::getAmount).reversed())
                .toList();
        BigDecimal total = items.stream()
                .map(CategoryBreakdownResponse.CategoryItem::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) {
            return List.of();
        }

        List<Share> shares = new ArrayList<>();
        double x = 0;
        for (CategoryBreakdownResponse.CategoryItem item : items) {
            CategoryLook look = CategoryLook.ofExpense(item.getCategory());
            double width = item.getAmount().multiply(BigDecimal.valueOf(100))
                    .divide(total, 2, RoundingMode.HALF_UP).doubleValue();
            long percent = Math.round(width);
            shares.add(new Share(look.label(), look.icon(), look.line(),
                    MoneyFormat.format(item.getAmount(), currency),
                    percent < 1 ? "<1%" : percent + "%",
                    Math.round(x * 100) / 100.0, width));
            x += width;
        }
        return List.copyOf(shares);
    }

    // ========== Shared ==========

    private String routeHref(String tripBase, int day) {
        return tripBase + "/activities?day=" + day;
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list != null ? list : List.of();
    }
}
