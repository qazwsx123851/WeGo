package com.wego.repository;

import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.entity.Trip;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The queries payment records brought: PaymentRepository's own, and the ones the backfill
 * and the settlement use on trips, expenses and shares.
 */
@Tag("fast")
@DataJpaTest
@ActiveProfiles("test")
@DisplayName("PaymentRepository")
class PaymentRepositoryTest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private TripRepository tripRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ExpenseSplitRepository expenseSplitRepository;

    @Autowired
    private EntityManager entityManager;

    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();
    private final UUID ghost = UUID.randomUUID();
    private Trip trip;
    private Trip other;

    @BeforeEach
    void setUp() {
        trip = tripRepository.save(aTrip("東京四天", "TWD"));
        other = tripRepository.save(aTrip("首爾三天", "TWD"));
    }

    private Trip aTrip(String title, String currency) {
        return Trip.builder().title(title).startDate(LocalDate.of(2026, 4, 10)).endDate(LocalDate.of(2026, 4, 13))
                .baseCurrency(currency).ownerId(ming).build();
    }

    private Payment pay(Trip in, UUID from, UUID to, String amount, String at) {
        return paymentRepository.save(Payment.builder().tripId(in.getId()).payerId(from).payeeId(to)
                .amount(new BigDecimal(amount)).currency("TWD").recordedBy(ming).createdAt(Instant.parse(at)).build());
    }

    private Expense spend(Trip in, String currency, BigDecimal rate) {
        return expenseRepository.save(Expense.builder().tripId(in.getId()).description("花費").amount(new BigDecimal("100"))
                .currency(currency).exchangeRate(rate).paidBy(ming).createdBy(ming).build());
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @DisplayName("a payment is kept as it was recorded; a record made by the backfill has nobody who recorded it")
    void saved() {
        Payment made = pay(trip, mika, ming, "1234.56", "2026-04-12T03:00:00Z");
        Payment backfilled = paymentRepository.save(Payment.builder().tripId(trip.getId()).payerId(ghost).payeeId(ming)
                .amount(new BigDecimal("10")).currency("JPY").build());
        flushAndClear();

        Payment found = paymentRepository.findById(made.getId()).orElseThrow();
        assertThat(found.getPayerId()).isEqualTo(mika);
        assertThat(found.getPayeeId()).isEqualTo(ming);
        assertThat(found.getAmount()).isEqualByComparingTo("1234.56");
        assertThat(found.getCurrency()).isEqualTo("TWD");
        assertThat(found.getRecordedBy()).isEqualTo(ming);
        assertThat(found.getCreatedAt()).isEqualTo(Instant.parse("2026-04-12T03:00:00Z"));
        assertThat(paymentRepository.findById(backfilled.getId()).orElseThrow().getRecordedBy()).isNull();
        assertThat(paymentRepository.findById(backfilled.getId()).orElseThrow().getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("a trip's payments, the latest first; another trip's are not among them")
    void byTrip() {
        Payment earlier = pay(trip, mika, ming, "100", "2026-04-11T03:00:00Z");
        Payment later = pay(trip, ghost, ming, "50", "2026-04-12T03:00:00Z");
        Payment elsewhere = pay(other, mika, ming, "70", "2026-04-13T03:00:00Z");

        assertThat(paymentRepository.findByTripIdOrderByCreatedAtDesc(trip.getId()))
                .extracting(Payment::getId).containsExactly(later.getId(), earlier.getId());
        assertThat(paymentRepository.findByIdAndTripId(earlier.getId(), trip.getId())).isPresent();
        assertThat(paymentRepository.findByIdAndTripId(elsewhere.getId(), trip.getId())).isEmpty();
    }

    @Test
    @DisplayName("whether a person paid or was paid in a trip")
    void existsByPerson() {
        pay(trip, mika, ming, "100", "2026-04-11T03:00:00Z");

        assertThat(paymentRepository.existsByTripIdAndPerson(trip.getId(), mika)).isTrue();
        assertThat(paymentRepository.existsByTripIdAndPerson(trip.getId(), ming)).isTrue();
        assertThat(paymentRepository.existsByTripIdAndPerson(trip.getId(), ghost)).isFalse();
        assertThat(paymentRepository.existsByTripIdAndPerson(other.getId(), mika)).isFalse();
    }

    @Test
    @DisplayName("a placeholder merged into a member: its payments are the member's, in this trip only; one between the two goes")
    void merged() {
        Payment paidByGhost = pay(trip, ghost, ming, "100", "2026-04-11T03:00:00Z");
        Payment paidToGhost = pay(trip, ming, ghost, "30", "2026-04-11T04:00:00Z");
        Payment betweenTheTwo = pay(trip, ghost, mika, "20", "2026-04-11T05:00:00Z");
        Payment elsewhere = pay(other, ghost, ming, "70", "2026-04-11T06:00:00Z");

        int payers = paymentRepository.updatePayerForTrip(trip.getId(), ghost, mika);
        int payees = paymentRepository.updatePayeeForTrip(trip.getId(), ghost, mika);
        int dropped = paymentRepository.deleteSelfPaymentsByTripId(trip.getId());
        flushAndClear();

        assertThat(payers).isEqualTo(2);
        assertThat(payees).isEqualTo(1);
        assertThat(dropped).isEqualTo(1);
        assertThat(paymentRepository.findById(paidByGhost.getId()).orElseThrow().getPayerId()).isEqualTo(mika);
        assertThat(paymentRepository.findById(paidToGhost.getId()).orElseThrow().getPayeeId()).isEqualTo(mika);
        assertThat(paymentRepository.findById(betweenTheTwo.getId())).isEmpty();
        assertThat(paymentRepository.findById(elsewhere.getId()).orElseThrow().getPayerId()).isEqualTo(ghost);
    }

    @Test
    @DisplayName("deleting a trip's payments leaves the other trips' alone")
    void deleteByTrip() {
        pay(trip, mika, ming, "100", "2026-04-11T03:00:00Z");
        pay(trip, ghost, ming, "50", "2026-04-12T03:00:00Z");
        Payment elsewhere = pay(other, mika, ming, "70", "2026-04-13T03:00:00Z");

        paymentRepository.deleteByTripId(trip.getId());
        flushAndClear();

        assertThat(paymentRepository.findAll()).extracting(Payment::getId).containsExactly(elsewhere.getId());
    }

    @Test
    @DisplayName("a trip can be read for writing")
    void tripForUpdate() {
        assertThat(tripRepository.findByIdForUpdate(trip.getId())).map(Trip::getTitle).contains("東京四天");
        assertThat(tripRepository.findByIdForUpdate(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("expenses in another currency than their trip's that have no rate: only those")
    void foreignWithoutRate() {
        Expense foreign = spend(trip, "JPY", null);
        spend(trip, "JPY", new BigDecimal("0.215"));
        spend(trip, "TWD", null);
        Trip inYen = tripRepository.save(aTrip("大阪", "JPY"));
        spend(inYen, "JPY", null);
        Expense twdInYenTrip = spend(inYen, "TWD", null);

        assertThat(expenseRepository.findForeignWithoutRate()).extracting(Expense::getId)
                .containsExactlyInAnyOrder(foreign.getId(), twdInYenTrip.getId());
    }

    @Test
    @DisplayName("the trips that still have shares marked as settled, each once")
    void tripsWithSettledShares() {
        Expense dinner = spend(trip, "TWD", null);
        expenseSplitRepository.save(ExpenseSplit.builder().expenseId(dinner.getId()).userId(mika).amount(new BigDecimal("50")).isSettled(true).build());
        expenseSplitRepository.save(ExpenseSplit.builder().expenseId(dinner.getId()).userId(ghost).amount(new BigDecimal("50")).isSettled(true).build());
        Expense lunch = spend(other, "TWD", null);
        expenseSplitRepository.save(ExpenseSplit.builder().expenseId(lunch.getId()).userId(mika).amount(new BigDecimal("50")).build());

        assertThat(expenseSplitRepository.findTripIdsWithSettledSplits()).containsExactly(trip.getId());
    }
}
