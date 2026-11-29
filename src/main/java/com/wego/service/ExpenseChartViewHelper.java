package com.wego.service;

import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.MemberStatisticsResponse;
import com.wego.dto.response.TrendResponse;
import com.wego.dto.response.TripResponse;
import com.wego.util.MoneyFormat;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The pictures of spending: where the money went, how much each day, who paid.
 *
 * Works out the figures and the coordinates; the templates draw them as SVG and say the
 * same in words next to it, so nothing is told by colour or shape alone. The trip's
 * expenses, the viewer's own spending and the sample trip all go through here.
 *
 * @contract
 *   - invariant: pure — no repository, no clock; "today" is handed in
 *   - calledBy: ExpenseWebController, PersonalExpenseWebController, the demo controllers,
 *               TripOverviewViewHelper
 */
@Component
public class ExpenseChartViewHelper {

    private static final String WEEKDAYS = "一二三四五六日";

    /** How wide one day is in the picture's own units, and how wide its bar. */
    static final double DAY_WIDTH = 10;
    static final double BAR_WIDTH = 6;
    /** The picture is 100 units high; a day with any spending is at least this high. */
    static final double HEIGHT = 100;
    static final double MIN_BAR = 2;
    /** Up to this many days every day is named under the picture; beyond it, every other one. */
    static final int EVERY_DAY_UP_TO = 14;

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
     * One day of the trip in the picture of daily spending.
     *
     * @param label the day under its bar: 「4/11」; empty when this day is not named (a long trip
     *              names every other day)
     * @param name the day and what was spent, for the bar's tooltip: 「4/11（六） ¥4,500」
     * @param x where the bar starts
     * @param y where the bar's top is (0 is the top of the picture)
     * @param height how high the bar is; 0 for a day without spending (no bar is drawn)
     * @param today true for the viewer's today
     */
    public record Day(String label, String name, double x, double y, double height, boolean today) {}

    /**
     * How much was spent each day.
     *
     * @param days the days, first to last; empty when there is nothing to draw
     * @param width the picture's width in its own units (its height is 100)
     * @param barWidth how wide a bar is
     * @param averageY where the line of the average is
     * @param average 「¥18,200」: the total divided by the days shown
     * @param peak 「¥52,300」: the most spent in one day
     * @param peakDay 「4/11（六）」
     * @param summary the picture in a sentence, for someone who cannot see it
     */
    public record Daily(List<Day> days, double width, double barWidth, double averageY, String average,
                        String peak, String peakDay, String summary) {

        public boolean any() {
            return !days.isEmpty();
        }
    }

    /**
     * What one person paid up front.
     *
     * @param name the person
     * @param tone their avatar colour
     * @param ghost true for someone without an account
     * @param paid 「¥96,000」
     * @param count 「3 筆」
     * @param percent 「62%」 of everything that was paid
     * @param width the same as a number, 0 … 100, for the bar
     */
    public record Payer(String name, int tone, boolean ghost, String paid, String count, String percent,
                        double width) {}

    /**
     * The trip's spending in three pictures.
     *
     * @param shares where the money went
     * @param daily how much each day
     * @param payers who paid up front
     */
    public record Stats(List<Share> shares, Daily daily, List<Payer> payers) {

        /** False when there is nothing to show at all. */
        public boolean any() {
            return !shares.isEmpty() || daily.any() || !payers.isEmpty();
        }
    }

    /** What one person paid up front, before it is drawn. */
    private record Paid(UUID id, String name, boolean ghost, BigDecimal amount, int count) {}

    /**
     * The trip's statistics, from the figures the statistics service works out (already in
     * the trip's currency).
     *
     * @contract
     *   - post: a part whose figures are missing (null) is empty; the others still show
     *
     * @param categories the total by category, may be null
     * @param trend the total by day, may be null
     * @param members the figures per member, may be null
     * @param trip the trip
     * @param today the viewer's today
     * @return the three pictures
     */
    public Stats stats(CategoryBreakdownResponse categories, TrendResponse trend, MemberStatisticsResponse members,
                       TripResponse trip, LocalDate today) {
        String currency = trip.getBaseCurrency();
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        if (categories != null && categories.getCategories() != null) {
            for (CategoryBreakdownResponse.CategoryItem item : categories.getCategories()) {
                if (item.getAmount() != null) {
                    byCategory.merge(item.getCategory() != null ? item.getCategory() : "", item.getAmount(), BigDecimal::add);
                }
            }
        }
        Map<LocalDate, BigDecimal> byDay = new TreeMap<>();
        if (trend != null && trend.getDataPoints() != null) {
            for (TrendResponse.TrendItem point : trend.getDataPoints()) {
                if (point.getDate() != null && point.getAmount() != null) {
                    byDay.merge(point.getDate(), point.getAmount(), BigDecimal::add);
                }
            }
        }
        List<Paid> paid = new ArrayList<>();
        if (members != null && members.getMembers() != null) {
            for (MemberStatisticsResponse.MemberItem member : members.getMembers()) {
                if (member.getTotalPaid() != null) {
                    paid.add(new Paid(member.getUserId(), member.getNickname(), member.isGhost(),
                            member.getTotalPaid(), member.getExpenseCount()));
                }
            }
        }
        return new Stats(shares(byCategory, currency),
                daily(byDay, trip.getStartDate(), trip.getEndDate(), today, currency),
                payers(paid, trip.getMembers(), currency));
    }

    /**
     * The statistics of a list of expenses that are all in the trip's currency (the sample
     * trip, which has no statistics service behind it).
     *
     * @contract
     *   - pre: every expense is in the trip's currency — amounts are added up as they are
     *   - post: an expense without a date is in no day
     *
     * @param expenses the expenses, may be null
     * @param trip the trip
     * @param today the viewer's today
     * @return the three pictures
     */
    public Stats statsOf(List<ExpenseResponse> expenses, TripResponse trip, LocalDate today) {
        String currency = trip.getBaseCurrency();
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        Map<LocalDate, BigDecimal> byDay = new TreeMap<>();
        Map<UUID, Paid> byPayer = new LinkedHashMap<>();
        for (ExpenseResponse expense : expenses != null ? expenses : List.<ExpenseResponse>of()) {
            if (expense.getAmount() == null) {
                continue;
            }
            byCategory.merge(expense.getCategory() != null ? expense.getCategory() : "", expense.getAmount(), BigDecimal::add);
            if (expense.getExpenseDate() != null) {
                byDay.merge(expense.getExpenseDate(), expense.getAmount(), BigDecimal::add);
            }
            if (expense.getPaidBy() != null) {
                byPayer.merge(expense.getPaidBy(),
                        new Paid(expense.getPaidBy(), expense.getPaidByName(), expense.isPaidByIsGhost(), expense.getAmount(), 1),
                        (one, other) -> new Paid(one.id(), one.name(), one.ghost(), one.amount().add(other.amount()), one.count() + 1));
            }
        }
        return new Stats(shares(byCategory, currency),
                daily(byDay, trip.getStartDate(), trip.getEndDate(), today, currency),
                payers(new ArrayList<>(byPayer.values()), trip.getMembers(), currency));
    }

    /**
     * The total by category as pieces of one bar.
     *
     * @contract
     *   - post: largest first, laid end to end from 0 to 100
     *   - post: categories that look the same (anything unknown is 「其他」) are one piece
     *   - post: empty when nothing was spent
     *
     * @param byCategory the total of each category, in one currency; may be null
     * @param currency that currency
     * @return the pieces
     */
    public static List<Share> shares(Map<String, BigDecimal> byCategory, String currency) {
        if (byCategory == null) {
            return List.of();
        }
        Map<CategoryLook, BigDecimal> byLook = new LinkedHashMap<>();
        byCategory.forEach((category, amount) -> {
            if (amount != null && amount.signum() > 0) {
                byLook.merge(CategoryLook.ofExpense(category), amount, BigDecimal::add);
            }
        });
        BigDecimal total = byLook.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) {
            return List.of();
        }

        List<Map.Entry<CategoryLook, BigDecimal>> items = new ArrayList<>(byLook.entrySet());
        items.sort(Map.Entry.<CategoryLook, BigDecimal>comparingByValue().reversed());

        List<Share> shares = new ArrayList<>();
        double x = 0;
        for (Map.Entry<CategoryLook, BigDecimal> item : items) {
            CategoryLook look = item.getKey();
            double width = item.getValue().multiply(BigDecimal.valueOf(100))
                    .divide(total, 2, RoundingMode.HALF_UP).doubleValue();
            long percent = Math.round(width);
            shares.add(new Share(look.label(), look.icon(), look.line(),
                    MoneyFormat.format(item.getValue(), currency),
                    percent < 1 ? "<1%" : percent + "%",
                    Math.round(x * 100) / 100.0, width));
            x += width;
        }
        return List.copyOf(shares);
    }

    /**
     * How much was spent each day, as bars.
     *
     * @contract
     *   - post: from the trip's first day (or the first day with spending, when that is
     *           earlier) to today or the trip's last day, whichever comes first — and at
     *           least to the last day with spending. Days still to come are not drawn.
     *   - post: a day without spending has no bar (height 0); any other bar is at least
     *           {@link #MIN_BAR} high, the highest fills the picture
     *   - post: the average is the total divided by the number of days shown
     *   - post: up to 14 days every day is named; beyond that every other one, from the first
     *   - post: nothing to draw (no days) when nothing was spent or the trip has no dates
     *
     * @param amounts what was spent on each day, in one currency; days without spending may
     *                be missing or zero; may be null
     * @param tripStart the trip's first day, may be null
     * @param tripEnd the trip's last day, may be null
     * @param today the viewer's today
     * @param currency the currency of the amounts
     * @return the picture
     */
    public Daily daily(Map<LocalDate, BigDecimal> amounts, LocalDate tripStart, LocalDate tripEnd,
                       LocalDate today, String currency) {
        TreeMap<LocalDate, BigDecimal> spent = new TreeMap<>();
        if (amounts != null) {
            amounts.forEach((day, amount) -> {
                if (day != null && amount != null && amount.signum() > 0) {
                    spent.merge(day, amount, BigDecimal::add);
                }
            });
        }
        if (spent.isEmpty()) {
            return nothing();
        }

        LocalDate first = tripStart != null && tripStart.isBefore(spent.firstKey()) ? tripStart : spent.firstKey();
        LocalDate last = spent.lastKey();
        if (tripEnd != null && today != null) {
            LocalDate until = today.isBefore(tripEnd) ? today : tripEnd;
            if (until.isAfter(last)) {
                last = until;
            }
        }

        int count = (int) ChronoUnit.DAYS.between(first, last) + 1;
        BigDecimal total = spent.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal highest = spent.values().stream().max(Comparator.naturalOrder()).orElse(BigDecimal.ONE);
        BigDecimal average = total.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        LocalDate peakDay = spent.entrySet().stream()
                .filter(entry -> entry.getValue().compareTo(highest) == 0)
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(first);

        boolean everyDay = count <= EVERY_DAY_UP_TO;
        List<Day> days = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            LocalDate day = first.plusDays(i);
            BigDecimal amount = spent.get(day);
            double height = amount == null ? 0 : Math.max(MIN_BAR, scaled(amount, highest));
            String shortName = day.getMonthValue() + "/" + day.getDayOfMonth();
            days.add(new Day(
                    everyDay || i % 2 == 0 ? shortName : "",
                    named(day) + " " + (amount == null ? "沒有花費" : MoneyFormat.format(amount, currency)),
                    i * DAY_WIDTH + (DAY_WIDTH - BAR_WIDTH) / 2,
                    HEIGHT - height,
                    height,
                    day.equals(today)));
        }

        String averageText = MoneyFormat.format(average, currency);
        String peakText = MoneyFormat.format(highest, currency);
        return new Daily(List.copyOf(days), count * DAY_WIDTH, BAR_WIDTH,
                HEIGHT - scaled(average, highest),
                averageText, peakText, named(peakDay),
                "%d 天，平均每天 %s；花最多的是 %s，%s。".formatted(count, averageText, named(peakDay), peakText));
    }

    /** Who paid how much up front, largest first; people who paid nothing are left out. */
    private static List<Payer> payers(List<Paid> everyone, List<TripResponse.MemberSummary> members, String currency) {
        List<Paid> paid = everyone.stream()
                .filter(person -> person.amount().signum() > 0)
                .sorted(Comparator.comparing(Paid::amount).reversed())
                .toList();
        BigDecimal total = paid.stream().map(Paid::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) {
            return List.of();
        }
        return paid.stream()
                .map(person -> {
                    double width = person.amount().multiply(BigDecimal.valueOf(100))
                            .divide(total, 2, RoundingMode.HALF_UP).doubleValue();
                    long percent = Math.round(width);
                    String name = person.name() == null || person.name().isBlank() ? "已離開的成員" : person.name();
                    return new Payer(name, TodoViewHelper.toneOf(person.id(), members), person.ghost(),
                            MoneyFormat.format(person.amount(), currency),
                            person.count() + " 筆",
                            percent < 1 ? "<1%" : percent + "%",
                            width);
                })
                .toList();
    }

    private static Daily nothing() {
        return new Daily(List.of(), 0, BAR_WIDTH, HEIGHT, null, null, null, null);
    }

    /** An amount as a height: the highest amount fills the picture. */
    private static double scaled(BigDecimal amount, BigDecimal highest) {
        return amount.multiply(BigDecimal.valueOf(HEIGHT)).divide(highest, 2, RoundingMode.HALF_UP).doubleValue();
    }

    /** 「4/11（六）」 */
    private static String named(LocalDate day) {
        return "%d/%d（%s）".formatted(day.getMonthValue(), day.getDayOfMonth(),
                WEEKDAYS.charAt(day.getDayOfWeek().getValue() - 1));
    }
}
