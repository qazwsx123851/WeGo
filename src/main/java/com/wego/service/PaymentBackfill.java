package com.wego.service;

import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.entity.Trip;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.TripRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Brings what was recorded before there were payment records into the shape the settlement
 * now reads. Runs when the application starts; what is already in shape is left alone, so
 * it can run any number of times.
 *
 * Two things:
 * 1. An expense in another currency than its trip's, without a rate, gets today's rate
 *    fixed on it (from now on a new expense gets its rate when it is recorded).
 * 2. Shares marked as settled become payments: for each two people of a trip, what the one
 *    had settled for the other less the other way round, as one payment; the marks are then
 *    cleared. Who owes whom is the same before and after.
 *
 * @contract
 *   - invariant: a trip is converted as a whole or not at all (one transaction per trip)
 *   - invariant: a trip whose settled shares cannot be put in the trip's currency now (an
 *                expense without a rate, and none to be had) is left for the next start
 *   - invariant: a failure never stops the application from starting; it is logged
 *   - invariant: off with wego.payments.backfill=false
 *   - calls: ExchangeRateService#rateToFix
 */
@Slf4j
@Component
public class PaymentBackfill implements ApplicationRunner {

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final PaymentRepository paymentRepository;
    private final TripRepository tripRepository;
    private final ExchangeRateService exchangeRateService;
    private final CacheManager cacheManager;
    private final TransactionTemplate inTransaction;
    private final boolean enabled;

    /**
     * @contract
     *   - pre: everything but exchangeRateService is non-null
     *
     * @param exchangeRateService may be null: no rates are fixed then
     * @param enabled wego.payments.backfill, on unless set to false
     */
    public PaymentBackfill(ExpenseRepository expenseRepository,
                           ExpenseSplitRepository expenseSplitRepository,
                           PaymentRepository paymentRepository,
                           TripRepository tripRepository,
                           @Nullable ExchangeRateService exchangeRateService,
                           CacheManager cacheManager,
                           PlatformTransactionManager transactionManager,
                           @Value("${wego.payments.backfill:true}") boolean enabled) {
        this.expenseRepository = expenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
        this.paymentRepository = paymentRepository;
        this.tripRepository = tripRepository;
        this.exchangeRateService = exchangeRateService;
        this.cacheManager = cacheManager;
        this.inTransaction = new TransactionTemplate(transactionManager);
        this.enabled = enabled;
    }

    /**
     * What a run did.
     *
     * @param ratesFixed expenses that got a rate
     * @param tripsConverted trips whose settled shares became payments
     * @param paymentsMade the payments made from them
     * @param tripsLeft trips that could not be converted now
     */
    public record Result(int ratesFixed, int tripsConverted, int paymentsMade, int tripsLeft) {}

    /**
     * @contract
     *   - post: never throws
     */
    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        try {
            Result result = backfill();
            if (result.ratesFixed() + result.tripsConverted() + result.tripsLeft() > 0) {
                log.info("Payment backfill: {} rates fixed, {} trips converted into {} payments, {} trips left for later",
                        result.ratesFixed(), result.tripsConverted(), result.paymentsMade(), result.tripsLeft());
            }
        } catch (RuntimeException e) {
            log.error("Payment backfill failed; it runs again at the next start", e);
        }
    }

    /**
     * Fixes rates, then turns settled shares into payments.
     *
     * @contract
     *   - post: running it again changes nothing more (unless a rate has become available)
     *
     * @return what was done
     */
    public Result backfill() {
        int rates = fixRates();
        int converted = 0;
        int made = 0;
        int left = 0;
        for (UUID tripId : expenseSplitRepository.findTripIdsWithSettledSplits()) {
            try {
                Integer payments = inTransaction.execute(status -> convert(tripId));
                if (payments == null) {
                    left++;
                } else {
                    converted++;
                    made += payments;
                }
            } catch (RuntimeException e) {
                left++;
                log.error("Payment backfill: trip {} could not be converted", tripId, e);
            }
            evict(tripId);
        }
        return new Result(rates, converted, made, left);
    }

    /** Today's rate on every foreign expense that has none. */
    private int fixRates() {
        if (exchangeRateService == null) {
            return 0;
        }
        Integer fixed = inTransaction.execute(status -> {
            List<Expense> without = expenseRepository.findForeignWithoutRate();
            Map<UUID, String> baseOf = tripRepository.findAllById(
                            without.stream().map(Expense::getTripId).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(Trip::getId, Trip::getBaseCurrency));
            int count = 0;
            for (Expense expense : without) {
                BigDecimal rate = exchangeRateService.rateToFix(expense.getCurrency(), baseOf.get(expense.getTripId()));
                if (rate != null) {
                    expense.setExchangeRate(rate);
                    expenseRepository.save(expense);
                    count++;
                }
            }
            return count;
        });
        return fixed != null ? fixed : 0;
    }

    /**
     * One trip's settled shares into payments.
     *
     * @return how many payments were made; null when the trip has to wait (a settled share
     *         of an expense that has no rate)
     */
    private Integer convert(UUID tripId) {
        Trip trip = tripRepository.findById(tripId).orElse(null);
        if (trip == null) {
            return 0;
        }
        String baseCurrency = trip.getBaseCurrency();
        Map<UUID, Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .collect(Collectors.toMap(Expense::getId, expense -> expense, (first, second) -> first));
        List<ExpenseSplit> settled = expenseSplitRepository.findByTripId(tripId).stream()
                .filter(ExpenseSplit::isSettled)
                .toList();

        // For each two people, in a fixed order: what the first settled for the second, less
        // what the second settled for the first
        Map<List<UUID>, BigDecimal> between = new HashMap<>();
        Map<List<UUID>, Instant> when = new HashMap<>();
        for (ExpenseSplit split : settled) {
            Expense expense = expenses.get(split.getExpenseId());
            if (expense == null || split.getUserId().equals(expense.getPaidBy())) {
                continue;
            }
            BigDecimal amount = split.getAmount();
            if (expense.getCurrency() != null && !expense.getCurrency().equals(baseCurrency)) {
                amount = expense.atFixedRate(amount);
                if (amount == null) {
                    log.warn("Payment backfill: trip {} waits for a rate {} -> {}", tripId, expense.getCurrency(), baseCurrency);
                    return null;
                }
            }
            UUID from = split.getUserId();
            UUID to = expense.getPaidBy();
            boolean inOrder = from.compareTo(to) < 0;
            List<UUID> pair = inOrder ? List.of(from, to) : List.of(to, from);
            between.merge(pair, inOrder ? amount : amount.negate(), BigDecimal::add);
            if (split.getSettledAt() != null) {
                when.merge(pair, split.getSettledAt(), (one, other) -> one.isAfter(other) ? one : other);
            }
        }

        List<Payment> payments = new ArrayList<>();
        between.forEach((pair, amount) -> {
            if (amount.signum() == 0) {
                return;
            }
            boolean inOrder = amount.signum() > 0;
            payments.add(Payment.builder()
                    .tripId(tripId)
                    .payerId(pair.get(inOrder ? 0 : 1))
                    .payeeId(pair.get(inOrder ? 1 : 0))
                    .amount(amount.abs())
                    .currency(baseCurrency)
                    .recordedBy(null)
                    .createdAt(when.getOrDefault(pair, Instant.now()))
                    .build());
        });
        paymentRepository.saveAll(payments);
        settled.forEach(ExpenseSplit::markAsUnsettled);
        expenseSplitRepository.saveAll(settled);
        return payments.size();
    }

    private void evict(UUID tripId) {
        for (String name : List.of("settlement", "statistics-category", "statistics-trend", "statistics-members")) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.evict(tripId);
            }
        }
    }
}
