package com.wego.dto.request;

import com.wego.constant.ExpenseCategories;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.ExpenseSplitResponse;
import com.wego.entity.SplitType;
import com.wego.util.MoneyFormat;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The form that records or edits an expense the trip shares
 * (templates/expense/fragments.html, `expense-form`).
 *
 * The field names are the ones the form has always posted (amount, payerId, splitMethod,
 * participantIds, percentages[id], customAmounts[id], notes …).
 *
 * The amount comes first and little else is needed: an expense without a name is called
 * after its category, and it is shared equally by everyone unless the form says otherwise.
 *
 * @contract
 *   - invariant: a message says what to do, in the page's language; it is shown under the
 *                field it belongs to
 *   - calledBy: ExpenseWebController
 */
@Data
public class ExpenseForm {

    public static final String EQUAL = "EQUAL";
    public static final String PERCENTAGE = "PERCENTAGE";
    public static final String CUSTOM = "CUSTOM";

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");

    @NotNull(message = "請輸入金額。")
    @DecimalMin(value = "0.01", message = "金額要大於 0。")
    @Digits(integer = 10, fraction = 2, message = "金額最多 10 位數，小數最多 2 位。")
    private BigDecimal amount;

    @Pattern(regexp = "^[A-Z]{3}$", message = "請從清單裡重新選幣別。")
    private String currency;

    @Size(max = 200, message = "品項最多 200 個字，請寫短一點。")
    private String description;

    private String category = ExpenseCategories.OTHER;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate expenseDate;

    @NotNull(message = "選這筆是誰先付的。")
    private UUID payerId;

    private String splitMethod = EQUAL;

    /** Who shares an equally shared expense. */
    private List<UUID> participantIds = new ArrayList<>();

    /** Each person's percentage, by their id, as typed. */
    private Map<String, String> percentages = new LinkedHashMap<>();

    /** Each person's amount, by their id, as typed. */
    private Map<String, String> customAmounts = new LinkedHashMap<>();

    @Size(max = 500, message = "備註最多 500 個字，請寫短一點。")
    private String notes;

    /** The stop the expense belongs to, when it was recorded from one. */
    private UUID activityId;

    /**
     * An empty form: the person filling it in paid, everyone shares.
     *
     * @param currency the trip's currency
     * @param date the day of the expense, may be null
     * @param payer who is filling the form in
     * @param everyone the trip's people
     * @return the form
     */
    public static ExpenseForm blank(String currency, LocalDate date, UUID payer, Collection<UUID> everyone) {
        ExpenseForm form = new ExpenseForm();
        form.setCurrency(currency);
        form.setExpenseDate(date);
        form.setPayerId(payer);
        form.setParticipantIds(new ArrayList<>(everyone));
        return form;
    }

    /**
     * The form holding an expense as it is.
     *
     * @contract
     *   - post: the people who share it are ticked whatever the way of sharing
     *   - post: percentages are worked out from the shares and add up to exactly 100
     *   - post: an expense shared by shares (not offered by the form) is shown as amounts
     *
     * @param expense the expense
     * @return the form
     */
    public static ExpenseForm from(ExpenseResponse expense) {
        ExpenseForm form = new ExpenseForm();
        form.setAmount(expense.getAmount());
        form.setCurrency(expense.getCurrency());
        form.setDescription(expense.getDescription());
        form.setCategory(categoryOf(expense.getCategory()));
        form.setExpenseDate(expense.getExpenseDate());
        form.setPayerId(expense.getPaidBy());
        form.setNotes(expense.getNote());
        form.setActivityId(expense.getActivityId());

        List<ExpenseSplitResponse> splits = expense.getSplits() != null ? expense.getSplits() : List.of();
        splits.forEach(split -> form.getParticipantIds().add(split.getUserId()));
        SplitType type = expense.getSplitType() != null ? expense.getSplitType() : SplitType.EQUAL;
        switch (type) {
            case EQUAL -> form.setSplitMethod(EQUAL);
            case PERCENTAGE -> {
                form.setSplitMethod(PERCENTAGE);
                form.setPercentages(percentagesOf(splits, expense.getAmount()));
            }
            default -> {
                form.setSplitMethod(CUSTOM);
                splits.forEach(split -> form.getCustomAmounts().put(split.getUserId().toString(), plain(split.getAmount())));
            }
        }
        return form;
    }

    /** Each share as a percentage of the whole; the last one takes what is left of 100. */
    private static Map<String, String> percentagesOf(List<ExpenseSplitResponse> splits, BigDecimal total) {
        Map<String, String> percentages = new LinkedHashMap<>();
        if (total == null || total.signum() <= 0) {
            return percentages;
        }
        BigDecimal used = BigDecimal.ZERO;
        for (int i = 0; i < splits.size(); i++) {
            ExpenseSplitResponse split = splits.get(i);
            BigDecimal share = split.getAmount() != null ? split.getAmount() : BigDecimal.ZERO;
            BigDecimal percent = i == splits.size() - 1
                    ? HUNDRED.subtract(used).max(BigDecimal.ZERO)
                    : share.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP);
            used = used.add(percent);
            percentages.put(split.getUserId().toString(), plain(percent));
        }
        return percentages;
    }

    /**
     * @contract
     *   - post: one of {@link ExpenseCategories#ALL}; anything else is 其他
     *
     * @param category a category as stored or as posted, may be null
     * @return the category the form shows
     */
    public static String categoryOf(String category) {
        if (category == null) {
            return ExpenseCategories.OTHER;
        }
        String upper = category.trim().toUpperCase(Locale.ROOT);
        return ExpenseCategories.ALL.contains(upper) ? upper : ExpenseCategories.OTHER;
    }

    /**
     * @return how the expense is shared; equally when the form does not say
     */
    public SplitType splitType() {
        if (PERCENTAGE.equalsIgnoreCase(splitMethod)) {
            return SplitType.PERCENTAGE;
        }
        if (CUSTOM.equalsIgnoreCase(splitMethod)) {
            return SplitType.CUSTOM;
        }
        return SplitType.EQUAL;
    }

    /**
     * Checks the way the expense is shared.
     *
     * @contract
     *   - pre: people are the ids of everyone on the trip
     *   - post: null when the shares can be saved as they are
     *   - post: otherwise what to change: nobody shares, someone is not on the trip, a
     *           value is not a number, percentages that do not add up to 100, amounts that
     *           do not add up to the expense
     *   - post: the sums are not checked while the amount itself is missing
     *
     * @param people everyone on the trip
     * @return the message, or null
     */
    public String splitProblem(Set<UUID> people) {
        SplitType type = splitType();
        if (type == SplitType.EQUAL) {
            if (participantIds == null || participantIds.isEmpty()) {
                return "至少選一個人來分攤。";
            }
            return people.containsAll(participantIds) ? null : "分攤的人裡有人已經不在行程裡，請重新選。";
        }

        Map<UUID, BigDecimal> shares;
        try {
            shares = parsed(type == SplitType.PERCENTAGE ? percentages : customAmounts);
        } catch (IllegalArgumentException e) {
            return type == SplitType.PERCENTAGE ? "百分比請填 0 到 100 的數字。" : "每個人的金額請填數字，例如 1500。";
        }
        if (!people.containsAll(shares.keySet())) {
            return "分攤的人裡有人已經不在行程裡，請重新選。";
        }
        BigDecimal sum = shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (type == SplitType.PERCENTAGE) {
            if (shares.isEmpty()) {
                return "填每個人要分攤的百分比，加起來要是 100%。";
            }
            return sum.subtract(HUNDRED).abs().compareTo(TOLERANCE) > 0
                    ? "百分比加起來要是 100%，現在是 " + plain(sum) + "%。"
                    : null;
        }
        if (shares.isEmpty()) {
            return "填每個人要分攤的金額，加起來要等於總金額。";
        }
        if (amount == null || amount.signum() <= 0) {
            return null;
        }
        return sum.compareTo(amount) != 0
                ? "每個人的金額加起來要等於 " + MoneyFormat.format(amount, currency)
                        + "，現在是 " + MoneyFormat.format(sum, currency) + "。"
                : null;
    }

    /**
     * The shares as the service takes them.
     *
     * @contract
     *   - pre: {@link #splitProblem(Set)} found nothing wrong
     *   - post: equally: one entry per person ticked, each person once; by percentage or
     *           by amount: one entry per person with a value above zero
     *
     * @return the shares
     */
    public List<CreateExpenseRequest.SplitRequest> splitRequests() {
        SplitType type = splitType();
        if (type == SplitType.EQUAL) {
            return new LinkedHashSet<>(participantIds).stream()
                    .map(person -> CreateExpenseRequest.SplitRequest.builder().userId(person).build())
                    .toList();
        }
        Map<UUID, BigDecimal> shares = parsed(type == SplitType.PERCENTAGE ? percentages : customAmounts);
        return shares.entrySet().stream()
                .map(share -> type == SplitType.PERCENTAGE
                        ? CreateExpenseRequest.SplitRequest.builder().userId(share.getKey()).percentage(share.getValue()).build()
                        : CreateExpenseRequest.SplitRequest.builder().userId(share.getKey()).amount(share.getValue()).build())
                .toList();
    }

    /**
     * @param fallback what an expense without a name is called (its category)
     * @param baseCurrency the trip's currency, for a form that names none
     * @return the request that records the expense
     */
    public CreateExpenseRequest toCreateRequest(String fallback, String baseCurrency) {
        return CreateExpenseRequest.builder()
                .description(title(fallback))
                .amount(amount)
                .currency(currency != null ? currency : baseCurrency)
                .paidBy(payerId)
                .splitType(splitType())
                .splits(splitRequests())
                .category(categoryOf(category))
                .expenseDate(expenseDate)
                .activityId(activityId)
                .note(blankToNull(notes))
                .build();
    }

    /**
     * The request that saves an expense.
     *
     * @contract
     *   - post: the amount is sent only when it changed, and the shares only when the
     *           amount or the way of sharing changed: the service works the shares out
     *           again whenever it gets either, and that forgets which shares were paid back
     *   - post: the way of sharing is named only together with the shares, so an expense
     *           shared in a way the form does not offer (by shares, shown as amounts) stays
     *           as it is until its shares are changed
     *   - post: an emptied note is cleared; an emptied date stays as it was
     *
     * @param existing the expense as it is now
     * @param fallback what an expense without a name is called (its category)
     * @return the request
     */
    public UpdateExpenseRequest toUpdateRequest(ExpenseResponse existing, String fallback) {
        boolean amountChanged = existing.getAmount() == null || existing.getAmount().compareTo(amount) != 0;
        boolean sharesChanged = amountChanged || !sameShares(existing);
        return UpdateExpenseRequest.builder()
                .description(title(fallback))
                .amount(amountChanged ? amount : null)
                .currency(currency)
                .paidBy(payerId)
                .splitType(sharesChanged ? splitType() : null)
                .splits(sharesChanged ? splitRequests() : null)
                .category(categoryOf(category))
                .expenseDate(expenseDate)
                .note(notes == null ? "" : notes.trim())
                .build();
    }

    /** True when the form shares the expense the way it already is shared. */
    private boolean sameShares(ExpenseResponse existing) {
        ExpenseForm before = from(existing);
        if (splitType() != before.splitType()) {
            return false;
        }
        return switch (splitType()) {
            case PERCENTAGE -> sameValues(parsed(percentages), parsed(before.getPercentages()));
            case CUSTOM -> sameValues(parsed(customAmounts), parsed(before.getCustomAmounts()));
            default -> new LinkedHashSet<>(participantIds).equals(new LinkedHashSet<>(before.getParticipantIds()));
        };
    }

    private static boolean sameValues(Map<UUID, BigDecimal> one, Map<UUID, BigDecimal> other) {
        if (!one.keySet().equals(other.keySet())) {
            return false;
        }
        return one.entrySet().stream().allMatch(entry -> entry.getValue().compareTo(other.get(entry.getKey())) == 0);
    }

    /**
     * What was typed for each person, as numbers. People without a value, or with zero,
     * are left out.
     *
     * @throws IllegalArgumentException for a value that is not a number or is below zero,
     *         or a key that is not a person's id
     */
    private static Map<UUID, BigDecimal> parsed(Map<String, String> typed) {
        Map<UUID, BigDecimal> values = new LinkedHashMap<>();
        if (typed == null) {
            return values;
        }
        for (Map.Entry<String, String> entry : typed.entrySet()) {
            String text = entry.getValue() == null ? "" : entry.getValue().replace(",", "").trim();
            if (text.isEmpty()) {
                continue;
            }
            BigDecimal value = new BigDecimal(text);
            if (value.signum() < 0) {
                throw new IllegalArgumentException("negative share");
            }
            if (value.signum() > 0) {
                values.put(UUID.fromString(entry.getKey().trim()), value);
            }
        }
        return values;
    }

    private String title(String fallback) {
        String typed = blankToNull(description);
        return typed != null ? typed : fallback;
    }

    private static String plain(BigDecimal number) {
        return number == null ? "" : number.stripTrailingZeros().toPlainString();
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
