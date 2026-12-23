package com.wego.service;

import com.wego.config.CacheNames;
import com.wego.domain.statistics.CategoryBreakdown;
import com.wego.domain.statistics.ExpenseAggregator;
import com.wego.domain.statistics.MemberStatistics;
import com.wego.domain.statistics.TrendDataPoint;
import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.MemberStatisticsResponse;
import com.wego.dto.response.TrendResponse;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.entity.GhostMember;
import com.wego.entity.Trip;
import com.wego.exception.ResourceNotFoundException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import com.wego.service.ParticipantResolver.ParticipantInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Delegate bean for statistics cache operations.
 * Extracted from StatisticsService to fix Spring AOP proxy bypass
 * on self-invoked @Cacheable methods.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class StatisticsCacheDelegate {

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final PaymentRepository paymentRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final GhostMemberRepository ghostMemberRepository;
    private final ParticipantResolver participantResolver;
    private final ExpenseAggregator expenseAggregator;
    private final ExchangeRateService exchangeRateService;

    @Cacheable(value = CacheNames.STATISTICS_CATEGORY, key = "#tripId")
    @Transactional(readOnly = true)
    public CategoryBreakdownResponse getCategoryBreakdown(UUID tripId) {
        log.debug("Getting category breakdown for trip {}", tripId);

        Trip trip = findTrip(tripId);
        String baseCurrency = trip.getBaseCurrency();
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<Expense> convertedExpenses = convertExpensesToBaseCurrency(expenses, baseCurrency);
        List<CategoryBreakdown> breakdowns = expenseAggregator.aggregateByCategory(convertedExpenses);

        log.debug("Found {} categories for trip {}", breakdowns.size(), tripId);
        return CategoryBreakdownResponse.from(breakdowns, baseCurrency);
    }

    @Cacheable(value = CacheNames.STATISTICS_TREND, key = "#tripId")
    @Transactional(readOnly = true)
    public TrendResponse getTrend(UUID tripId) {
        log.debug("Getting expense trend for trip {}", tripId);

        Trip trip = findTrip(tripId);
        String baseCurrency = trip.getBaseCurrency();
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<Expense> convertedExpenses = convertExpensesToBaseCurrency(expenses, baseCurrency);
        List<TrendDataPoint> dataPoints = expenseAggregator.aggregateByDate(convertedExpenses);

        log.debug("Found {} data points for trip {}", dataPoints.size(), tripId);
        return TrendResponse.from(dataPoints, baseCurrency);
    }

    @Cacheable(value = CacheNames.STATISTICS_MEMBERS, key = "#tripId")
    @Transactional(readOnly = true)
    public MemberStatisticsResponse getMemberStatistics(UUID tripId) {
        log.debug("Getting member statistics for trip {}", tripId);

        Trip trip = findTrip(tripId);
        String baseCurrency = trip.getBaseCurrency();

        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<ExpenseSplit> splits = expenseSplitRepository.findByTripId(tripId);

        List<Expense> convertedExpenses = convertExpensesToBaseCurrency(expenses, baseCurrency);
        List<ExpenseSplit> convertedSplits = convertSplitsToBaseCurrency(splits, expenses, baseCurrency);

        // Collect all participant UUIDs: from expenses, splits, trip members, and active ghost members
        Set<UUID> participantIds = new HashSet<>();
        convertedExpenses.forEach(e -> participantIds.add(e.getPaidBy()));
        convertedSplits.forEach(s -> participantIds.add(s.getUserId()));
        tripMemberRepository.findByTripId(tripId).forEach(m -> participantIds.add(m.getUserId()));
        ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId)
                .forEach(g -> participantIds.add(g.getId()));

        // Resolve all participants (real users + ghost members) via dual-source lookup
        Map<UUID, ParticipantInfo> participantMap = participantResolver.resolveAll(participantIds);

        // Payments are in the trip's currency; one from before the trip changed currency is converted
        List<Payment> payments = paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .map(payment -> payment.getCurrency() == null || payment.getCurrency().equals(baseCurrency)
                        ? payment
                        : Payment.builder()
                                .id(payment.getId()).tripId(payment.getTripId())
                                .payerId(payment.getPayerId()).payeeId(payment.getPayeeId())
                                .amount(convertToBaseCurrency(payment.getAmount(), payment.getCurrency(), baseCurrency))
                                .currency(baseCurrency).createdAt(payment.getCreatedAt())
                                .build())
                .toList();

        List<MemberStatistics> statistics = expenseAggregator.aggregateByMember(
                convertedExpenses, convertedSplits, payments, participantMap);

        log.debug("Found {} member statistics for trip {}", statistics.size(), tripId);
        return MemberStatisticsResponse.from(statistics, baseCurrency);
    }

    // ========== Private Methods ==========

    private Trip findTrip(UUID tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));
    }

    private List<Expense> convertExpensesToBaseCurrency(List<Expense> expenses, String baseCurrency) {
        return expenses.stream()
                .map(expense -> {
                    if (expense.getCurrency() == null || expense.getCurrency().equals(baseCurrency)) {
                        return expense;
                    }
                    BigDecimal convertedAmount = inBaseCurrency(expense.getAmount(), expense, baseCurrency);
                    Expense converted = new Expense();
                    converted.setId(expense.getId());
                    converted.setTripId(expense.getTripId());
                    converted.setDescription(expense.getDescription());
                    converted.setAmount(convertedAmount);
                    converted.setCategory(expense.getCategory());
                    converted.setCurrency(baseCurrency);
                    converted.setPaidBy(expense.getPaidBy());
                    converted.setExpenseDate(expense.getExpenseDate());
                    converted.setCreatedAt(expense.getCreatedAt());
                    converted.setCreatedBy(expense.getCreatedBy());
                    return converted;
                })
                .collect(Collectors.toList());
    }

    private List<ExpenseSplit> convertSplitsToBaseCurrency(
            List<ExpenseSplit> splits, List<Expense> expenses, String baseCurrency) {
        Map<UUID, Expense> expenseOf = expenses.stream()
                .collect(Collectors.toMap(Expense::getId, expense -> expense, (first, second) -> first));
        return splits.stream()
                .map(split -> {
                    Expense expense = expenseOf.get(split.getExpenseId());
                    if (expense == null || expense.getCurrency() == null || expense.getCurrency().equals(baseCurrency)) {
                        return split;
                    }
                    ExpenseSplit converted = new ExpenseSplit();
                    converted.setId(split.getId());
                    converted.setExpenseId(split.getExpenseId());
                    converted.setUserId(split.getUserId());
                    converted.setAmount(inBaseCurrency(split.getAmount(), expense, baseCurrency));
                    return converted;
                })
                .collect(Collectors.toList());
    }

    /**
     * A part of an expense in the trip's currency: at the rate fixed on the expense, or,
     * when it has none, at today's — the same as SettlementService.
     */
    private BigDecimal inBaseCurrency(BigDecimal part, Expense expense, String baseCurrency) {
        BigDecimal fixed = expense.atFixedRate(part);
        return fixed != null ? fixed : convertToBaseCurrency(part, expense.getCurrency(), baseCurrency);
    }

    private BigDecimal convertToBaseCurrency(BigDecimal amount, String fromCurrency, String baseCurrency) {
        if (fromCurrency == null || fromCurrency.equals(baseCurrency)) {
            return amount;
        }
        if (exchangeRateService == null) {
            log.warn("ExchangeRateService not available, using original amount");
            return amount;
        }
        try {
            return exchangeRateService.convert(amount, fromCurrency, baseCurrency);
        } catch (Exception e) {
            log.error("Failed to convert {} {} to {}: {}", amount, fromCurrency, baseCurrency, e.getMessage());
            return amount;
        }
    }

}
