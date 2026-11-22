package com.wego.service;

import com.wego.dto.request.PersonalExpenseForm;
import com.wego.dto.response.PersonalExpenseItemResponse;
import com.wego.dto.response.PersonalExpenseItemResponse.Source;
import com.wego.dto.response.PersonalExpenseSummaryResponse;
import com.wego.dto.response.PersonalExpenseSummaryResponse.BudgetStatus;
import com.wego.dto.response.TripResponse;
import com.wego.util.MoneyFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What the page of a person's own spending shows: what they spent on the trip — their part
 * of the shared expenses and what they recorded for themselves — against their budget, by
 * category, day by day.
 *
 * @contract
 *   - invariant: pure — no repository, no clock; "today" is handed in
 *   - invariant: every amount is in the trip's currency (the service converts); a row
 *                recorded in another currency says what was typed as well
 *   - calledBy: PersonalExpenseWebController, DemoPersonalExpenseController
 */
@Component
@RequiredArgsConstructor
public class PersonalExpenseViewHelper {

    /** No budget was set. */
    public static final String BUDGET_NONE = "none";
    /** Well inside the budget. */
    public static final String BUDGET_OK = "ok";
    /** Four fifths of the budget or more are spent. */
    public static final String BUDGET_NEAR = "warn";
    /** The budget is used up or exceeded. */
    public static final String BUDGET_OVER = "over";

    private final ExpenseChartViewHelper chartHelper;

    /**
     * One thing the person spent.
     *
     * @param id the personal expense, or null for a part of a shared expense
     * @param title what it was
     * @param sub 「美香先付，你的部分」 for a part of a shared expense; 「自己記的」 for a
     *            personal one, with what was typed when that was in another currency
     * @param amount in the trip's currency
     * @param icon the category's icon
     * @param line the category's colour
     * @param href where the row leads: the form that edits it, or the shared expense
     * @param shared true for a part of a shared expense (it is changed there, not here)
     * @param fresh true for the expense that was just saved
     */
    public record Row(UUID id, String title, String sub, String amount, String icon, String line, String href,
                      boolean shared, boolean fresh) {}

    /**
     * A day's spending.
     *
     * @param date 「04/10 週五」, or 「沒有日期」
     * @param subtotal the day's total
     * @param rows the day's rows
     */
    public record Group(String date, String subtotal, List<Row> rows) {}

    /**
     * The budget and how far it is used.
     *
     * @param level one of the BUDGET_ constants
     * @param amount the budget, or null
     * @param percent how much of it is spent, 0…100 (100 when exceeded)
     * @param message 「已使用 62%，還剩 ¥19,000」, or null without a budget
     */
    public record Budget(String level, String amount, int percent, String message) {

        /** True when a budget was set. */
        public boolean set() {
            return !BUDGET_NONE.equals(level);
        }
    }

    /**
     * The page.
     *
     * @param total everything the person spent
     * @param budget the budget
     * @param groups the spending day by day
     * @param count how many rows there are
     * @param shares the total by category
     * @param daily the total by day
     * @param failed true when the figures could not be loaded
     */
    public record Board(String total, Budget budget, List<Group> groups, int count,
                        List<ExpenseChartViewHelper.Share> shares, ExpenseChartViewHelper.Daily daily, boolean failed) {}

    /**
     * What the form needs besides its values.
     *
     * @param currencies the currencies offered, the trip's own first
     * @param amount the amount as the field shows it, or null
     * @param firstDay the first day that can be chosen, or null
     * @param lastDay the last day that can be chosen, or null
     * @param period 「11/21～11/24」, or null for a trip without dates
     */
    public record FormView(List<String> currencies, String amount, LocalDate firstDay, LocalDate lastDay, String period) {}

    /**
     * Builds the page.
     *
     * @contract
     *   - post: days newest first; rows without a date last, under 「沒有日期」
     *   - post: a part of a shared expense leads to that expense; a personal expense to the
     *           form that edits it
     *   - post: with the figures missing (items or summary null) the page is empty and
     *           says that it failed
     *
     * @param trip the trip
     * @param items what the person spent, may be null
     * @param summary the totals, may be null
     * @param tripBase where the trip's pages start
     * @param fresh the personal expense that was just saved, or null
     * @param today the viewer's date
     * @return the page
     */
    public Board board(TripResponse trip, List<PersonalExpenseItemResponse> items, PersonalExpenseSummaryResponse summary,
                       String tripBase, UUID fresh, LocalDate today) {
        String base = trip.getBaseCurrency();
        if (items == null || summary == null) {
            return new Board(MoneyFormat.format(BigDecimal.ZERO, base), new Budget(BUDGET_NONE, null, 0, null),
                    List.of(), 0, List.of(), chartHelper.daily(Map.of(), null, null, today, base), true);
        }

        Map<LocalDate, List<PersonalExpenseItemResponse>> byDay = new TreeMap<>(Comparator.reverseOrder());
        List<PersonalExpenseItemResponse> undated = new ArrayList<>();
        for (PersonalExpenseItemResponse item : items) {
            if (item.getExpenseDate() != null) {
                byDay.computeIfAbsent(item.getExpenseDate(), key -> new ArrayList<>()).add(item);
            } else {
                undated.add(item);
            }
        }
        List<Group> groups = new ArrayList<>();
        byDay.forEach((day, list) -> groups.add(group(ExpenseViewHelper.dated(day, today), list, base, tripBase, fresh)));
        if (!undated.isEmpty()) {
            groups.add(group(ExpenseViewHelper.NO_DATE, undated, base, tripBase, fresh));
        }

        BigDecimal total = summary.getTotalAmount() != null ? summary.getTotalAmount() : BigDecimal.ZERO;
        return new Board(MoneyFormat.format(total, base), budget(summary, total, base), List.copyOf(groups), items.size(),
                ExpenseChartViewHelper.shares(summary.getCategoryBreakdown(), base),
                chartHelper.daily(summary.getDailyAmounts(), trip.getStartDate(), trip.getEndDate(), today, base),
                false);
    }

    /**
     * What the form needs besides its values.
     *
     * @contract
     *   - post: the currencies start with the trip's own and hold the form's when it is a code
     *   - post: the amount has no trailing zeros (4500.50 → 「4500.5」); null without one
     *   - post: the first and last day are the trip's
     *
     * @param trip the trip
     * @param form the form's values
     * @return the currencies, the amount as text and the days that can be chosen
     */
    public FormView form(TripResponse trip, PersonalExpenseForm form) {
        Set<String> currencies = new LinkedHashSet<>();
        if (trip.getBaseCurrency() != null) {
            currencies.add(trip.getBaseCurrency());
        }
        currencies.addAll(ExpenseViewHelper.CURRENCIES);
        if (form.getCurrency() != null && form.getCurrency().matches("[A-Z]{3}")) {
            currencies.add(form.getCurrency());
        }
        return new FormView(List.copyOf(currencies),
                form.getAmount() != null ? form.getAmount().stripTrailingZeros().toPlainString() : null,
                trip.getStartDate(), trip.getEndDate(), period(trip));
    }

    /**
     * The day a new expense starts on: today when the trip is under way, otherwise the
     * trip's nearest day.
     *
     * @contract
     *   - post: never before the trip's first day or after its last
     *   - post: a trip without dates → today
     *
     * @param trip the trip
     * @param today the viewer's date
     * @return a day of the trip; today for a trip without dates
     */
    public static LocalDate dayFor(TripResponse trip, LocalDate today) {
        if (today == null) {
            return trip.getStartDate();
        }
        if (trip.getStartDate() != null && today.isBefore(trip.getStartDate())) {
            return trip.getStartDate();
        }
        if (trip.getEndDate() != null && today.isAfter(trip.getEndDate())) {
            return trip.getEndDate();
        }
        return today;
    }

    /**
     * Whether a day can be chosen for a personal expense.
     *
     * @contract
     *   - post: no day at all → true (an expense may have no date)
     *   - post: the trip's first and last day are both inside
     *   - invariant: the same rule as PersonalExpenseService, which refuses a day outside the trip
     *
     * @param trip the trip
     * @param day the day, may be null (no date)
     * @return false when the day is before the trip's first or after its last day
     */
    public static boolean inTrip(TripResponse trip, LocalDate day) {
        if (day == null) {
            return true;
        }
        return (trip.getStartDate() == null || !day.isBefore(trip.getStartDate()))
                && (trip.getEndDate() == null || !day.isAfter(trip.getEndDate()));
    }

    /**
     * The trip's days as 「11/21～11/24」.
     *
     * @contract
     *   - post: month and day without leading zeros; null when either date is missing
     *
     * @param trip the trip
     * @return the period, or null for a trip without both dates
     */
    public static String period(TripResponse trip) {
        if (trip.getStartDate() == null || trip.getEndDate() == null) {
            return null;
        }
        return shortDay(trip.getStartDate()) + "～" + shortDay(trip.getEndDate());
    }

    private static String shortDay(LocalDate day) {
        return day.getMonthValue() + "/" + day.getDayOfMonth();
    }

    private static Group group(String date, List<PersonalExpenseItemResponse> items, String base, String tripBase,
                               UUID fresh) {
        BigDecimal subtotal = items.stream()
                .map(PersonalExpenseItemResponse::getAmount)
                .filter(amount -> amount != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Group(date, MoneyFormat.format(subtotal, base),
                items.stream().map(item -> row(item, base, tripBase, fresh)).toList());
    }

    private static Row row(PersonalExpenseItemResponse item, String base, String tripBase, UUID fresh) {
        CategoryLook look = CategoryLook.ofExpense(item.getCategory());
        boolean shared = item.getSource() == Source.AUTO;
        String title = item.getDescription() != null && !item.getDescription().isBlank()
                ? item.getDescription() : look.label();

        String sub;
        if (shared) {
            String payer = item.getPaidByName() != null && !item.getPaidByName().isBlank() ? item.getPaidByName() : "有人";
            sub = payer + "先付，你的部分";
        } else if (item.getOriginalCurrency() != null && !item.getOriginalCurrency().equalsIgnoreCase(base)
                && item.getOriginalAmount() != null) {
            sub = "自己記的，原本是 " + MoneyFormat.format(item.getOriginalAmount(), item.getOriginalCurrency());
        } else {
            sub = "自己記的";
        }

        String href = shared
                ? (item.getTripExpenseId() != null ? tripBase + "/expenses/" + item.getTripExpenseId() : tripBase + "/expenses")
                : tripBase + "/personal-expenses/" + item.getId() + "/edit";
        return new Row(item.getId(), title, sub,
                MoneyFormat.format(item.getAmount() != null ? item.getAmount() : BigDecimal.ZERO, base),
                look.icon(), look.line(), href, shared,
                !shared && item.getId() != null && item.getId().equals(fresh));
    }

    private static Budget budget(PersonalExpenseSummaryResponse summary, BigDecimal total, String base) {
        BigDecimal budget = summary.getBudget();
        if (budget == null || budget.signum() <= 0) {
            return new Budget(BUDGET_NONE, null, 0, null);
        }
        int used = total.multiply(BigDecimal.valueOf(100)).divide(budget, 0, RoundingMode.HALF_UP).intValue();
        BigDecimal left = budget.subtract(total);
        BudgetStatus status = summary.getBudgetStatus() != null ? summary.getBudgetStatus() : BudgetStatus.GREEN;

        String level;
        String message;
        if (status == BudgetStatus.RED || left.signum() <= 0) {
            level = BUDGET_OVER;
            message = left.signum() == 0
                    ? "預算剛好用完。"
                    : "已超出預算 " + MoneyFormat.format(left.negate(), base) + "。";
        } else if (status == BudgetStatus.YELLOW) {
            level = BUDGET_NEAR;
            message = "快到預算上限了：已使用 " + used + "%，還剩 " + MoneyFormat.format(left, base) + "。";
        } else {
            level = BUDGET_OK;
            message = "已使用 " + used + "%，還剩 " + MoneyFormat.format(left, base) + "。";
        }
        return new Budget(level, MoneyFormat.format(budget, base), Math.max(0, Math.min(used, 100)), message);
    }
}
