package com.wego.service;

import com.wego.domain.TripConstants;
import com.wego.domain.permission.PermissionChecker;
import com.wego.domain.settlement.Balances;
import com.wego.domain.settlement.DebtSimplifier;
import com.wego.domain.settlement.Settlement;
import com.wego.dto.response.PaymentResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.entity.Trip;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.TripRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Who still owes whom in a trip, and the payments that were made.
 *
 * What a person owes is what the expenses left them owing (every share that is not the
 * payer's own) less the payments recorded between the people of the trip (Payment). The
 * balances are then turned into as few payments as possible (DebtSimplifier). Marking one
 * of those as paid records exactly that payment; taking it back deletes the record.
 *
 * @contract
 *   - invariant: an expense in another currency counts at the rate fixed when it was
 *                recorded (Expense#atFixedRate); only one without a fixed rate is converted
 *                at today's rate, and the answer then says so (conversionWarnings)
 *   - invariant: the settlement of a trip is kept for a short while (cache "settlement");
 *                whether the asker may see the trip is checked before the kept answer is
 *                handed out, never skipped because of it
 *   - invariant: ExpenseSplit.isSettled is not read here; it is a leftover of the time
 *                before payments were records (PaymentBackfill)
 *
 * @see Balances
 * @see DebtSimplifier
 * @see Payment
 */
@Slf4j
@Service
public class SettlementService {

    private static final String CACHE = "settlement";

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final PaymentRepository paymentRepository;
    private final TripRepository tripRepository;
    private final ParticipantResolver participantResolver;
    private final PermissionChecker permissionChecker;
    private final DebtSimplifier debtSimplifier;
    private final ExchangeRateService exchangeRateService;
    private final StatisticsService statisticsService;
    private final CacheManager cacheManager;
    private final ApplicationEventPublisher events;

    /**
     * Creates a SettlementService with all dependencies.
     *
     * @contract
     *   - pre: all repository and service dependencies are non-null
     *   - pre: exchangeRateService can be null (fallback to no conversion)
     *
     * @param expenseRepository Expense repository
     * @param expenseSplitRepository ExpenseSplit repository
     * @param paymentRepository Payment repository
     * @param tripRepository Trip repository
     * @param participantResolver Participant resolver for User + GhostMember name lookup
     * @param permissionChecker Permission checker
     * @param debtSimplifier Debt simplifier algorithm
     * @param exchangeRateService Exchange rate service (optional, can be null)
     * @param statisticsService Statistics service for cache eviction
     * @param cacheManager Cache manager for the settlement cache
     * @param events Where a change of the trip is announced (TripChanged)
     */
    public SettlementService(
            ExpenseRepository expenseRepository,
            ExpenseSplitRepository expenseSplitRepository,
            PaymentRepository paymentRepository,
            TripRepository tripRepository,
            ParticipantResolver participantResolver,
            PermissionChecker permissionChecker,
            DebtSimplifier debtSimplifier,
            @Nullable ExchangeRateService exchangeRateService,
            @Nullable StatisticsService statisticsService,
            CacheManager cacheManager,
            ApplicationEventPublisher events) {
        this.expenseRepository = expenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
        this.paymentRepository = paymentRepository;
        this.tripRepository = tripRepository;
        this.participantResolver = participantResolver;
        this.permissionChecker = permissionChecker;
        this.debtSimplifier = debtSimplifier;
        this.exchangeRateService = exchangeRateService;
        this.statisticsService = statisticsService;
        this.cacheManager = cacheManager;
        this.events = events;
    }

    /**
     * Calculates the settlement for a trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: the payments that would clear what is still owed, and each person's balance
     *           (userBalances): expenses' shares less the payments recorded
     *   - post: the permission is checked on every call, also when the answer was kept
     *   - calledBy: ExpenseApiController#getSettlement, SettlementWebController,
     *               ExpenseWebController, TripOverviewModel, GlobalExpenseService
     *
     * @param tripId The trip ID
     * @param userId The ID of the user requesting
     * @return The settlement response with all transactions
     * @throws ForbiddenException if user has no view permission
     * @throws ResourceNotFoundException if trip not found
     */
    @Transactional(readOnly = true)
    public SettlementResponse calculateSettlement(UUID tripId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("No permission to view this trip");
        }
        Cache cache = cacheManager.getCache(CACHE);
        SettlementResponse kept = cache != null ? cache.get(tripId, SettlementResponse.class) : null;
        if (kept != null) {
            return kept;
        }
        log.debug("Calculating settlement for trip {} by user {}", tripId, userId);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));
        SettlementResponse worked = workOut(trip);
        if (cache != null) {
            cache.put(tripId, worked);
        }
        return worked;
    }

    /**
     * Records a payment: the one the settlement asks for, exactly as it was on the page.
     *
     * @contract
     *   - pre: tripId, fromUserId, toUserId, userId != null
     *   - pre: user has edit permission on trip
     *   - post: true → a Payment of that amount is recorded, in the trip's currency
     *   - post: false → nothing is recorded: the settlement no longer asks for a payment of
     *           that amount between those two (someone marked it a moment ago, or an
     *           expense changed since the page was loaded)
     *   - post: two requests for the same payment at the same moment record it once (the
     *           trip is locked while the settlement is read and the payment written)
     *   - calls: TripRepository#findByIdForUpdate, PaymentRepository#save
     *   - calledBy: SettlementWebController#markPaid
     *
     * @param tripId The trip ID
     * @param fromUserId who pays
     * @param toUserId who is paid
     * @param amount how much, in the trip's currency
     * @param userId the member marking it
     * @return whether the payment was recorded
     * @throws ForbiddenException if user has no edit permission
     * @throws ResourceNotFoundException if trip not found
     */
    @Transactional
    public boolean recordPayment(UUID tripId, UUID fromUserId, UUID toUserId, BigDecimal amount, UUID userId) {
        if (!permissionChecker.canEdit(tripId, userId)) {
            throw new ForbiddenException("No permission to settle");
        }
        Trip trip = tripRepository.findByIdForUpdate(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));

        boolean asked = amount != null && amount.signum() > 0
                && workOut(trip).getSettlements().stream().anyMatch(item ->
                        item.getFromUserId().equals(fromUserId)
                                && item.getToUserId().equals(toUserId)
                                && item.getAmount().compareTo(amount) == 0);
        if (!asked) {
            log.info("Payment {} -> {} of {} is not what trip {} asks for now", fromUserId, toUserId, amount, tripId);
            return false;
        }

        Payment payment = paymentRepository.save(Payment.builder()
                .tripId(tripId)
                .payerId(fromUserId)
                .payeeId(toUserId)
                .amount(amount)
                .currency(trip.getBaseCurrency())
                .recordedBy(userId)
                .build());
        evictExpenseCaches(tripId);

        log.info("Recorded payment {} in trip {}: {} -> {} {}", payment.getId(), tripId, fromUserId, toUserId, amount);
        events.publishEvent(new TripChanged(tripId, TripArea.EXPENSES, userId));
        return true;
    }

    /**
     * Takes a payment back: its record is deleted, and the money is owed again.
     *
     * @contract
     *   - pre: tripId, paymentId, userId != null
     *   - pre: user has edit permission on trip
     *   - post: true → the payment is deleted
     *   - post: false → the trip has no such payment (it was taken back already)
     *   - calledBy: SettlementWebController#takeBack
     *
     * @param tripId The trip ID
     * @param paymentId the payment
     * @param userId the member taking it back
     * @return whether a payment was deleted
     * @throws ForbiddenException if user has no edit permission
     */
    @Transactional
    public boolean removePayment(UUID tripId, UUID paymentId, UUID userId) {
        if (!permissionChecker.canEdit(tripId, userId)) {
            throw new ForbiddenException("No permission to unsettle");
        }
        Optional<Payment> payment = paymentRepository.findByIdAndTripId(paymentId, tripId);
        if (payment.isEmpty()) {
            return false;
        }
        paymentRepository.delete(payment.get());
        evictExpenseCaches(tripId);

        log.info("Removed payment {} from trip {}", paymentId, tripId);
        events.publishEvent(new TripChanged(tripId, TripArea.EXPENSES, userId));
        return true;
    }

    /**
     * The payments recorded in a trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: every payment with the two people's names, the latest first
     *   - calledBy: SettlementWebController
     *
     * @param tripId The trip ID
     * @param userId The ID of the user requesting
     * @return the payments, the latest first
     * @throws ForbiddenException if user has no view permission
     */
    @Transactional(readOnly = true)
    public List<PaymentResponse> getPayments(UUID tripId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("No permission to view this trip");
        }
        List<Payment> payments = paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        Set<UUID> people = payments.stream()
                .flatMap(payment -> java.util.stream.Stream.of(payment.getPayerId(), payment.getPayeeId()))
                .collect(Collectors.toSet());
        Map<UUID, ParticipantResolver.ParticipantInfo> infos = participantResolver.resolveAll(people);

        return payments.stream()
                .map(payment -> {
                    ParticipantResolver.ParticipantInfo from = infos.get(payment.getPayerId());
                    ParticipantResolver.ParticipantInfo to = infos.get(payment.getPayeeId());
                    return PaymentResponse.builder()
                            .id(payment.getId())
                            .fromUserId(payment.getPayerId())
                            .fromUserName(from != null ? from.nickname() : TripConstants.UNKNOWN_USER_NAME)
                            .fromIsGhost(from != null && from.isGhost())
                            .toUserId(payment.getPayeeId())
                            .toUserName(to != null ? to.nickname() : TripConstants.UNKNOWN_USER_NAME)
                            .toIsGhost(to != null && to.isGhost())
                            .amount(payment.getAmount())
                            .currency(payment.getCurrency())
                            .paidAt(payment.getCreatedAt())
                            .build();
                })
                .toList();
    }

    /**
     * Forgets what was kept about a trip's money: the settlement and the statistics.
     *
     * @contract
     *   - post: forgotten now; inside a transaction, forgotten again when it has committed —
     *           an answer worked out by someone else in between, from what was there before
     *           the change, does not outlive it
     *   - calledBy: ExpenseService, this service's own writes
     *
     * @param tripId the trip
     */
    public void evictExpenseCaches(UUID tripId) {
        evictNow(tripId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictNow(tripId);
                }
            });
        }
    }

    private void evictNow(UUID tripId) {
        if (statisticsService != null) {
            statisticsService.evictCaches(tripId);
        }
        evictSettlementCache(tripId);
    }

    /**
     * Evicts settlement cache for a trip.
     * Called when expenses or settlements change.
     */
    public void evictSettlementCache(UUID tripId) {
        var cache = cacheManager.getCache(CACHE);
        if (cache != null) {
            cache.evict(tripId);
        }
    }

    /** The settlement of a trip as the records now are; nothing kept, nothing checked. */
    private SettlementResponse workOut(Trip trip) {
        UUID tripId = trip.getId();
        String baseCurrency = trip.getBaseCurrency();

        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<ExpenseSplit> splits = expenseSplitRepository.findByTripId(tripId);
        List<Payment> payments = paymentRepository.findByTripIdOrderByCreatedAtDesc(tripId);

        Map<String, BigDecimal> currencyBreakdown = calculateCurrencyBreakdown(expenses);
        Set<String> conversionWarnings = new HashSet<>();

        // Positive balance = owed money (creditor); negative = owes money (debtor)
        Map<UUID, BigDecimal> balances = Balances.of(
                owed(expenses, splits, baseCurrency, conversionWarnings),
                paid(payments, baseCurrency, conversionWarnings));
        List<Settlement> settlements = debtSimplifier.simplify(balances);
        BigDecimal totalExpenses = calculateTotalInBaseCurrency(expenses, baseCurrency, conversionWarnings);

        // Names for both real members and placeholders
        Set<UUID> participantIds = settlements.stream()
                .flatMap(s -> java.util.stream.Stream.of(s.getFromUserId(), s.getToUserId()))
                .collect(Collectors.toSet());
        Map<UUID, ParticipantResolver.ParticipantInfo> participantMap =
                participantResolver.resolveAll(participantIds);

        List<SettlementResponse.SettlementItemResponse> settlementItems = settlements.stream()
                .map(settlement -> {
                    ParticipantResolver.ParticipantInfo fromInfo = participantMap.get(settlement.getFromUserId());
                    ParticipantResolver.ParticipantInfo toInfo = participantMap.get(settlement.getToUserId());

                    return SettlementResponse.SettlementItemResponse.builder()
                            .fromUserId(settlement.getFromUserId())
                            .fromUserName(fromInfo != null ? fromInfo.nickname() : TripConstants.UNKNOWN_USER_NAME)
                            .fromUserAvatarUrl(fromInfo != null ? fromInfo.avatarUrl() : null)
                            .fromIsGhost(fromInfo != null && fromInfo.isGhost())
                            .toUserId(settlement.getToUserId())
                            .toUserName(toInfo != null ? toInfo.nickname() : TripConstants.UNKNOWN_USER_NAME)
                            .toUserAvatarUrl(toInfo != null ? toInfo.avatarUrl() : null)
                            .toIsGhost(toInfo != null && toInfo.isGhost())
                            .amount(settlement.getAmount())
                            .build();
                })
                .collect(Collectors.toList());

        log.debug("Calculated {} settlements for trip {} with {} currencies and {} payments",
                settlements.size(), tripId, currencyBreakdown.size(), payments.size());

        return SettlementResponse.builder()
                .settlements(settlementItems)
                .totalExpenses(totalExpenses)
                .baseCurrency(baseCurrency)
                .expenseCount(expenses.size())
                .currencyBreakdown(currencyBreakdown)
                .conversionWarnings(new ArrayList<>(conversionWarnings))
                .userBalances(balances)
                .build();
    }

    /**
     * What the expenses left people owing: every share that is not the payer's own, in the
     * trip's currency. Whether a share was once marked as settled does not matter — what
     * was paid is in the payments.
     */
    private List<Balances.Between> owed(List<Expense> expenses, List<ExpenseSplit> splits, String baseCurrency,
                                        Set<String> conversionWarnings) {
        Map<UUID, Expense> byId = expenses.stream()
                .collect(Collectors.toMap(Expense::getId, expense -> expense, (first, second) -> first));
        List<Balances.Between> owed = new ArrayList<>();
        for (ExpenseSplit split : splits) {
            Expense expense = byId.get(split.getExpenseId());
            if (expense == null || split.getUserId().equals(expense.getPaidBy())) {
                continue;
            }
            owed.add(new Balances.Between(split.getUserId(), expense.getPaidBy(),
                    inBaseCurrency(split.getAmount(), expense, baseCurrency, conversionWarnings)));
        }
        return owed;
    }

    /** The payments, in the trip's currency (one recorded before the trip changed currency is converted). */
    private List<Balances.Between> paid(List<Payment> payments, String baseCurrency, Set<String> conversionWarnings) {
        return payments.stream()
                .map(payment -> new Balances.Between(payment.getPayerId(), payment.getPayeeId(),
                        convertToBaseCurrency(payment.getAmount(), payment.getCurrency(), baseCurrency, conversionWarnings)))
                .toList();
    }

    /**
     * A part of an expense in the trip's currency: at the rate fixed on the expense, or,
     * when it has none, at today's.
     */
    private BigDecimal inBaseCurrency(BigDecimal part, Expense expense, String baseCurrency,
                                      Set<String> conversionWarnings) {
        String currency = expense.getCurrency();
        if (currency == null || currency.equals(baseCurrency)) {
            return part;
        }
        BigDecimal fixed = expense.atFixedRate(part);
        return fixed != null ? fixed : convertToBaseCurrency(part, currency, baseCurrency, conversionWarnings);
    }

    /**
     * Converts an amount from one currency to base currency.
     *
     * @contract
     *   - pre: amount != null, fromCurrency != null, baseCurrency != null
     *   - post: returns amount in base currency
     *   - calledBy: inBaseCurrency, paid
     *
     * @param amount The amount to convert
     * @param fromCurrency The source currency
     * @param baseCurrency The target base currency
     * @return Amount in base currency
     */
    private BigDecimal convertToBaseCurrency(BigDecimal amount, String fromCurrency, String baseCurrency,
                                               Set<String> conversionWarnings) {
        if (fromCurrency == null || fromCurrency.equals(baseCurrency)) {
            return amount;
        }

        if (exchangeRateService == null) {
            log.warn("ExchangeRateService not available, using original amount for {} -> {}", fromCurrency, baseCurrency);
            conversionWarnings.add(String.format("%s → %s 匯率服務不可用，使用原始金額", fromCurrency, baseCurrency));
            return amount;
        }

        try {
            return exchangeRateService.convert(amount, fromCurrency, baseCurrency);
        } catch (Exception e) {
            log.error("Failed to convert {} {} to {}: {}", amount, fromCurrency, baseCurrency, e.getMessage());
            conversionWarnings.add(String.format("%s → %s 匯率取得失敗，使用原始金額", fromCurrency, baseCurrency));
            return amount;
        }
    }

    /**
     * Calculates the total expenses converted to base currency.
     *
     * @param expenses List of expenses
     * @param baseCurrency The base currency to convert to
     * @return Total amount in base currency
     */
    private BigDecimal calculateTotalInBaseCurrency(List<Expense> expenses, String baseCurrency,
                                                     Set<String> conversionWarnings) {
        return expenses.stream()
                .map(expense -> inBaseCurrency(expense.getAmount(), expense, baseCurrency, conversionWarnings))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Calculates the breakdown of expenses by original currency.
     *
     * @param expenses List of expenses
     * @return Map of currency code to total amount in that currency
     */
    private Map<String, BigDecimal> calculateCurrencyBreakdown(List<Expense> expenses) {
        return expenses.stream()
                .collect(Collectors.groupingBy(
                        expense -> expense.getCurrency() != null ? expense.getCurrency() : "TWD",
                        Collectors.reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add)
                ));
    }

}
