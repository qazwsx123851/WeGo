package com.wego.service;

import com.wego.domain.permission.PermissionChecker;
import com.wego.domain.settlement.DebtSimplifier;
import com.wego.dto.response.PaymentResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.entity.SplitType;
import com.wego.entity.Trip;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.TripRepository;
import com.wego.service.ParticipantResolver.ParticipantInfo;
import com.wego.service.external.ExchangeRateException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link SettlementService}.
 *
 * @contract
 *   - What is still owed is the expenses' shares less the payments recorded; the debts are
 *     combined by the real DebtSimplifier
 *   - An expense in another currency counts at the rate fixed on it
 *   - Marking a payment records exactly the payment the trip asks for; taking it back
 *     deletes the record
 *   - The kept answer never stands in for the permission check
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SettlementServiceTest {

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private ExpenseSplitRepository expenseSplitRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private ParticipantResolver participantResolver;

    @Mock
    private PermissionChecker permissionChecker;

    @Mock
    private ExchangeRateService exchangeRateService;

    @Mock
    private StatisticsService statisticsService;

    @Mock
    private ApplicationEventPublisher events;

    private SettlementService settlementService;

    private UUID tripId;
    private UUID ming;
    private UUID mika;
    private UUID daiki;
    private Trip trip;

    private final List<Expense> expenses = new ArrayList<>();
    private final List<ExpenseSplit> splits = new ArrayList<>();
    private final List<Payment> payments = new ArrayList<>();

    @BeforeEach
    void setUp() {
        tripId = UUID.randomUUID();
        ming = UUID.randomUUID();
        mika = UUID.randomUUID();
        daiki = UUID.randomUUID();

        trip = Trip.builder()
                .id(tripId)
                .title("東京四天")
                .startDate(LocalDate.now())
                .endDate(LocalDate.now().plusDays(3))
                .baseCurrency("TWD")
                .ownerId(ming)
                .build();

        settlementService = new SettlementService(
                expenseRepository,
                expenseSplitRepository,
                paymentRepository,
                tripRepository,
                participantResolver,
                permissionChecker,
                new DebtSimplifier(),
                exchangeRateService,
                statisticsService,
                new ConcurrentMapCacheManager("settlement"),
                events
        );

        when(permissionChecker.canView(tripId, ming)).thenReturn(true);
        when(permissionChecker.canEdit(tripId, ming)).thenReturn(true);
        when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
        when(tripRepository.findByIdForUpdate(tripId)).thenReturn(Optional.of(trip));
        when(expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId)).thenReturn(expenses);
        when(expenseSplitRepository.findByTripId(tripId)).thenReturn(splits);
        when(paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId)).thenReturn(payments);
        when(participantResolver.resolveAll(anySet())).thenReturn(Map.of(
                ming, new ParticipantInfo(ming, "小明", null, false),
                mika, new ParticipantInfo(mika, "美香", null, false),
                daiki, new ParticipantInfo(daiki, "大輝", null, true)));
        // A saved payment is there for whoever reads next
        when(paymentRepository.save(any(Payment.class))).thenAnswer(saving -> {
            Payment payment = saving.getArgument(0);
            if (payment.getId() == null) {
                payment.setId(UUID.randomUUID());
            }
            payments.add(0, payment);
            return payment;
        });
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    /** An expense paid by `payer`, with one share per person as given (person, amount, person, amount, …). */
    private Expense spent(String amount, String currency, UUID payer, Object... shares) {
        Expense expense = Expense.builder()
                .id(UUID.randomUUID())
                .tripId(tripId)
                .description("花費")
                .amount(new BigDecimal(amount))
                .currency(currency)
                .paidBy(payer)
                .splitType(SplitType.CUSTOM)
                .createdBy(payer)
                .build();
        expenses.add(expense);
        for (int i = 0; i < shares.length; i += 2) {
            splits.add(ExpenseSplit.builder()
                    .id(UUID.randomUUID())
                    .expenseId(expense.getId())
                    .userId((UUID) shares[i])
                    .amount(new BigDecimal((String) shares[i + 1]))
                    .build());
        }
        return expense;
    }

    private Payment paid(UUID from, UUID to, String amount) {
        Payment payment = Payment.builder()
                .id(UUID.randomUUID()).tripId(tripId).payerId(from).payeeId(to)
                .amount(new BigDecimal(amount)).currency("TWD").recordedBy(ming).build();
        payments.add(payment);
        return payment;
    }

    /** The payments asked for, as (from, to, amount). */
    private List<org.assertj.core.groups.Tuple> asked(SettlementResponse settlement) {
        return settlement.getSettlements().stream()
                .map(item -> tuple(item.getFromUserId(), item.getToUserId(), item.getAmount().stripTrailingZeros().toPlainString()))
                .toList();
    }

    private SettlementResponse now() {
        settlementService.evictSettlementCache(tripId);
        return settlementService.calculateSettlement(tripId, ming);
    }

    @Nested
    @DisplayName("calculateSettlement")
    class CalculateSettlement {

        @Test
        @DisplayName("an expense shared by three: the two who did not pay each owe the payer their share")
        void simple() {
            spent("300", "TWD", ming, ming, "100", mika, "100", daiki, "100");

            SettlementResponse settlement = now();

            assertThat(asked(settlement)).containsExactlyInAnyOrder(tuple(mika, ming, "100"), tuple(daiki, ming, "100"));
            assertThat(settlement.getTotalExpenses()).isEqualByComparingTo("300");
            assertThat(settlement.getBaseCurrency()).isEqualTo("TWD");
            assertThat(settlement.getExpenseCount()).isEqualTo(1);
            assertThat(settlement.getCurrencyBreakdown()).containsOnlyKeys("TWD");
            assertThat(settlement.getConversionWarnings()).isEmpty();
            assertThat(settlement.getUserBalances().get(ming)).isEqualByComparingTo("200");
            assertThat(settlement.getUserBalances().get(mika)).isEqualByComparingTo("-100");
            assertThat(settlement.getUserBalances().get(daiki)).isEqualByComparingTo("-100");
        }

        @Test
        @DisplayName("names and whether someone is a placeholder come with each payment")
        void names() {
            spent("300", "TWD", ming, ming, "100", mika, "100", daiki, "100");

            SettlementResponse settlement = now();

            SettlementResponse.SettlementItemResponse fromDaiki = settlement.getSettlements().stream()
                    .filter(item -> item.getFromUserId().equals(daiki)).findFirst().orElseThrow();
            assertThat(fromDaiki.getFromUserName()).isEqualTo("大輝");
            assertThat(fromDaiki.isFromIsGhost()).isTrue();
            assertThat(fromDaiki.getToUserName()).isEqualTo("小明");
            assertThat(fromDaiki.isToIsGhost()).isFalse();
        }

        @Test
        @DisplayName("debts are combined: what one owes and is owed cancel, and the fewest payments are asked for")
        void combined() {
            // 小明 paid 300 for all three; 美香 paid 300 for all three: 大輝 owes 200, each of the others is owed 100
            spent("300", "TWD", ming, ming, "100", mika, "100", daiki, "100");
            spent("300", "TWD", mika, ming, "100", mika, "100", daiki, "100");

            assertThat(asked(now())).containsExactlyInAnyOrder(tuple(daiki, ming, "100"), tuple(daiki, mika, "100"));
        }

        @Test
        @DisplayName("a payer who has no share of the expense is owed all of it")
        void payerWithoutShare() {
            spent("300", "TWD", ming, mika, "200", daiki, "100");

            assertThat(asked(now())).containsExactlyInAnyOrder(tuple(mika, ming, "200"), tuple(daiki, ming, "100"));
        }

        @Test
        @DisplayName("no expenses: nothing to pay, nobody has a balance")
        void nothing() {
            SettlementResponse settlement = now();

            assertThat(settlement.getSettlements()).isEmpty();
            assertThat(settlement.getUserBalances()).isEmpty();
            assertThat(settlement.getTotalExpenses()).isEqualByComparingTo("0");
            assertThat(settlement.getExpenseCount()).isZero();
        }

        @Test
        @DisplayName("a payment that was recorded is no longer owed; the rest still is")
        void lessPayments() {
            spent("300", "TWD", ming, ming, "100", mika, "100", daiki, "100");
            paid(mika, ming, "100");

            SettlementResponse settlement = now();

            assertThat(asked(settlement)).containsExactly(tuple(daiki, ming, "100"));
            assertThat(settlement.getUserBalances()).doesNotContainKey(mika);
            assertThat(settlement.getUserBalances().get(ming)).isEqualByComparingTo("100");
            // The total spent is what was spent, whatever was paid back
            assertThat(settlement.getTotalExpenses()).isEqualByComparingTo("300");
        }

        @Test
        @DisplayName("a payment between two people with nothing directly between them counts all the same")
        void paymentAcrossTheTable() {
            // 大輝 owes 小明 100 and 美香 100; the trip asked 大輝 to pay 小明 — say 200 went to 美香 instead:
            // 美香 now has 100 too much, which she owes 小明
            spent("300", "TWD", ming, ming, "100", mika, "100", daiki, "100");
            spent("300", "TWD", mika, ming, "100", mika, "100", daiki, "100");
            paid(daiki, mika, "200");

            assertThat(asked(now())).containsExactly(tuple(mika, ming, "100"));
        }

        @Test
        @DisplayName("everything paid: nothing is asked for, nobody has a balance")
        void allPaid() {
            spent("300", "TWD", ming, ming, "100", mika, "100", daiki, "100");
            paid(mika, ming, "100.00");
            paid(daiki, ming, "100");

            SettlementResponse settlement = now();

            assertThat(settlement.getSettlements()).isEmpty();
            assertThat(settlement.getUserBalances()).isEmpty();
            assertThat(settlement.getExpenseCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("an expense deleted after it was paid for: the money is owed back")
        void paidTooMuch() {
            spent("200", "TWD", ming, ming, "100", mika, "100");
            paid(mika, ming, "100");
            paid(mika, ming, "40");

            assertThat(asked(now())).containsExactly(tuple(ming, mika, "40"));
        }

        @Test
        @DisplayName("a share once marked as settled counts like any other: what was paid is in the payments")
        void oldMarkIsNotRead() {
            spent("200", "TWD", ming, ming, "100", mika, "100");
            splits.forEach(split -> split.setSettled(true));

            assertThat(asked(now())).containsExactly(tuple(mika, ming, "100"));
        }

        @Test
        @DisplayName("an expense in another currency counts at the rate fixed on it: nothing is looked up, nothing moves")
        void fixedRate() {
            Expense sushi = spent("9000", "JPY", ming, ming, "3000", mika, "3000", daiki, "3000");
            sushi.setExchangeRate(new BigDecimal("0.215000"));

            SettlementResponse settlement = now();

            assertThat(asked(settlement)).containsExactlyInAnyOrder(tuple(mika, ming, "645"), tuple(daiki, ming, "645"));
            assertThat(settlement.getTotalExpenses()).isEqualByComparingTo("1935");
            assertThat(settlement.getCurrencyBreakdown().get("JPY")).isEqualByComparingTo("9000");
            assertThat(settlement.getConversionWarnings()).isEmpty();
            verifyNoInteractions(exchangeRateService);
        }

        @Test
        @DisplayName("a foreign expense without a fixed rate is converted at today's")
        void todaysRate() {
            spent("100", "USD", ming, ming, "50", mika, "50");
            when(exchangeRateService.convert(any(BigDecimal.class), anyString(), anyString()))
                    .thenAnswer(asking -> ((BigDecimal) asking.getArgument(0)).multiply(new BigDecimal("32")));

            SettlementResponse settlement = now();

            assertThat(asked(settlement)).containsExactly(tuple(mika, ming, "1600"));
            assertThat(settlement.getTotalExpenses()).isEqualByComparingTo("3200");
            assertThat(settlement.getConversionWarnings()).isEmpty();
        }

        @Test
        @DisplayName("no rate to be had: the figures are used as they are, and the answer says so")
        void noRate() {
            spent("100", "USD", ming, ming, "50", mika, "50");
            when(exchangeRateService.convert(any(BigDecimal.class), anyString(), anyString()))
                    .thenThrow(new ExchangeRateException("down"));

            SettlementResponse settlement = now();

            assertThat(asked(settlement)).containsExactly(tuple(mika, ming, "50"));
            assertThat(settlement.getConversionWarnings()).hasSize(1);
        }

        @Test
        @DisplayName("a payment recorded before the trip changed currency is converted")
        void paymentInAnotherCurrency() {
            spent("320", "TWD", ming, ming, "160", mika, "160");
            paid(mika, ming, "5").setCurrency("USD");
            when(exchangeRateService.convert(new BigDecimal("5"), "USD", "TWD")).thenReturn(new BigDecimal("160.00"));

            assertThat(now().getSettlements()).isEmpty();
        }

        @Test
        @DisplayName("someone who may not see the trip is refused")
        void forbidden() {
            UUID stranger = UUID.randomUUID();

            assertThatThrownBy(() -> settlementService.calculateSettlement(tripId, stranger))
                    .isInstanceOf(ForbiddenException.class);
            verify(expenseRepository, never()).findByTripIdOrderByCreatedAtDesc(any());
        }

        @Test
        @DisplayName("a trip that is not there")
        void tripNotFound() {
            when(tripRepository.findById(tripId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> settlementService.calculateSettlement(tripId, ming))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("the answer is kept: asking again reads nothing")
        void kept() {
            spent("200", "TWD", ming, ming, "100", mika, "100");

            SettlementResponse first = settlementService.calculateSettlement(tripId, ming);
            SettlementResponse second = settlementService.calculateSettlement(tripId, ming);

            assertThat(second).isSameAs(first);
            verify(expenseRepository, times(1)).findByTripIdOrderByCreatedAtDesc(tripId);
        }

        @Test
        @DisplayName("a kept answer is not handed to someone who may not see the trip")
        void keptAnswerIsStillGuarded() {
            spent("200", "TWD", ming, ming, "100", mika, "100");
            settlementService.calculateSettlement(tripId, ming);
            UUID stranger = UUID.randomUUID();

            assertThatThrownBy(() -> settlementService.calculateSettlement(tripId, stranger))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @Nested
    @DisplayName("recordPayment")
    class RecordPayment {

        @BeforeEach
        void aDebt() {
            spent("300", "TWD", ming, ming, "100", mika, "100", daiki, "100");
        }

        @Test
        @DisplayName("the payment the trip asks for is recorded as it is: who, to whom, how much, in the trip's currency, by whom")
        void recorded() {
            boolean recorded = settlementService.recordPayment(tripId, mika, ming, new BigDecimal("100"), ming);

            assertThat(recorded).isTrue();
            ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
            verify(paymentRepository).save(saved.capture());
            assertThat(saved.getValue().getTripId()).isEqualTo(tripId);
            assertThat(saved.getValue().getPayerId()).isEqualTo(mika);
            assertThat(saved.getValue().getPayeeId()).isEqualTo(ming);
            assertThat(saved.getValue().getAmount()).isEqualByComparingTo("100");
            assertThat(saved.getValue().getCurrency()).isEqualTo("TWD");
            assertThat(saved.getValue().getRecordedBy()).isEqualTo(ming);
            assertThat(saved.getValue().getCreatedAt()).isNotNull();
            Announced.changed(events, tripId, TripArea.EXPENSES);
            // The trip is held while it is read and written
            verify(tripRepository).findByIdForUpdate(tripId);
        }

        @Test
        @DisplayName("afterwards the trip asks for one payment less, and exactly that one")
        void afterwards() {
            settlementService.calculateSettlement(tripId, ming);

            settlementService.recordPayment(tripId, mika, ming, new BigDecimal("100"), ming);

            // not the kept answer from before the payment
            assertThat(asked(settlementService.calculateSettlement(tripId, ming))).containsExactly(tuple(daiki, ming, "100"));
            verify(statisticsService).evictCaches(tripId);
        }

        @Test
        @DisplayName("the same amount written with other decimals is the same payment")
        void otherScale() {
            assertThat(settlementService.recordPayment(tripId, mika, ming, new BigDecimal("100.00"), ming)).isTrue();
        }

        @Test
        @DisplayName("the same payment asked for twice is recorded once")
        void twice() {
            assertThat(settlementService.recordPayment(tripId, mika, ming, new BigDecimal("100"), ming)).isTrue();
            assertThat(settlementService.recordPayment(tripId, mika, ming, new BigDecimal("100"), ming)).isFalse();

            verify(paymentRepository, times(1)).save(any(Payment.class));
        }

        @Test
        @DisplayName("another amount than the trip asks for now (an expense changed since the page was loaded) is not recorded")
        void otherAmount() {
            boolean recorded = settlementService.recordPayment(tripId, mika, ming, new BigDecimal("120"), ming);

            assertThat(recorded).isFalse();
            verify(paymentRepository, never()).save(any(Payment.class));
            Announced.nothing(events);
        }

        @Test
        @DisplayName("a payment between two people the trip does not ask to pay each other is not recorded")
        void otherPeople() {
            assertThat(settlementService.recordPayment(tripId, mika, daiki, new BigDecimal("100"), ming)).isFalse();
            assertThat(settlementService.recordPayment(tripId, ming, mika, new BigDecimal("100"), ming)).isFalse();

            verify(paymentRepository, never()).save(any(Payment.class));
        }

        @Test
        @DisplayName("no amount, nothing, less than nothing: not recorded")
        void noAmount() {
            assertThat(settlementService.recordPayment(tripId, mika, ming, null, ming)).isFalse();
            assertThat(settlementService.recordPayment(tripId, mika, ming, BigDecimal.ZERO, ming)).isFalse();
            assertThat(settlementService.recordPayment(tripId, mika, ming, new BigDecimal("-100"), ming)).isFalse();

            verify(paymentRepository, never()).save(any(Payment.class));
        }

        @Test
        @DisplayName("a payment worked out from several debts can be marked like any other")
        void passedOn() {
            // 大輝 owes 小明 100 here, and 小明 owes 美香 100 there: the trip asks 大輝 to pay 美香
            expenses.clear();
            splits.clear();
            spent("100", "TWD", ming, daiki, "100");
            spent("100", "TWD", mika, ming, "100");
            assertThat(asked(now())).containsExactly(tuple(daiki, mika, "100"));

            assertThat(settlementService.recordPayment(tripId, daiki, mika, new BigDecimal("100"), ming)).isTrue();

            assertThat(now().getSettlements()).isEmpty();
        }

        @Test
        @DisplayName("without the right to edit: refused before anything is read")
        void forbidden() {
            assertThatThrownBy(() -> settlementService.recordPayment(tripId, mika, ming, new BigDecimal("100"), mika))
                    .isInstanceOf(ForbiddenException.class);

            verify(tripRepository, never()).findByIdForUpdate(any());
            verify(paymentRepository, never()).save(any(Payment.class));
            Announced.nothing(events);
        }

        @Test
        @DisplayName("a trip that is not there")
        void tripNotFound() {
            when(tripRepository.findByIdForUpdate(tripId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> settlementService.recordPayment(tripId, mika, ming, new BigDecimal("100"), ming))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("removePayment")
    class RemovePayment {

        @Test
        @DisplayName("the record is deleted, and the money is owed again")
        void removed() {
            spent("200", "TWD", ming, ming, "100", mika, "100");
            Payment payment = paid(mika, ming, "100");
            when(paymentRepository.findByIdAndTripId(payment.getId(), tripId)).thenReturn(Optional.of(payment));
            assertThat(settlementService.calculateSettlement(tripId, ming).getSettlements()).isEmpty();

            boolean removed = settlementService.removePayment(tripId, payment.getId(), ming);
            payments.remove(payment);

            assertThat(removed).isTrue();
            verify(paymentRepository).delete(payment);
            Announced.changed(events, tripId, TripArea.EXPENSES);
            assertThat(asked(settlementService.calculateSettlement(tripId, ming))).containsExactly(tuple(mika, ming, "100"));
        }

        @Test
        @DisplayName("a record that is not there, or is another trip's: nothing happens")
        void notThere() {
            UUID gone = UUID.randomUUID();
            when(paymentRepository.findByIdAndTripId(gone, tripId)).thenReturn(Optional.empty());

            assertThat(settlementService.removePayment(tripId, gone, ming)).isFalse();

            verify(paymentRepository, never()).delete(any(Payment.class));
            Announced.nothing(events);
        }

        @Test
        @DisplayName("without the right to edit: refused")
        void forbidden() {
            assertThatThrownBy(() -> settlementService.removePayment(tripId, UUID.randomUUID(), mika))
                    .isInstanceOf(ForbiddenException.class);

            verify(paymentRepository, never()).findByIdAndTripId(any(), any());
        }
    }

    @Nested
    @DisplayName("getPayments")
    class GetPayments {

        @Test
        @DisplayName("every payment in the order the records come (the latest first), with names and placeholders marked")
        void listed() {
            Payment later = paid(daiki, ming, "50.5");
            later.setCreatedAt(Instant.parse("2026-04-12T03:00:00Z"));
            Payment earlier = paid(mika, ming, "100");
            earlier.setCreatedAt(Instant.parse("2026-04-11T03:00:00Z"));

            List<PaymentResponse> listed = settlementService.getPayments(tripId, ming);

            assertThat(listed).extracting(PaymentResponse::getId).containsExactly(later.getId(), earlier.getId());
            PaymentResponse first = listed.get(0);
            assertThat(first.getFromUserId()).isEqualTo(daiki);
            assertThat(first.getFromUserName()).isEqualTo("大輝");
            assertThat(first.isFromIsGhost()).isTrue();
            assertThat(first.getToUserName()).isEqualTo("小明");
            assertThat(first.isToIsGhost()).isFalse();
            assertThat(first.getAmount()).isEqualByComparingTo("50.5");
            assertThat(first.getCurrency()).isEqualTo("TWD");
            assertThat(first.getPaidAt()).isEqualTo(Instant.parse("2026-04-12T03:00:00Z"));
        }

        @Test
        @DisplayName("someone who is gone from the trip has the name for that")
        void unknownPerson() {
            UUID gone = UUID.randomUUID();
            paid(gone, ming, "10");

            assertThat(settlementService.getPayments(tripId, ming).get(0).getFromUserName())
                    .isEqualTo(com.wego.domain.TripConstants.UNKNOWN_USER_NAME);
        }

        @Test
        @DisplayName("nothing recorded - an empty list; someone who may not see the trip - refused")
        void emptyAndForbidden() {
            assertThat(settlementService.getPayments(tripId, ming)).isEmpty();
            assertThatThrownBy(() -> settlementService.getPayments(tripId, UUID.randomUUID()))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @Nested
    @DisplayName("evictExpenseCaches")
    class EvictExpenseCaches {

        @Test
        @DisplayName("what was kept is forgotten at once")
        void atOnce() {
            spent("200", "TWD", ming, ming, "100", mika, "100");
            settlementService.calculateSettlement(tripId, ming);

            settlementService.evictExpenseCaches(tripId);
            settlementService.calculateSettlement(tripId, ming);

            verify(expenseRepository, times(2)).findByTripIdOrderByCreatedAtDesc(tripId);
            verify(statisticsService).evictCaches(tripId);
        }

        @Test
        @DisplayName("inside a transaction it is forgotten again after the commit: an answer worked out in between does not stay")
        void againAfterCommit() {
            spent("200", "TWD", ming, ming, "100", mika, "100");
            TransactionSynchronizationManager.initSynchronization();

            settlementService.evictExpenseCaches(tripId);
            // someone else asks before the change is committed, and that answer is kept
            settlementService.calculateSettlement(tripId, ming);
            List<TransactionSynchronization> registered = TransactionSynchronizationManager.getSynchronizations();
            assertThat(registered).hasSize(1);
            registered.forEach(TransactionSynchronization::afterCommit);
            settlementService.calculateSettlement(tripId, ming);

            verify(expenseRepository, times(2)).findByTripIdOrderByCreatedAtDesc(tripId);
            verify(statisticsService, times(2)).evictCaches(tripId);
        }
    }
}
