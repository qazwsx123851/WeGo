package com.wego.service;

import com.wego.domain.statistics.ExpenseAggregator;
import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.MemberStatisticsResponse;
import com.wego.dto.response.TrendResponse;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.entity.Trip;
import com.wego.entity.TripMember;
import com.wego.exception.ResourceNotFoundException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import com.wego.service.ParticipantResolver.ParticipantInfo;
import com.wego.service.StatisticsCalculator.Figures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * StatisticsCalculator with the real ExpenseAggregator: what is asserted is the figures a
 * trip's records come to, in the trip's currency.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StatisticsCalculator: a trip's figures, in its currency")
class StatisticsCalculatorTest {

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private ExpenseSplitRepository expenseSplitRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private TripMemberRepository tripMemberRepository;

    @Mock
    private GhostMemberRepository ghostMemberRepository;

    @Mock
    private ParticipantResolver participantResolver;

    @Mock
    private ExchangeRateService exchangeRateService;

    private StatisticsCalculator calculator;

    private final UUID tripId = UUID.randomUUID();
    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        calculator = new StatisticsCalculator(expenseRepository, expenseSplitRepository, paymentRepository,
                tripRepository, tripMemberRepository, ghostMemberRepository, participantResolver,
                new ExpenseAggregator(), exchangeRateService);
        lenient().when(tripRepository.findById(tripId))
                .thenReturn(Optional.of(Trip.builder().id(tripId).title("東京").baseCurrency("TWD").build()));
    }

    private Expense expense(String amount, String currency, String fixedRate, String category, UUID paidBy) {
        Expense expense = new Expense();
        expense.setId(UUID.randomUUID());
        expense.setTripId(tripId);
        expense.setAmount(new BigDecimal(amount));
        expense.setCurrency(currency);
        expense.setExchangeRate(fixedRate == null ? null : new BigDecimal(fixedRate));
        expense.setCategory(category);
        expense.setPaidBy(paidBy);
        expense.setExpenseDate(LocalDate.of(2026, 4, 10));
        return expense;
    }

    private ExpenseSplit share(Expense expense, UUID person, String amount) {
        ExpenseSplit share = new ExpenseSplit();
        share.setId(UUID.randomUUID());
        share.setExpenseId(expense.getId());
        share.setUserId(person);
        share.setAmount(new BigDecimal(amount));
        return share;
    }

    private void expenses(Expense... expenses) {
        when(expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId)).thenReturn(List.of(expenses));
    }

    /** The two people of the tests are members, and are who the resolver knows. */
    private void twoMembers() {
        when(tripMemberRepository.findByTripId(tripId)).thenReturn(List.of(
                TripMember.builder().tripId(tripId).userId(ming).build(),
                TripMember.builder().tripId(tripId).userId(mika).build()));
        when(ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId)).thenReturn(List.of());
        when(participantResolver.resolveAll(Set.of(ming, mika))).thenReturn(Map.of(
                ming, new ParticipantInfo(ming, "小明", null, false),
                mika, new ParticipantInfo(mika, "美香", null, false)));
    }

    private MemberStatisticsResponse.MemberItem of(MemberStatisticsResponse response, UUID person) {
        return response.getMembers().stream().filter(m -> m.getUserId().equals(person)).findFirst().orElseThrow();
    }

    @Nested
    @DisplayName("by category")
    class ByCategory {

        @Test
        @DisplayName("amounts in the trip's currency, or with no currency recorded, count as they are; no rate is asked for")
        void sameCurrency() {
            expenses(expense("500", "TWD", null, "FOOD", ming), expense("300", null, null, "FOOD", ming),
                    expense("200", "TWD", null, "TRANSPORT", mika));

            Figures<CategoryBreakdownResponse> figures = calculator.getCategoryBreakdown(tripId);

            assertThat(figures.complete()).isTrue();
            assertThat(figures.answer().getCurrency()).isEqualTo("TWD");
            assertThat(figures.answer().getTotalAmount()).isEqualByComparingTo("1000");
            assertThat(figures.answer().getCategories()).extracting(CategoryBreakdownResponse.CategoryItem::getCategory)
                    .containsExactly("FOOD", "TRANSPORT");
            verifyNoInteractions(exchangeRateService);
        }

        @Test
        @DisplayName("another currency: at the rate fixed on the expense when it has one, else at today's")
        void anotherCurrency() {
            Expense fixed = expense("1000", "JPY", "0.2", "FOOD", ming);
            Expense open = expense("100", "USD", null, "FOOD", ming);
            expenses(fixed, open);
            when(exchangeRateService.convert(new BigDecimal("100"), "USD", "TWD")).thenReturn(new BigDecimal("3100.00"));

            Figures<CategoryBreakdownResponse> figures = calculator.getCategoryBreakdown(tripId);

            assertThat(figures.complete()).isTrue();
            assertThat(figures.answer().getTotalAmount()).isEqualByComparingTo("3300.00");
            // the records themselves are untouched: no copy of them is made to carry the figure
            assertThat(fixed.getAmount()).isEqualByComparingTo("1000");
            assertThat(open.getCurrency()).isEqualTo("USD");
        }

        @Test
        @DisplayName("a rate that cannot be had - the amount counts unconverted and the figures say they are not complete")
        void rateNotToBeHad() {
            expenses(expense("100", "USD", null, "FOOD", ming));
            when(exchangeRateService.convert(any(), any(), any())).thenThrow(new RuntimeException("API error"));

            Figures<CategoryBreakdownResponse> figures = calculator.getCategoryBreakdown(tripId);

            assertThat(figures.complete()).isFalse();
            assertThat(figures.answer().getTotalAmount()).isEqualByComparingTo("100");
        }

        @Test
        @DisplayName("no expenses - nothing, and complete")
        void none() {
            expenses();

            Figures<CategoryBreakdownResponse> figures = calculator.getCategoryBreakdown(tripId);

            assertThat(figures.answer().getCategories()).isEmpty();
            assertThat(figures.complete()).isTrue();
        }

        @Test
        @DisplayName("no such trip - not found")
        void noTrip() {
            when(tripRepository.findById(tripId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> calculator.getCategoryBreakdown(tripId)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("by day")
    class ByDay {

        @Test
        @DisplayName("a day's expenses add up in the trip's currency")
        void aDay() {
            expenses(expense("500", "TWD", null, "FOOD", ming), expense("1000", "JPY", "0.2", "FOOD", ming));

            Figures<TrendResponse> figures = calculator.getTrend(tripId);

            assertThat(figures.complete()).isTrue();
            assertThat(figures.answer().getCurrency()).isEqualTo("TWD");
            assertThat(figures.answer().getDataPoints()).hasSize(1);
            assertThat(figures.answer().getDataPoints().get(0).getAmount()).isEqualByComparingTo("700.00");
            assertThat(figures.answer().getDataPoints().get(0).getCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("no such trip - not found")
        void noTrip() {
            when(tripRepository.findById(tripId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> calculator.getTrend(tripId)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("by member")
    class ByMember {

        @Test
        @DisplayName("what was paid, each share and each payment are all counted in the trip's currency")
        void inTheTripsCurrency() {
            twoMembers();
            // 小明 paid 9000 JPY at a fixed 0.2 (1800 TWD), shared in two
            Expense dinner = expense("9000", "JPY", "0.2", "FOOD", ming);
            expenses(dinner);
            when(expenseSplitRepository.findByTripId(tripId))
                    .thenReturn(List.of(share(dinner, ming, "4500"), share(dinner, mika, "4500")));
            // 美香 paid back 10 USD, recorded before the trip's currency was TWD
            when(paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId)).thenReturn(List.of(
                    Payment.builder().tripId(tripId).payerId(mika).payeeId(ming)
                            .amount(new BigDecimal("10")).currency("USD").build()));
            when(exchangeRateService.convert(new BigDecimal("10"), "USD", "TWD")).thenReturn(new BigDecimal("310.00"));

            Figures<MemberStatisticsResponse> figures = calculator.getMemberStatistics(tripId);

            assertThat(figures.complete()).isTrue();
            MemberStatisticsResponse response = figures.answer();
            assertThat(response.getCurrency()).isEqualTo("TWD");
            assertThat(of(response, ming).getTotalPaid()).isEqualByComparingTo("1800.00");
            assertThat(of(response, ming).getTotalOwed()).isEqualByComparingTo("900.00");
            assertThat(of(response, mika).getTotalOwed()).isEqualByComparingTo("900.00");
            // 美香 owed 900 and paid 310 of it back
            assertThat(of(response, mika).getUnsettledBalance()).isEqualByComparingTo("-590.00");
            assertThat(of(response, ming).getUnsettledBalance()).isEqualByComparingTo("590.00");
        }

        @Test
        @DisplayName("members who spent nothing are listed all the same")
        void membersWithoutExpenses() {
            twoMembers();
            Expense taxi = expense("600", "TWD", null, "TRANSPORT", ming);
            expenses(taxi);
            when(expenseSplitRepository.findByTripId(tripId)).thenReturn(List.of(share(taxi, ming, "600")));
            when(paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId)).thenReturn(List.of());

            MemberStatisticsResponse response = calculator.getMemberStatistics(tripId).answer();

            assertThat(response.getMembers()).hasSize(2);
            assertThat(of(response, mika).getTotalPaid()).isEqualByComparingTo("0");
        }

        @Test
        @DisplayName("nobody and nothing - an empty answer")
        void nobody() {
            expenses();
            when(expenseSplitRepository.findByTripId(tripId)).thenReturn(List.of());
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(List.of());
            when(ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId)).thenReturn(List.of());
            when(participantResolver.resolveAll(Set.of())).thenReturn(Map.of());
            when(paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId)).thenReturn(List.of());

            assertThat(calculator.getMemberStatistics(tripId).answer().getMembers()).isEmpty();
        }

        @Test
        @DisplayName("a rate that cannot be had - no exception; the figures say they are not complete")
        void rateNotToBeHad() {
            twoMembers();
            Expense hotel = expense("100", "USD", null, "ACCOMMODATION", ming);
            expenses(hotel);
            when(expenseSplitRepository.findByTripId(tripId)).thenReturn(List.of(share(hotel, mika, "100")));
            when(paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId)).thenReturn(List.of());
            when(exchangeRateService.convert(any(), any(), any())).thenThrow(new RuntimeException("API error"));

            Figures<MemberStatisticsResponse> figures = calculator.getMemberStatistics(tripId);

            assertThat(figures.complete()).isFalse();
            assertThat(of(figures.answer(), ming).getTotalPaid()).isEqualByComparingTo("100");
        }
    }
}
