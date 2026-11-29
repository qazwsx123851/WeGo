package com.wego.service;

import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripExpenseSummaryResponse;
import com.wego.entity.Trip;
import com.wego.entity.TripMember;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * A member's shared expenses across all their trips.
 *
 * Each trip is settled by {@link SettlementService}, the way the trip's own expense page
 * does it, so a figure here is the figure there: amounts in other currencies converted to
 * the trip's currency, what has been marked as paid left out.
 *
 * @contract
 *   - All methods cover only the trips the user is a member of
 *   - calledBy: GlobalExpenseController
 *   - calls: TripMemberRepository, TripRepository, SettlementService
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GlobalExpenseService {

    private final TripMemberRepository tripMemberRepository;
    private final TripRepository tripRepository;
    private final SettlementService settlementService;

    /**
     * Where each of the user's trips stands for them.
     *
     * @contract
     *   - pre: userId != null
     *   - post: one entry per trip the user is a member of that has at least one shared
     *           expense; the trip that starts latest first
     *   - post: userBalance is never null
     *   - calls: TripMemberRepository#findByUserId, TripRepository#findAllById,
     *            SettlementService#calculateSettlement (cached per trip)
     *   - calledBy: GlobalExpenseController#showExpenseOverview
     *
     * @param userId The user
     * @return The trips with shared expenses
     */
    public List<TripExpenseSummaryResponse> getTripSummaries(UUID userId) {
        List<UUID> tripIds = tripMemberRepository.findByUserId(userId).stream()
                .map(TripMember::getTripId)
                .toList();
        if (tripIds.isEmpty()) {
            return List.of();
        }

        List<TripExpenseSummaryResponse> summaries = new ArrayList<>();
        for (Trip trip : tripRepository.findAllById(tripIds)) {
            SettlementResponse settlement = settlementService.calculateSettlement(trip.getId(), userId);
            if (settlement == null || settlement.getExpenseCount() == 0) {
                continue;
            }
            BigDecimal balance = settlement.getUserBalances() != null
                    ? settlement.getUserBalances().getOrDefault(userId, BigDecimal.ZERO) : BigDecimal.ZERO;
            summaries.add(TripExpenseSummaryResponse.builder()
                    .tripId(trip.getId())
                    .tripTitle(trip.getTitle())
                    .startDate(trip.getStartDate())
                    .baseCurrency(settlement.getBaseCurrency())
                    .totalExpenses(settlement.getTotalExpenses() != null ? settlement.getTotalExpenses() : BigDecimal.ZERO)
                    .expenseCount(settlement.getExpenseCount())
                    .userBalance(balance)
                    .build());
        }
        summaries.sort(Comparator.comparing(TripExpenseSummaryResponse::getStartDate,
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(TripExpenseSummaryResponse::getTripTitle, Comparator.nullsLast(Comparator.naturalOrder())));
        log.debug("User {} has shared expenses in {} of {} trips", userId, summaries.size(), tripIds.size());
        return summaries;
    }
}
