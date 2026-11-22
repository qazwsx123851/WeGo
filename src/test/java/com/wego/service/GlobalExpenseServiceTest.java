package com.wego.service;

import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripExpenseSummaryResponse;
import com.wego.entity.Trip;
import com.wego.entity.TripMember;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for GlobalExpenseService.
 *
 * @contract
 *   - a trip's figure is the one SettlementService gives for that trip
 *   - trips without shared expenses are left out
 *   - the trip that starts latest comes first
 */
@ExtendWith(MockitoExtension.class)
class GlobalExpenseServiceTest {

    @Mock
    private TripMemberRepository tripMemberRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private SettlementService settlementService;

    @InjectMocks
    private GlobalExpenseService globalExpenseService;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
    }

    private Trip trip(String title, LocalDate start) {
        return Trip.builder().id(UUID.randomUUID()).title(title).startDate(start).endDate(start.plusDays(3))
                .baseCurrency("TWD").build();
    }

    private void member(Trip... trips) {
        when(tripMemberRepository.findByUserId(userId)).thenReturn(List.of(trips).stream()
                .map(trip -> TripMember.builder().userId(userId).tripId(trip.getId()).build()).toList());
        when(tripRepository.findAllById(any())).thenReturn(List.of(trips));
    }

    private void settled(Trip trip, String currency, String total, int count, String balance) {
        when(settlementService.calculateSettlement(trip.getId(), userId)).thenReturn(SettlementResponse.builder()
                .settlements(List.of())
                .baseCurrency(currency)
                .totalExpenses(new BigDecimal(total))
                .expenseCount(count)
                .userBalances(balance != null ? Map.of(userId, new BigDecimal(balance)) : Map.of())
                .build());
    }

    @Test
    @DisplayName("no trips: nothing, and nothing is settled")
    void getTripSummaries_noTrips() {
        when(tripMemberRepository.findByUserId(userId)).thenReturn(List.of());

        assertThat(globalExpenseService.getTripSummaries(userId)).isEmpty();
        verify(settlementService, never()).calculateSettlement(any(), any());
    }

    @Test
    @DisplayName("a trip's figures are the settlement's: its currency, total, count and the user's balance")
    void getTripSummaries_takesTheSettlementsFigures() {
        Trip tokyo = trip("東京四天", LocalDate.of(2026, 4, 10));
        member(tokyo);
        settled(tokyo, "JPY", "149400", 12, "-3200");

        List<TripExpenseSummaryResponse> result = globalExpenseService.getTripSummaries(userId);

        assertThat(result).hasSize(1);
        TripExpenseSummaryResponse summary = result.get(0);
        assertThat(summary.getTripId()).isEqualTo(tokyo.getId());
        assertThat(summary.getTripTitle()).isEqualTo("東京四天");
        assertThat(summary.getBaseCurrency()).isEqualTo("JPY");
        assertThat(summary.getTotalExpenses()).isEqualByComparingTo("149400");
        assertThat(summary.getExpenseCount()).isEqualTo(12);
        assertThat(summary.getUserBalance()).isEqualByComparingTo("-3200");
    }

    @Test
    @DisplayName("a trip without shared expenses is left out")
    void getTripSummaries_leavesOutTripsWithoutExpenses() {
        Trip tokyo = trip("東京四天", LocalDate.of(2026, 4, 10));
        Trip empty = trip("還沒記帳", LocalDate.of(2026, 8, 1));
        member(tokyo, empty);
        settled(tokyo, "TWD", "9000", 3, "1500");
        settled(empty, "TWD", "0", 0, null);

        assertThat(globalExpenseService.getTripSummaries(userId))
                .extracting(TripExpenseSummaryResponse::getTripTitle).containsExactly("東京四天");
    }

    @Test
    @DisplayName("a member with no balance in a trip has zero, not null")
    void getTripSummaries_noBalanceIsZero() {
        Trip tokyo = trip("東京四天", LocalDate.of(2026, 4, 10));
        member(tokyo);
        settled(tokyo, "TWD", "9000", 3, null);

        assertThat(globalExpenseService.getTripSummaries(userId).get(0).getUserBalance()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("the trip that starts latest comes first")
    void getTripSummaries_latestFirst() {
        Trip spring = trip("春天", LocalDate.of(2026, 4, 10));
        Trip winter = trip("冬天", LocalDate.of(2026, 12, 20));
        Trip summer = trip("夏天", LocalDate.of(2026, 7, 1));
        member(spring, winter, summer);
        settled(spring, "TWD", "100", 1, "0");
        settled(winter, "TWD", "100", 1, "0");
        settled(summer, "TWD", "100", 1, "0");

        assertThat(globalExpenseService.getTripSummaries(userId))
                .extracting(TripExpenseSummaryResponse::getTripTitle).containsExactly("冬天", "夏天", "春天");
    }
}
