package com.wego.service;

import com.wego.dto.request.ExpenseForm;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.ExpenseSplitResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.SplitType;
import com.wego.util.MoneyFormat;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Turns the expenses a trip shares into what the expense page shows
 * (templates/expense/list.html and expense/fragments.html): the summary, the expenses day
 * by day, an expense's details, and what the form offers.
 *
 * The real page and the demo page both build their model here, so the same template works
 * for both; only where the expenses come from differs.
 *
 * @contract
 *   - invariant: amounts are written by {@link MoneyFormat}, each in its own currency;
 *                amounts in different currencies are never added together here
 *   - calledBy: ExpenseWebController, DemoExpenseController
 */
@Component
public class ExpenseViewHelper {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM/dd");
    private static final DateTimeFormatter FULL_DAY = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final String WEEKDAYS = "一二三四五六日";

    /** The currencies the form offers after the trip's own. */
    private static final List<String> CURRENCIES = List.of("TWD", "JPY", "USD", "EUR", "KRW", "CNY", "HKD", "GBP", "THB");

    private static final String NO_DATE = "沒有日期";
    private static final String SOMEONE = "已離開的成員";

    /**
     * What the trip has spent and where the viewer stands.
     *
     * @param total everything spent, in the trip's currency
     * @param any whether anything has been recorded
     * @param balanceLabel 「你可以收回」「你還要付」, or that there is nothing either way
     * @param balance the amount, or null when there is nothing either way
     * @param balanceTone pos (to get back), neg (to pay) or null
     * @param open how many payments would settle the trip
     * @param settled true when there are expenses and nothing is left to pay
     * @param perPerson the total divided by the people
     * @param people how many people the trip has
     * @param warning what to know about the figures (a rate that could not be looked up), or null
     */
    public record Summary(String total, boolean any, String balanceLabel, String balance, String balanceTone,
                          int open, boolean settled, String perPerson, int people, String warning) {}

    /**
     * An expense in the list.
     *
     * @param sub who paid and how it is shared: 「小明先付，3 人均分」
     * @param fresh true for the expense that was just saved: the page points it out
     */
    public record Row(UUID id, String title, String sub, String amount, String icon, String line, String href,
                      boolean fresh) {}

    /**
     * The expenses of a day.
     *
     * @param date 「04/10 週五」
     * @param subtotal the day's amounts, one sum per currency: 「¥104,100」「¥4,500＋NT$1,200」
     */
    public record Group(String date, String subtotal, List<Row> rows) {}

    /** The page: the summary and the expenses, newest day first. */
    public record Board(Summary summary, List<Group> groups, int count) {}

    /** One person's part of an expense. */
    public record Share(String name, int tone, boolean ghost, String amount, boolean settled) {}

    /**
     * An expense, in the sheet.
     *
     * @param sharing how it is shared, in a line: 「3 人均分，每人 ¥1,500」
     * @param foreign what to know when the expense is not in the trip's currency, or null
     * @param stopName the stop it was recorded at, or null
     * @param canDelete true for the person who recorded it and for the trip's owner
     */
    public record Detail(UUID id, String title, String amount, String icon, String line, String category,
                         String payer, int payerTone, boolean payerGhost, String sharing, List<Share> shares,
                         String date, String note, String foreign, String stopName, String stopHref,
                         String listHref, String editHref, String deleteHref, boolean canDelete) {}

    /**
     * A person in the form.
     *
     * @param payer whether the form names them as the one who paid
     * @param included whether they share an equally shared expense
     * @param percent their percentage as typed, or null
     * @param share their amount as typed, or null
     */
    public record Person(UUID id, String name, int tone, boolean ghost, boolean payer, boolean included,
                         String percent, String share) {}

    /**
     * What the form shows besides the fields' values.
     *
     * @param amount the amount as plain digits, or null
     * @param sharing how the expense is shared now, in a word: 「全員均分」
     * @param open whether the part about sharing starts unfolded (anything but everyone, equally)
     */
    public record FormView(List<Person> people, List<String> currencies, String amount, String sharing, boolean open) {}

    /**
     * The page.
     *
     * @contract
     *   - pre: expenses are the trip's; settlement is the trip's (may be null: nothing
     *          recorded yet)
     *   - post: days newest first; within a day, the expense recorded last comes first
     *   - post: an expense without a date is listed under the day it was recorded
     *           (in the viewer's time zone)
     *
     * @param trip the trip
     * @param expenses the trip's expenses
     * @param settlement the trip's totals and balances, may be null
     * @param viewer who is looking: the balance is theirs
     * @param tripBase where the trip's pages start
     * @param fresh the expense that was just saved, or null
     * @param today the viewer's date
     * @param zone the viewer's time zone
     * @return the summary and the list
     */
    public Board board(TripResponse trip, List<ExpenseResponse> expenses, SettlementResponse settlement, UUID viewer,
                       String tripBase, UUID fresh, LocalDate today, ZoneId zone) {
        String base = trip.getBaseCurrency();
        Map<LocalDate, List<ExpenseResponse>> byDay = new TreeMap<>(Comparator.reverseOrder());
        List<ExpenseResponse> undated = new ArrayList<>();
        for (ExpenseResponse expense : expenses) {
            LocalDate day = dayOf(expense, zone);
            if (day != null) {
                byDay.computeIfAbsent(day, key -> new ArrayList<>()).add(expense);
            } else {
                undated.add(expense);
            }
        }

        List<Group> groups = new ArrayList<>();
        byDay.forEach((day, list) -> groups.add(group(dated(day, today), list, base, tripBase, fresh)));
        if (!undated.isEmpty()) {
            groups.add(group(NO_DATE, undated, base, tripBase, fresh));
        }
        return new Board(summary(trip, settlement, viewer, !expenses.isEmpty()), List.copyOf(groups), expenses.size());
    }

    private Group group(String date, List<ExpenseResponse> expenses, String base, String tripBase, UUID fresh) {
        List<Row> rows = expenses.stream()
                .sorted(Comparator.comparing(ExpenseResponse::getCreatedAt,
                        Comparator.nullsLast(Comparator.<Instant>reverseOrder())))
                .map(expense -> row(expense, base, tripBase, fresh))
                .toList();
        return new Group(date, subtotal(expenses, base), rows);
    }

    private Row row(ExpenseResponse expense, String base, String tripBase, UUID fresh) {
        CategoryLook look = CategoryLook.ofExpense(expense.getCategory());
        return new Row(expense.getId(), expense.getDescription(),
                payerName(expense) + "先付，" + sharingWord(expense),
                MoneyFormat.format(expense.getAmount(), currencyOf(expense, base)),
                look.icon(), look.line(),
                tripBase + "/expenses/" + expense.getId(),
                expense.getId() != null && expense.getId().equals(fresh));
    }

    /** One sum per currency, joined: what was typed in, never converted. */
    private String subtotal(List<ExpenseResponse> expenses, String base) {
        Map<String, BigDecimal> sums = new LinkedHashMap<>();
        for (ExpenseResponse expense : expenses) {
            if (expense.getAmount() != null) {
                sums.merge(currencyOf(expense, base), expense.getAmount(), BigDecimal::add);
            }
        }
        return sums.entrySet().stream()
                .map(sum -> MoneyFormat.format(sum.getValue(), sum.getKey()))
                .collect(Collectors.joining("＋"));
    }

    private Summary summary(TripResponse trip, SettlementResponse settlement, UUID viewer, boolean any) {
        String base = trip.getBaseCurrency();
        int digits = MoneyFormat.fractionDigits(base);
        int people = trip.getMembers() != null && !trip.getMembers().isEmpty() ? trip.getMembers().size() : 1;

        BigDecimal total = settlement != null && settlement.getTotalExpenses() != null
                ? settlement.getTotalExpenses() : BigDecimal.ZERO;
        BigDecimal balance = settlement != null && settlement.getUserBalances() != null && viewer != null
                ? settlement.getUserBalances().getOrDefault(viewer, BigDecimal.ZERO) : BigDecimal.ZERO;
        balance = balance.setScale(digits, RoundingMode.HALF_UP);
        int open = settlement != null && settlement.getSettlements() != null ? settlement.getSettlements().size() : 0;
        boolean warned = settlement != null && settlement.getConversionWarnings() != null
                && !settlement.getConversionWarnings().isEmpty();

        String label;
        String tone = null;
        if (balance.signum() > 0) {
            label = "你可以收回";
            tone = "pos";
        } else if (balance.signum() < 0) {
            label = "你還要付";
            tone = "neg";
        } else {
            label = any ? "你沒有要收或要付的錢" : "記下第一筆之後，這裡會算出誰該付給誰";
        }
        return new Summary(
                MoneyFormat.format(total, base),
                any,
                label,
                balance.signum() != 0 ? MoneyFormat.format(balance.abs(), base) : null,
                tone,
                open,
                any && open == 0,
                MoneyFormat.format(total.divide(BigDecimal.valueOf(people), digits, RoundingMode.HALF_UP), base),
                people,
                warned ? "有外幣現在查不到匯率，總支出與結餘先照原本的數字算，可能不準。" : null);
    }

    /**
     * An expense's details.
     *
     * @contract
     *   - post: the shares are in the order the trip lists its people (the same order as
     *           in the form), someone who left the trip last; each with the avatar colour
     *           the person has everywhere on the trip
     *   - post: canDelete only for the person who recorded the expense or the trip's owner,
     *           and never for someone who cannot edit the trip
     *
     * @param trip the trip
     * @param expense the expense
     * @param stopName the name of the stop it was recorded at, or null
     * @param viewer who is looking, may be null (the demo)
     * @param canEdit whether the viewer may edit the trip
     * @param owner whether the viewer owns the trip
     * @param tripBase where the trip's pages start
     * @return the details
     */
    public Detail detail(TripResponse trip, ExpenseResponse expense, String stopName, UUID viewer, boolean canEdit,
                         boolean owner, String tripBase) {
        String base = trip.getBaseCurrency();
        String currency = currencyOf(expense, base);
        CategoryLook look = CategoryLook.ofExpense(expense.getCategory());
        List<TripResponse.MemberSummary> members = trip.getMembers();

        List<ExpenseSplitResponse> splits = expense.getSplits() != null ? expense.getSplits() : List.of();
        List<Share> shares = splits.stream()
                .sorted(Comparator.comparingInt(split -> placeOf(split.getUserId(), members)))
                .map(split -> new Share(
                        named(split.getUserNickname(), SOMEONE),
                        TodoViewHelper.toneOf(split.getUserId(), members),
                        split.isGhost(),
                        MoneyFormat.format(split.getAmount(), currency),
                        split.isSettled()))
                .toList();

        String here = tripBase + "/expenses/" + expense.getId();
        boolean mine = viewer != null && viewer.equals(expense.getCreatedBy());
        return new Detail(expense.getId(), expense.getDescription(),
                MoneyFormat.format(expense.getAmount(), currency),
                look.icon(), look.line(), look.label(),
                payerName(expense), TodoViewHelper.toneOf(expense.getPaidBy(), members), expense.isPaidByIsGhost(),
                sharingLine(expense, currency), shares,
                expense.getExpenseDate() != null
                        ? FULL_DAY.format(expense.getExpenseDate()) + " " + weekday(expense.getExpenseDate()) : null,
                expense.getNote() != null && !expense.getNote().isBlank() ? expense.getNote() : null,
                base != null && !base.equalsIgnoreCase(currency) ? "結算時會換算成 " + base + "。" : null,
                stopName,
                stopName != null && expense.getActivityId() != null
                        ? tripBase + "/activities/" + expense.getActivityId() : null,
                tripBase + "/expenses",
                here + "/edit",
                here + "/delete",
                canEdit && (owner || mine));
    }

    /**
     * What the form shows around its fields.
     *
     * @contract
     *   - post: the people are the trip's members in their order, ghosts included
     *   - post: the currencies start with the trip's own; the form's currency is among them
     *
     * @param trip the trip
     * @param form the form's values
     * @return the people, the currencies and how the expense is shared now
     */
    public FormView form(TripResponse trip, ExpenseForm form) {
        List<TripResponse.MemberSummary> members = trip.getMembers() != null ? trip.getMembers() : List.of();
        Set<UUID> included = new LinkedHashSet<>(form.getParticipantIds() != null ? form.getParticipantIds() : List.of());
        List<Person> people = new ArrayList<>();
        for (TripResponse.MemberSummary member : members) {
            UUID id = member.getUserId();
            people.add(new Person(id,
                    named(member.getNickname(), "成員"),
                    TodoViewHelper.toneOf(id, members),
                    member.isGhost(),
                    id.equals(form.getPayerId()),
                    included.contains(id),
                    form.getPercentages() != null ? form.getPercentages().get(id.toString()) : null,
                    form.getCustomAmounts() != null ? form.getCustomAmounts().get(id.toString()) : null));
        }

        Set<String> currencies = new LinkedHashSet<>();
        if (trip.getBaseCurrency() != null) {
            currencies.add(trip.getBaseCurrency());
        }
        currencies.addAll(CURRENCIES);
        if (form.getCurrency() != null && form.getCurrency().matches("[A-Z]{3}")) {
            currencies.add(form.getCurrency());
        }

        long sharing = people.stream().filter(Person::included).count();
        boolean everyone = !people.isEmpty() && sharing == people.size();
        String word = switch (form.splitType()) {
            case PERCENTAGE -> "依百分比";
            case CUSTOM -> "各自金額";
            default -> everyone ? "全員均分" : sharing == 0 ? "還沒選人" : sharing + " 人均分";
        };
        return new FormView(List.copyOf(people), List.copyOf(currencies),
                form.getAmount() != null ? form.getAmount().stripTrailingZeros().toPlainString() : null,
                word,
                form.splitType() != SplitType.EQUAL || !everyone);
    }

    /**
     * @param trip the trip
     * @return the ids of everyone on the trip, ghosts included
     */
    public Set<UUID> peopleOf(TripResponse trip) {
        if (trip.getMembers() == null) {
            return Set.of();
        }
        return trip.getMembers().stream()
                .map(TripResponse.MemberSummary::getUserId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    // ========== Shared ==========

    /** Where a person stands among the trip's people; after all of them when not one of them. */
    private static int placeOf(UUID person, List<TripResponse.MemberSummary> members) {
        if (members != null) {
            for (int i = 0; i < members.size(); i++) {
                if (members.get(i).getUserId().equals(person)) {
                    return i;
                }
            }
        }
        return Integer.MAX_VALUE;
    }

    /** The day an expense is listed under: its date, or the day it was recorded. */
    private static LocalDate dayOf(ExpenseResponse expense, ZoneId zone) {
        if (expense.getExpenseDate() != null) {
            return expense.getExpenseDate();
        }
        return expense.getCreatedAt() != null ? expense.getCreatedAt().atZone(zone).toLocalDate() : null;
    }

    /** 「04/10 週五」; with the year when it is not this year. */
    private static String dated(LocalDate day, LocalDate today) {
        DateTimeFormatter format = today != null && day.getYear() != today.getYear() ? FULL_DAY : DAY;
        return format.format(day) + " " + weekday(day);
    }

    private static String weekday(LocalDate date) {
        return "週" + WEEKDAYS.charAt(date.getDayOfWeek().getValue() - 1);
    }

    private static String currencyOf(ExpenseResponse expense, String base) {
        return expense.getCurrency() != null ? expense.getCurrency() : base;
    }

    private static String payerName(ExpenseResponse expense) {
        return named(expense.getPaidByName(), SOMEONE);
    }

    /** A person's name, or what to call them when there is none: never empty. */
    private static String named(String name, String otherwise) {
        return name != null && !name.isBlank() ? name : otherwise;
    }

    private static int sharers(ExpenseResponse expense) {
        return expense.getSplits() != null ? expense.getSplits().size() : 0;
    }

    /** How an expense is shared, in a word, for the list. */
    private static String sharingWord(ExpenseResponse expense) {
        SplitType type = expense.getSplitType() != null ? expense.getSplitType() : SplitType.EQUAL;
        return switch (type) {
            case EQUAL -> sharers(expense) > 0 ? sharers(expense) + " 人均分" : "均分";
            case PERCENTAGE -> "依百分比";
            case CUSTOM -> "各自金額";
            case SHARES -> "依份數";
        };
    }

    /** How an expense is shared, for its details: an equal share says what each pays. */
    private static String sharingLine(ExpenseResponse expense, String currency) {
        SplitType type = expense.getSplitType() != null ? expense.getSplitType() : SplitType.EQUAL;
        int people = sharers(expense);
        if (type != SplitType.EQUAL || people == 0 || expense.getAmount() == null) {
            return sharingWord(expense);
        }
        if (people == 1) {
            return "一個人負擔";
        }
        BigDecimal each = expense.getAmount()
                .divide(BigDecimal.valueOf(people), MoneyFormat.fractionDigits(currency), RoundingMode.HALF_UP);
        boolean exact = each.multiply(BigDecimal.valueOf(people)).compareTo(expense.getAmount()) == 0;
        return people + " 人均分，每人" + (exact ? " " : "約 ") + MoneyFormat.format(each, currency);
    }
}
