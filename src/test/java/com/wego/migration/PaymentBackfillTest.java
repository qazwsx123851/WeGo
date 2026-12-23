package com.wego.migration;

import com.wego.domain.settlement.Balances;
import com.wego.domain.settlement.Balances.Between;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.entity.Trip;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import com.wego.service.TripMoneyCaches;
import com.wego.service.ExchangeRateService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link PaymentBackfill}, against a real database: what was recorded before there
 * were payment records comes out with the same people owing the same amounts.
 */
@Tag("fast")
@DataJpaTest
@ActiveProfiles("test")
@DisplayName("PaymentBackfill")
class PaymentBackfillTest {

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ExpenseSplitRepository expenseSplitRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private TripRepository tripRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private ExchangeRateService rates;
    private ConcurrentMapCacheManager caches;
    private PaymentBackfill backfill;

    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();
    private final UUID daiki = UUID.randomUUID();
    private Trip trip;

    @BeforeEach
    void setUp() {
        rates = mock(ExchangeRateService.class);
        caches = new ConcurrentMapCacheManager("settlement", "statistics-category", "statistics-trend", "statistics-members");
        backfill = backfill(true);
        trip = tripRepository.save(aTrip("TWD"));
    }

    private PaymentBackfill backfill(boolean enabled) {
        return new PaymentBackfill(expenseRepository, expenseSplitRepository, paymentRepository, tripRepository,
                rates, new TripMoneyCaches(caches), transactionManager, enabled);
    }

    private Trip aTrip(String currency) {
        return Trip.builder().title("東京四天").startDate(LocalDate.of(2026, 4, 10)).endDate(LocalDate.of(2026, 4, 13))
                .baseCurrency(currency).ownerId(ming).build();
    }

    /** An expense with its shares: (person, amount, settled), … */
    private Expense spent(Trip in, String amount, String currency, BigDecimal rate, UUID payer, Object... shares) {
        Expense expense = expenseRepository.save(Expense.builder().tripId(in.getId()).description("花費")
                .amount(new BigDecimal(amount)).currency(currency).exchangeRate(rate).paidBy(payer).createdBy(payer).build());
        for (int i = 0; i < shares.length; i += 3) {
            boolean settled = (Boolean) shares[i + 2];
            expenseSplitRepository.save(ExpenseSplit.builder().expenseId(expense.getId()).userId((UUID) shares[i])
                    .amount(new BigDecimal((String) shares[i + 1]))
                    .isSettled(settled).settledAt(settled ? Instant.parse("2026-04-20T08:00:00Z") : null).build());
        }
        return expense;
    }

    /** Where everyone stands, counting only the shares for which `counts` holds, less the payments. */
    private Map<UUID, BigDecimal> standing(Trip in, Predicate<ExpenseSplit> counts) {
        Map<UUID, Expense> expenses = new java.util.HashMap<>();
        expenseRepository.findByTripIdOrderByCreatedAtDesc(in.getId()).forEach(expense -> expenses.put(expense.getId(), expense));
        List<Between> owed = new ArrayList<>();
        for (ExpenseSplit split : expenseSplitRepository.findByTripId(in.getId())) {
            Expense expense = expenses.get(split.getExpenseId());
            if (!counts.test(split) || split.getUserId().equals(expense.getPaidBy())) {
                continue;
            }
            BigDecimal fixed = expense.atFixedRate(split.getAmount());
            owed.add(new Between(split.getUserId(), expense.getPaidBy(), fixed != null ? fixed : split.getAmount()));
        }
        List<Between> paid = paymentRepository.findByTripIdOrderByCreatedAtDesc(in.getId()).stream()
                .map(payment -> new Between(payment.getPayerId(), payment.getPayeeId(), payment.getAmount())).toList();
        Map<UUID, BigDecimal> balances = Balances.of(owed, paid);
        balances.replaceAll((person, amount) -> amount.stripTrailingZeros());
        return balances;
    }

    private List<org.assertj.core.groups.Tuple> payments(Trip in) {
        return paymentRepository.findByTripIdOrderByCreatedAtDesc(in.getId()).stream()
                .map(payment -> tuple(payment.getPayerId(), payment.getPayeeId(),
                        payment.getAmount().stripTrailingZeros().toPlainString(), payment.getCurrency()))
                .toList();
    }

    @Test
    @DisplayName("shares marked as settled become one payment per two people; the marks are cleared; everyone stands where they stood")
    void settledSharesBecomePayments() {
        // 美香 settled two shares with 小明; 大輝 settled one of two
        spent(trip, "300", "TWD", null, ming, ming, "100", true, mika, "100", true, daiki, "100", true);
        spent(trip, "90", "TWD", null, ming, mika, "40", true, daiki, "50", false);
        Map<UUID, BigDecimal> before = standing(trip, split -> !split.isSettled());

        PaymentBackfill.Result result = backfill.backfill();

        assertThat(result).isEqualTo(new PaymentBackfill.Result(0, 1, 2, 0));
        assertThat(payments(trip)).containsExactlyInAnyOrder(
                tuple(mika, ming, "140", "TWD"), tuple(daiki, ming, "100", "TWD"));
        assertThat(expenseSplitRepository.findByTripId(trip.getId())).noneMatch(ExpenseSplit::isSettled)
                .allSatisfy(split -> assertThat(split.getSettledAt()).isNull());
        // Now every share counts, and the payments are taken off: the same as before
        assertThat(standing(trip, split -> true)).isEqualTo(before);
        assertThat(before.get(daiki)).isEqualByComparingTo("-50");
    }

    @Test
    @DisplayName("a payment made by the backfill has nobody who recorded it, and the time the shares were settled")
    void madeByNobody() {
        spent(trip, "200", "TWD", null, ming, ming, "100", false, mika, "100", true);

        backfill.backfill();

        Payment payment = paymentRepository.findByTripIdOrderByCreatedAtDesc(trip.getId()).get(0);
        assertThat(payment.getRecordedBy()).isNull();
        assertThat(payment.getCreatedAt()).isEqualTo(Instant.parse("2026-04-20T08:00:00Z"));
    }

    @Test
    @DisplayName("what two people settled for each other is offset; two who offset exactly get no payment, and their marks are cleared too")
    void offset() {
        spent(trip, "100", "TWD", null, ming, mika, "100", true);
        spent(trip, "30", "TWD", null, mika, ming, "30", true);
        spent(trip, "50", "TWD", null, ming, daiki, "50", true);
        spent(trip, "50", "TWD", null, daiki, ming, "50", true);
        Map<UUID, BigDecimal> before = standing(trip, split -> !split.isSettled());

        backfill.backfill();

        assertThat(payments(trip)).containsExactly(tuple(mika, ming, "70", "TWD"));
        assertThat(expenseSplitRepository.findByTripId(trip.getId())).noneMatch(ExpenseSplit::isSettled);
        assertThat(standing(trip, split -> true)).isEqualTo(before).isEmpty();
    }

    @Test
    @DisplayName("the payer's own share, marked as settled, makes no payment; the mark is cleared")
    void ownShare() {
        spent(trip, "200", "TWD", null, ming, ming, "100", true, mika, "100", false);

        PaymentBackfill.Result result = backfill.backfill();

        assertThat(result.tripsConverted()).isEqualTo(1);
        assertThat(result.paymentsMade()).isZero();
        assertThat(paymentRepository.findAll()).isEmpty();
        assertThat(expenseSplitRepository.findByTripId(trip.getId())).noneMatch(ExpenseSplit::isSettled);
    }

    @Test
    @DisplayName("run again, it does nothing more")
    void again() {
        spent(trip, "200", "TWD", null, ming, ming, "100", false, mika, "100", true);
        backfill.backfill();
        Map<UUID, BigDecimal> after = standing(trip, split -> true);

        PaymentBackfill.Result second = backfill.backfill();

        assertThat(second).isEqualTo(new PaymentBackfill.Result(0, 0, 0, 0));
        assertThat(paymentRepository.findAll()).hasSize(1);
        assertThat(standing(trip, split -> true)).isEqualTo(after);
    }

    @Test
    @DisplayName("a foreign expense without a rate gets today's fixed on it; one that has a rate, or is in the trip's currency, is left alone")
    void ratesFixed() {
        when(rates.rateToFix("JPY", "TWD")).thenReturn(new BigDecimal("0.215000"));
        Expense sushi = spent(trip, "9000", "JPY", null, ming, mika, "3000", false);
        Expense ramen = spent(trip, "1000", "JPY", new BigDecimal("0.230000"), ming, mika, "500", false);
        Expense tea = spent(trip, "100", "TWD", null, ming, mika, "50", false);

        PaymentBackfill.Result result = backfill.backfill();

        assertThat(result.ratesFixed()).isEqualTo(1);
        assertThat(expenseRepository.findById(sushi.getId()).orElseThrow().getExchangeRate()).isEqualByComparingTo("0.215");
        assertThat(expenseRepository.findById(ramen.getId()).orElseThrow().getExchangeRate()).isEqualByComparingTo("0.23");
        assertThat(expenseRepository.findById(tea.getId()).orElseThrow().getExchangeRate()).isNull();
    }

    @Test
    @DisplayName("settled shares of a foreign expense are paid in the trip's currency, at the rate just fixed")
    void foreignSettled() {
        when(rates.rateToFix("JPY", "TWD")).thenReturn(new BigDecimal("0.215000"));
        spent(trip, "9000", "JPY", null, ming, ming, "3000", false, mika, "3000", true, daiki, "3000", false);

        backfill.backfill();

        assertThat(payments(trip)).containsExactly(tuple(mika, ming, "645", "TWD"));
    }

    @Test
    @DisplayName("no rate to be had now: the trip waits, untouched, and is converted on a later run; other trips do not wait for it")
    void waitsForARate() {
        when(rates.rateToFix("JPY", "TWD")).thenReturn(null);
        spent(trip, "9000", "JPY", null, ming, mika, "3000", true);
        Trip domestic = tripRepository.save(aTrip("TWD"));
        spent(domestic, "200", "TWD", null, ming, mika, "100", true);

        PaymentBackfill.Result first = backfill.backfill();

        assertThat(first).isEqualTo(new PaymentBackfill.Result(0, 1, 1, 1));
        assertThat(payments(trip)).isEmpty();
        assertThat(expenseSplitRepository.findByTripId(trip.getId())).allMatch(ExpenseSplit::isSettled);
        assertThat(payments(domestic)).containsExactly(tuple(mika, ming, "100", "TWD"));

        when(rates.rateToFix("JPY", "TWD")).thenReturn(new BigDecimal("0.2"));
        PaymentBackfill.Result second = backfill.backfill();

        assertThat(second).isEqualTo(new PaymentBackfill.Result(1, 1, 1, 0));
        assertThat(payments(trip)).containsExactly(tuple(mika, ming, "600", "TWD"));
    }

    @Test
    @DisplayName("what was kept about a converted trip is forgotten")
    void forgetsWhatWasKept() {
        spent(trip, "200", "TWD", null, ming, mika, "100", true);
        caches.getCache("settlement").put(trip.getId(), "kept");
        caches.getCache("statistics-members").put(trip.getId(), "kept");

        backfill.backfill();

        assertThat(caches.getCache("settlement").get(trip.getId())).isNull();
        assertThat(caches.getCache("statistics-members").get(trip.getId())).isNull();
    }

    @Test
    @DisplayName("at startup: it runs; a failure is logged and does not stop the application; turned off, it reads nothing")
    void atStartup() {
        spent(trip, "200", "TWD", null, ming, mika, "100", true);

        backfill.run(new DefaultApplicationArguments());
        assertThat(paymentRepository.findAll()).hasSize(1);

        ExpenseSplitRepository broken = mock(ExpenseSplitRepository.class);
        when(broken.findTripIdsWithSettledSplits()).thenThrow(new IllegalStateException("db is down"));
        PaymentBackfill failing = new PaymentBackfill(expenseRepository, broken, paymentRepository, tripRepository,
                rates, new TripMoneyCaches(caches), transactionManager, true);
        assertThatCode(() -> failing.run(new DefaultApplicationArguments())).doesNotThrowAnyException();

        ExpenseSplitRepository untouched = mock(ExpenseSplitRepository.class);
        new PaymentBackfill(expenseRepository, untouched, paymentRepository, tripRepository,
                rates, new TripMoneyCaches(caches), transactionManager, false).run(new DefaultApplicationArguments());
        verify(untouched, never()).findTripIdsWithSettledSplits();
        Mockito.verifyNoMoreInteractions(untouched);
    }

    @Test
    @DisplayName("without a rate service nothing is fixed, and trips in one currency are still converted")
    void withoutRateService() {
        spent(trip, "200", "TWD", null, ming, mika, "100", true);
        spent(trip, "9000", "JPY", null, ming, mika, "3000", false);
        PaymentBackfill plain = new PaymentBackfill(expenseRepository, expenseSplitRepository, paymentRepository,
                tripRepository, null, new TripMoneyCaches(caches), transactionManager, true);

        PaymentBackfill.Result result = plain.backfill();

        assertThat(result).isEqualTo(new PaymentBackfill.Result(0, 1, 1, 0));
        verify(rates, never()).rateToFix(any(), any());
    }
}
