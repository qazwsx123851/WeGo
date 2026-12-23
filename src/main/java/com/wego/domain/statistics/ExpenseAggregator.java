package com.wego.domain.statistics;

import com.wego.entity.Expense;
import com.wego.domain.settlement.Balances;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.service.ParticipantResolver.ParticipantInfo;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Domain service for aggregating expense statistics.
 * Pure calculation logic without external dependencies.
 *
 * @contract
 *   - pre: Input lists must not be null
 *   - post: Results are sorted appropriately for each method
 */
@Component
public class ExpenseAggregator {

    private static final String DEFAULT_CATEGORY = "其他";

    /**
     * Aggregates expenses by category.
     *
     * @contract
     *   - pre: expenses != null
     *   - post: Returns list sorted by amount descending
     *   - post: Percentages sum to 100 (with rounding tolerance)
     *
     * @param expenses List of expenses to aggregate
     * @return List of CategoryBreakdown sorted by amount descending
     */
    public List<CategoryBreakdown> aggregateByCategory(List<Expense> expenses) {
        return aggregateByCategory(expenses, Amounts.AS_RECORDED);
    }

    /**
     * The same, with the amounts in the currency `amounts` gives them in.
     *
     * @contract
     *   - pre: expenses != null, amounts != null
     *   - post: as aggregateByCategory(expenses), every amount being amounts.of(expense)
     */
    public List<CategoryBreakdown> aggregateByCategory(List<Expense> expenses, Amounts amounts) {
        Objects.requireNonNull(expenses, "expenses must not be null");

        if (expenses.isEmpty()) {
            return List.of();
        }

        // Calculate total amount
        BigDecimal totalAmount = total(expenses, amounts);

        // Group by category
        Map<String, List<Expense>> byCategory = expenses.stream()
                .collect(Collectors.groupingBy(
                        e -> e.getCategory() != null ? e.getCategory() : DEFAULT_CATEGORY
                ));

        // Create breakdowns
        List<CategoryBreakdown> breakdowns = byCategory.entrySet().stream()
                .map(entry -> {
                    String category = entry.getKey();
                    List<Expense> categoryExpenses = entry.getValue();
                    BigDecimal amount = total(categoryExpenses, amounts);
                    double percentage = totalAmount.compareTo(BigDecimal.ZERO) > 0
                            ? amount.divide(totalAmount, 4, RoundingMode.HALF_UP)
                                    .multiply(BigDecimal.valueOf(100))
                                    .doubleValue()
                            : 0.0;
                    return new CategoryBreakdown(category, amount, percentage, categoryExpenses.size());
                })
                .sorted(Comparator.comparing(CategoryBreakdown::getAmount).reversed())
                .collect(Collectors.toList());

        return breakdowns;
    }

    /**
     * Aggregates expenses by date for trend analysis.
     *
     * @contract
     *   - pre: expenses != null
     *   - post: Returns list sorted by date ascending
     *
     * @param expenses List of expenses to aggregate
     * @return List of TrendDataPoint sorted by date ascending
     */
    public List<TrendDataPoint> aggregateByDate(List<Expense> expenses) {
        return aggregateByDate(expenses, Amounts.AS_RECORDED);
    }

    /**
     * The same, with the amounts in the currency `amounts` gives them in.
     *
     * @contract
     *   - pre: expenses != null, amounts != null
     *   - post: as aggregateByDate(expenses), every amount being amounts.of(expense)
     */
    public List<TrendDataPoint> aggregateByDate(List<Expense> expenses, Amounts amounts) {
        Objects.requireNonNull(expenses, "expenses must not be null");

        if (expenses.isEmpty()) {
            return List.of();
        }

        // Group by date (use expenseDate if available, otherwise createdAt)
        Map<LocalDate, List<Expense>> byDate = expenses.stream()
                .collect(Collectors.groupingBy(this::getExpenseDate));

        // Create data points
        List<TrendDataPoint> dataPoints = byDate.entrySet().stream()
                .map(entry -> {
                    LocalDate date = entry.getKey();
                    List<Expense> dateExpenses = entry.getValue();
                    BigDecimal amount = total(dateExpenses, amounts);
                    return new TrendDataPoint(date, amount, dateExpenses.size());
                })
                .sorted(Comparator.comparing(TrendDataPoint::getDate))
                .collect(Collectors.toList());

        return dataPoints;
    }

    /**
     * Aggregates statistics by member.
     *
     * @contract
     *   - pre: All parameters != null; amounts are in one currency (the trip's)
     *   - post: Returns list sorted by balance descending
     *   - post: unsettledBalance is what the settling page works from: every share that is
     *           not the payer's own, less the payments (Balances)
     *
     * @param expenses List of expenses
     * @param splits List of expense splits
     * @param payments the payments recorded between the trip's people
     * @param participantMap Map of participant ID to ParticipantInfo (real users + ghost members)
     * @return List of MemberStatistics sorted by balance descending
     */
    public List<MemberStatistics> aggregateByMember(
            List<Expense> expenses,
            List<ExpenseSplit> splits,
            List<Payment> payments,
            Map<UUID, ParticipantInfo> participantMap) {
        return aggregateByMember(expenses, splits, payments, participantMap, Amounts.AS_RECORDED);
    }

    /**
     * The same, with the amounts in the currency `amounts` gives them in.
     *
     * @contract
     *   - pre: as aggregateByMember(expenses, splits, payments, participantMap); amounts != null
     *   - post: the same figures, every amount read through `amounts`; a share whose
     *           expense is not among `expenses` counts as recorded
     */
    public List<MemberStatistics> aggregateByMember(
            List<Expense> expenses,
            List<ExpenseSplit> splits,
            List<Payment> payments,
            Map<UUID, ParticipantInfo> participantMap,
            Amounts amounts) {

        Objects.requireNonNull(expenses, "expenses must not be null");
        Objects.requireNonNull(splits, "splits must not be null");
        Objects.requireNonNull(payments, "payments must not be null");
        Objects.requireNonNull(participantMap, "participantMap must not be null");

        if (expenses.isEmpty() && splits.isEmpty()) {
            return List.of();
        }

        // Calculate total paid by each user
        Map<UUID, BigDecimal> paidByUser = expenses.stream()
                .collect(Collectors.groupingBy(
                        Expense::getPaidBy,
                        Collectors.reducing(BigDecimal.ZERO, amounts::of, BigDecimal::add)
                ));

        // Calculate expense count by user
        Map<UUID, Long> countByUser = expenses.stream()
                .collect(Collectors.groupingBy(Expense::getPaidBy, Collectors.counting()));

        Map<UUID, Expense> expenseOf = expenses.stream()
                .collect(Collectors.toMap(Expense::getId, expense -> expense, (first, second) -> first));
        Function<ExpenseSplit, BigDecimal> shareAmount = share -> {
            Expense expense = expenseOf.get(share.getExpenseId());
            return expense == null ? share.getAmount() : amounts.of(share, expense);
        };

        // Calculate total owed by each user (from splits)
        Map<UUID, BigDecimal> owedByUser = splits.stream()
                .collect(Collectors.groupingBy(
                        ExpenseSplit::getUserId,
                        Collectors.reducing(BigDecimal.ZERO, shareAmount, BigDecimal::add)
                ));

        // What is still open: every share that is not the payer's own, less the payments
        List<Balances.Between> owed = splits.stream()
                .filter(split -> expenseOf.containsKey(split.getExpenseId()))
                .map(split -> new Balances.Between(split.getUserId(), expenseOf.get(split.getExpenseId()).getPaidBy(),
                        shareAmount.apply(split)))
                .toList();
        List<Balances.Between> paid = payments.stream()
                .map(payment -> new Balances.Between(payment.getPayerId(), payment.getPayeeId(), amounts.of(payment)))
                .toList();
        Map<UUID, BigDecimal> unsettledBalances = Balances.of(owed, paid);

        // Combine all user IDs
        Set<UUID> allUserIds = new HashSet<>();
        allUserIds.addAll(paidByUser.keySet());
        allUserIds.addAll(owedByUser.keySet());

        // Also include participants from the map (e.g. members with 0 expenses)
        allUserIds.addAll(participantMap.keySet());

        // Create member statistics
        List<MemberStatistics> statistics = allUserIds.stream()
                .filter(participantMap::containsKey)
                .map(userId -> {
                    ParticipantInfo info = participantMap.get(userId);
                    BigDecimal totalPaid = paidByUser.getOrDefault(userId, BigDecimal.ZERO);
                    BigDecimal totalOwed = owedByUser.getOrDefault(userId, BigDecimal.ZERO);
                    BigDecimal unsettledBalance = unsettledBalances.getOrDefault(userId, BigDecimal.ZERO);
                    int expenseCount = countByUser.getOrDefault(userId, 0L).intValue();

                    return new MemberStatistics(
                            userId,
                            info.nickname(),
                            info.avatarUrl(),
                            totalPaid,
                            totalOwed,
                            unsettledBalance,
                            expenseCount,
                            info.isGhost()
                    );
                })
                .sorted(Comparator.comparing(MemberStatistics::getBalance).reversed())
                .collect(Collectors.toList());

        return statistics;
    }

    private static BigDecimal total(List<Expense> expenses, Amounts amounts) {
        return expenses.stream().map(amounts::of).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Gets the date for an expense.
     * Uses expenseDate if available, otherwise falls back to createdAt.
     */
    private LocalDate getExpenseDate(Expense expense) {
        if (expense.getExpenseDate() != null) {
            return expense.getExpenseDate();
        }
        if (expense.getCreatedAt() != null) {
            return expense.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        return LocalDate.now();
    }
}
