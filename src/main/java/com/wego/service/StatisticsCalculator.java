package com.wego.service;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Works out a trip's statistics from its records.
 *
 * Every amount is counted in the trip's currency by the one rule (TripCurrency). An
 * answer says whether that worked for all of them: one that counted an amount unconverted
 * is wrong by the rate, so StatisticsService does not keep it.
 *
 * @contract
 *   - invariant: reads only; checks no permission (StatisticsService does)
 */
@Slf4j
@Service
@RequiredArgsConstructor
class StatisticsCalculator {

    /**
     * Figures, and whether every amount in them was truly in the trip's currency.
     *
     * @param answer the figures
     * @param complete false when a rate could not be had and an amount counted unconverted
     */
    record Figures<T>(T answer, boolean complete) {

        static <T> Figures<T> complete(T answer) {
            return new Figures<>(answer, true);
        }
    }


    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final PaymentRepository paymentRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final GhostMemberRepository ghostMemberRepository;
    private final ParticipantResolver participantResolver;
    private final ExpenseAggregator expenseAggregator;
    private final ExchangeRateService exchangeRateService;

    @Transactional(readOnly = true)
    public Figures<CategoryBreakdownResponse> getCategoryBreakdown(UUID tripId) {
        log.debug("Getting category breakdown for trip {}", tripId);

        Trip trip = findTrip(tripId);
        String baseCurrency = trip.getBaseCurrency();
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        TripCurrency money = inTripCurrency(baseCurrency);
        List<CategoryBreakdown> breakdowns = expenseAggregator.aggregateByCategory(expenses, money);

        log.debug("Found {} categories for trip {}", breakdowns.size(), tripId);
        return new Figures<>(CategoryBreakdownResponse.from(breakdowns, baseCurrency), money.allConverted());
    }

    @Transactional(readOnly = true)
    public Figures<TrendResponse> getTrend(UUID tripId) {
        log.debug("Getting expense trend for trip {}", tripId);

        Trip trip = findTrip(tripId);
        String baseCurrency = trip.getBaseCurrency();
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        TripCurrency money = inTripCurrency(baseCurrency);
        List<TrendDataPoint> dataPoints = expenseAggregator.aggregateByDate(expenses, money);

        log.debug("Found {} data points for trip {}", dataPoints.size(), tripId);
        return new Figures<>(TrendResponse.from(dataPoints, baseCurrency), money.allConverted());
    }

    @Transactional(readOnly = true)
    public Figures<MemberStatisticsResponse> getMemberStatistics(UUID tripId) {
        log.debug("Getting member statistics for trip {}", tripId);

        Trip trip = findTrip(tripId);
        String baseCurrency = trip.getBaseCurrency();

        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<ExpenseSplit> splits = expenseSplitRepository.findByTripId(tripId);

        // Everyone who paid, shares, is a member or was added by name only
        Set<UUID> participantIds = new HashSet<>();
        expenses.forEach(e -> participantIds.add(e.getPaidBy()));
        splits.forEach(s -> participantIds.add(s.getUserId()));
        tripMemberRepository.findByTripId(tripId).forEach(m -> participantIds.add(m.getUserId()));
        ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId)
                .forEach(g -> participantIds.add(g.getId()));
        Map<UUID, ParticipantInfo> participantMap = participantResolver.resolveAll(participantIds);

        List<Payment> payments = paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        TripCurrency money = inTripCurrency(baseCurrency);
        List<MemberStatistics> statistics = expenseAggregator.aggregateByMember(
                expenses, splits, payments, participantMap, money);

        log.debug("Found {} member statistics for trip {}", statistics.size(), tripId);
        return new Figures<>(MemberStatisticsResponse.from(statistics, baseCurrency), money.allConverted());
    }

    // ========== Private Methods ==========

    private Trip findTrip(UUID tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));
    }

    /**
     * The amounts of this trip's records in its currency, by the one rule (TripCurrency).
     * An amount whose rate cannot be had counts unconverted, as on the settling page.
     */
    private TripCurrency inTripCurrency(String baseCurrency) {
        return TripCurrency.of(baseCurrency, exchangeRateService);
    }
}
