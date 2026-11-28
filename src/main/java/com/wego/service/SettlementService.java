package com.wego.service;

import com.wego.domain.TripConstants;
import com.wego.domain.permission.PermissionChecker;
import com.wego.domain.settlement.DebtSimplifier;
import com.wego.domain.settlement.Settlement;
import com.wego.dto.response.SettlementResponse;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.TripRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service for calculating and managing settlements.
 *
 * @contract
 *   - Calculates balances from expenses and splits
 *   - Uses DebtSimplifier to minimize transactions
 *   - Manages settlement status of splits
 *   - Supports multi-currency conversion using ExchangeRateService
 *
 * @see DebtSimplifier
 * @see Settlement
 * @see ExchangeRateService
 */
@Slf4j
@Service
public class SettlementService {


    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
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
     * @param tripRepository Trip repository
     * @param participantResolver Participant resolver for User + GhostMember name lookup
     * @param permissionChecker Permission checker
     * @param debtSimplifier Debt simplifier algorithm
     * @param exchangeRateService Exchange rate service (optional, can be null)
     * @param statisticsService Statistics service for cache eviction
     * @param cacheManager Cache manager for settlement cache eviction
     * @param events Where a change of the trip is announced (TripChanged)
     */
    public SettlementService(
            ExpenseRepository expenseRepository,
            ExpenseSplitRepository expenseSplitRepository,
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
     *   - post: returns simplified settlement transactions
     *   - calledBy: ExpenseApiController#getSettlement
     *
     * @param tripId The trip ID
     * @param userId The ID of the user requesting
     * @return The settlement response with all transactions
     * @throws ForbiddenException if user has no view permission
     * @throws ResourceNotFoundException if trip not found
     */
    @Cacheable(value = "settlement", key = "#tripId")
    @Transactional(readOnly = true)
    public SettlementResponse calculateSettlement(UUID tripId, UUID userId) {
        log.debug("Calculating settlement for trip {} by user {}", tripId, userId);

        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("No permission to view this trip");
        }

        var trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));

        String baseCurrency = trip.getBaseCurrency();

        // Get all expenses and splits
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<ExpenseSplit> splits = expenseSplitRepository.findByTripId(tripId);

        // Calculate currency breakdown (original amounts by currency)
        Map<String, BigDecimal> currencyBreakdown = calculateCurrencyBreakdown(expenses);

        // Track currency conversion warnings
        Set<String> conversionWarnings = new HashSet<>();

        // Calculate balances with currency conversion
        // Positive balance = owed money (creditor)
        // Negative balance = owes money (debtor)
        Map<UUID, BigDecimal> balances = calculateBalances(expenses, splits, baseCurrency, conversionWarnings);

        // Get simplified settlements
        List<Settlement> settlements = debtSimplifier.simplify(balances);

        // Calculate total expenses (converted to base currency)
        BigDecimal totalExpenses = calculateTotalInBaseCurrency(expenses, baseCurrency, conversionWarnings);

        // Get participant info for settlements (resolves both User and GhostMember)
        Set<UUID> participantIds = settlements.stream()
                .flatMap(s -> java.util.stream.Stream.of(s.getFromUserId(), s.getToUserId()))
                .collect(Collectors.toSet());

        Map<UUID, ParticipantResolver.ParticipantInfo> participantMap =
                participantResolver.resolveAll(participantIds);

        // Build response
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

        log.debug("Calculated {} settlements for trip {} with {} currencies",
                settlements.size(), tripId, currencyBreakdown.size());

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
     * Calculates a single user's balance in a trip with proper multi-currency conversion.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: Returns positive if owed to user, negative if user owes, in base currency
     *   - calls: calculateBalances, convertToBaseCurrency
     *   - calledBy: ExpenseWebController#showExpenses
     *
     * @param tripId The trip ID
     * @param userId The user to calculate balance for
     * @return Balance in base currency (positive = owed to user, negative = user owes)
     */
    @Transactional(readOnly = true)
    public BigDecimal getUserBalance(UUID tripId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("No permission to view this trip");
        }

        var trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));

        String baseCurrency = trip.getBaseCurrency();
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<ExpenseSplit> splits = expenseSplitRepository.findByTripId(tripId);

        Set<String> conversionWarnings = new HashSet<>();
        Map<UUID, BigDecimal> balances = calculateBalances(expenses, splits, baseCurrency, conversionWarnings);

        return balances.getOrDefault(userId, BigDecimal.ZERO);
    }

    /**
     * Marks an expense split as settled.
     *
     * @contract
     *   - pre: splitId != null, userId != null
     *   - pre: user has edit permission on the trip
     *   - post: split is marked as settled with timestamp
     *   - calledBy: ExpenseApiController#markAsSettled
     *
     * @param splitId The split ID
     * @param userId The ID of the user marking as settled
     * @throws ResourceNotFoundException if split not found
     * @throws ForbiddenException if user has no permission
     */
    @Transactional
    public void markAsSettled(UUID splitId, UUID userId) {
        log.debug("Marking split {} as settled by user {}", splitId, userId);

        ExpenseSplit split = expenseSplitRepository.findById(splitId)
                .orElseThrow(() -> new ResourceNotFoundException("ExpenseSplit", splitId.toString()));

        Expense expense = expenseRepository.findById(split.getExpenseId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense", split.getExpenseId().toString()));

        if (!permissionChecker.canEdit(expense.getTripId(), userId)) {
            throw new ForbiddenException("No permission to mark settlement");
        }

        split.markAsSettled();
        expenseSplitRepository.save(split);
        evictExpenseCaches(expense.getTripId());

        log.info("Marked split {} as settled", splitId);
        events.publishEvent(new TripChanged(expense.getTripId(), TripArea.EXPENSES, userId));
    }

    /**
     * Marks an expense split as unsettled.
     *
     * @contract
     *   - pre: splitId != null, userId != null
     *   - pre: user has edit permission on the trip
     *   - post: split is marked as unsettled
     *   - calledBy: ExpenseApiController#markAsUnsettled
     *
     * @param splitId The split ID
     * @param userId The ID of the user marking as unsettled
     * @throws ResourceNotFoundException if split not found
     * @throws ForbiddenException if user has no permission
     */
    @Transactional
    public void markAsUnsettled(UUID splitId, UUID userId) {
        log.debug("Marking split {} as unsettled by user {}", splitId, userId);

        ExpenseSplit split = expenseSplitRepository.findById(splitId)
                .orElseThrow(() -> new ResourceNotFoundException("ExpenseSplit", splitId.toString()));

        Expense expense = expenseRepository.findById(split.getExpenseId())
                .orElseThrow(() -> new ResourceNotFoundException("Expense", split.getExpenseId().toString()));

        if (!permissionChecker.canEdit(expense.getTripId(), userId)) {
            throw new ForbiddenException("No permission to mark settlement");
        }

        split.markAsUnsettled();
        expenseSplitRepository.save(split);
        evictExpenseCaches(expense.getTripId());

        log.info("Marked split {} as unsettled", splitId);
        events.publishEvent(new TripChanged(expense.getTripId(), TripArea.EXPENSES, userId));
    }

    /**
     * Settles all unsettled splits between two users in a trip.
     * Used by the settlement page to settle a simplified transfer.
     *
     * @contract
     *   - pre: tripId, fromUserId, toUserId, currentUserId != null
     *   - pre: current user has edit permission on trip
     *   - post: all unsettled splits between both users (both directions) are marked settled
     *   - calledBy: ExpenseApiController#settleByUsers
     *
     * @param tripId The trip ID
     * @param fromUserId The debtor user ID (who owes)
     * @param toUserId The creditor user ID (who is owed)
     * @param currentUserId The user performing the action
     */
    @Transactional
    public void settleAllBetweenUsers(UUID tripId, UUID fromUserId, UUID toUserId, UUID currentUserId) {
        if (!permissionChecker.canEdit(tripId, currentUserId)) {
            throw new ForbiddenException("No permission to settle");
        }
        // Forward direction: toUser paid, fromUser owes
        List<ExpenseSplit> splits = expenseSplitRepository
                .findUnsettledByTripIdAndUsers(tripId, toUserId, fromUserId);
        splits.forEach(ExpenseSplit::markAsSettled);
        expenseSplitRepository.saveAll(splits);

        // Reverse direction: fromUser paid, toUser owes
        List<ExpenseSplit> reverseSplits = expenseSplitRepository
                .findUnsettledByTripIdAndUsers(tripId, fromUserId, toUserId);
        reverseSplits.forEach(ExpenseSplit::markAsSettled);
        expenseSplitRepository.saveAll(reverseSplits);

        evictExpenseCaches(tripId);
        log.info("Settled {} + {} reverse splits between users {} <-> {} in trip {}",
                splits.size(), reverseSplits.size(), fromUserId, toUserId, tripId);
        events.publishEvent(new TripChanged(tripId, TripArea.EXPENSES, currentUserId));
    }

    /**
     * Unsettles all settled splits between two users in a trip.
     *
     * @contract
     *   - pre: tripId, fromUserId, toUserId, currentUserId != null
     *   - pre: current user has edit permission on trip
     *   - post: all settled splits between both users (both directions) are marked unsettled
     *   - calledBy: ExpenseApiController#unsettleByUsers
     *
     * @param tripId The trip ID
     * @param fromUserId The debtor user ID
     * @param toUserId The creditor user ID
     * @param currentUserId The user performing the action
     */
    @Transactional
    public void unsettleAllBetweenUsers(UUID tripId, UUID fromUserId, UUID toUserId, UUID currentUserId) {
        if (!permissionChecker.canEdit(tripId, currentUserId)) {
            throw new ForbiddenException("No permission to unsettle");
        }
        // Forward direction: toUser paid, fromUser owes
        List<ExpenseSplit> splits = expenseSplitRepository
                .findSettledByTripIdAndUsers(tripId, toUserId, fromUserId);
        splits.forEach(ExpenseSplit::markAsUnsettled);
        expenseSplitRepository.saveAll(splits);

        // Reverse direction: fromUser paid, toUser owes
        List<ExpenseSplit> reverseSplits = expenseSplitRepository
                .findSettledByTripIdAndUsers(tripId, fromUserId, toUserId);
        reverseSplits.forEach(ExpenseSplit::markAsUnsettled);
        expenseSplitRepository.saveAll(reverseSplits);

        evictExpenseCaches(tripId);
        log.info("Unsettled {} + {} reverse splits between users {} <-> {} in trip {}",
                splits.size(), reverseSplits.size(), fromUserId, toUserId, tripId);
        events.publishEvent(new TripChanged(tripId, TripArea.EXPENSES, currentUserId));
    }

    /**
     * What has been marked as paid, between each two people of a trip.
     *
     * A payment is not a record of its own: marking one settles the shares the two people
     * have in each other's expenses. This reads those shares back, so the page can show
     * what was paid and offer to take it back.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: one item per two people with settled shares between them: who paid whom and
     *           how much, in the trip's currency; what each settled for the other is offset
     *   - post: two people whose settled shares offset exactly are not listed
     *   - post: largest first
     *   - calledBy: SettlementWebController
     *
     * @param tripId The trip ID
     * @param userId The ID of the user requesting
     * @return what was paid, largest first
     * @throws ForbiddenException if user has no view permission
     * @throws ResourceNotFoundException if trip not found
     */
    @Transactional(readOnly = true)
    public List<SettlementResponse.SettlementItemResponse> getPaidBetweenMembers(UUID tripId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("No permission to view this trip");
        }
        var trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));
        String baseCurrency = trip.getBaseCurrency();

        Map<UUID, Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .collect(Collectors.toMap(Expense::getId, expense -> expense, (first, second) -> first));

        // For each two people, in a fixed order: what the first paid the second, less what
        // the second paid the first
        Map<List<UUID>, BigDecimal> paid = new HashMap<>();
        Set<String> ignoredWarnings = new HashSet<>();
        for (ExpenseSplit split : expenseSplitRepository.findByTripId(tripId)) {
            Expense expense = expenses.get(split.getExpenseId());
            if (!split.isSettled() || expense == null || split.getUserId().equals(expense.getPaidBy())) {
                continue;
            }
            UUID from = split.getUserId();
            UUID to = expense.getPaidBy();
            BigDecimal amount = convertToBaseCurrency(split.getAmount(), expense.getCurrency(), baseCurrency, ignoredWarnings);
            boolean inOrder = from.compareTo(to) < 0;
            paid.merge(inOrder ? List.of(from, to) : List.of(to, from), inOrder ? amount : amount.negate(), BigDecimal::add);
        }
        paid.values().removeIf(amount -> amount.signum() == 0);

        Set<UUID> people = paid.keySet().stream().flatMap(List::stream).collect(Collectors.toSet());
        Map<UUID, ParticipantResolver.ParticipantInfo> infos = participantResolver.resolveAll(people);

        return paid.entrySet().stream()
                .map(entry -> {
                    boolean inOrder = entry.getValue().signum() > 0;
                    UUID from = entry.getKey().get(inOrder ? 0 : 1);
                    UUID to = entry.getKey().get(inOrder ? 1 : 0);
                    ParticipantResolver.ParticipantInfo fromInfo = infos.get(from);
                    ParticipantResolver.ParticipantInfo toInfo = infos.get(to);
                    return SettlementResponse.SettlementItemResponse.builder()
                            .fromUserId(from)
                            .fromUserName(fromInfo != null ? fromInfo.nickname() : TripConstants.UNKNOWN_USER_NAME)
                            .fromUserAvatarUrl(fromInfo != null ? fromInfo.avatarUrl() : null)
                            .fromIsGhost(fromInfo != null && fromInfo.isGhost())
                            .toUserId(to)
                            .toUserName(toInfo != null ? toInfo.nickname() : TripConstants.UNKNOWN_USER_NAME)
                            .toUserAvatarUrl(toInfo != null ? toInfo.avatarUrl() : null)
                            .toIsGhost(toInfo != null && toInfo.isGhost())
                            .amount(entry.getValue().abs())
                            .build();
                })
                .sorted(java.util.Comparator
                        .comparing(SettlementResponse.SettlementItemResponse::getAmount).reversed()
                        .thenComparing(item -> item.getFromUserId().toString())
                        .thenComparing(item -> item.getToUserId().toString()))
                .collect(Collectors.toList());
    }

    public void evictExpenseCaches(UUID tripId) {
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
        var cache = cacheManager.getCache("settlement");
        if (cache != null) {
            cache.evict(tripId);
        }
    }

    /**
     * Calculates net balances for all users involved in expenses.
     * Converts all amounts to base currency for consistent settlement calculation.
     *
     * Only unsettled non-payer splits contribute to balances. The payer's own split
     * is always skipped — a payer never owes themselves. This prevents phantom
     * positive balances after partial settlement.
     *
     * @param expenses List of expenses
     * @param splits List of expense splits
     * @param baseCurrency The base currency to convert to
     * @return Map of user ID to net balance (positive = creditor, negative = debtor)
     */
    private Map<UUID, BigDecimal> calculateBalances(List<Expense> expenses, List<ExpenseSplit> splits, String baseCurrency,
                                                     Set<String> conversionWarnings) {
        Map<UUID, BigDecimal> balances = new HashMap<>();

        // Group splits by expense for easy lookup
        Map<UUID, List<ExpenseSplit>> splitsByExpense = splits.stream()
                .collect(Collectors.groupingBy(ExpenseSplit::getExpenseId));

        for (Expense expense : expenses) {
            UUID payer = expense.getPaidBy();
            String expenseCurrency = expense.getCurrency();

            // Credit the payer only for unsettled non-payer splits.
            // The payer's own split is skipped entirely — you never owe yourself.
            // This prevents phantom balances after partial settlement.
            List<ExpenseSplit> expenseSplits = splitsByExpense.getOrDefault(expense.getId(), List.of());
            BigDecimal payerCredit = BigDecimal.ZERO;
            for (ExpenseSplit split : expenseSplits) {
                if (!split.isSettled() && !split.getUserId().equals(payer)) {
                    BigDecimal splitAmountInBaseCurrency = convertToBaseCurrency(
                            split.getAmount(), expenseCurrency, baseCurrency, conversionWarnings);
                    balances.merge(split.getUserId(), splitAmountInBaseCurrency.negate(), BigDecimal::add);
                    payerCredit = payerCredit.add(splitAmountInBaseCurrency);
                }
            }
            if (payerCredit.compareTo(BigDecimal.ZERO) > 0) {
                balances.merge(payer, payerCredit, BigDecimal::add);
            }
        }

        // Remove zero balances
        balances.entrySet().removeIf(entry ->
                entry.getValue().compareTo(BigDecimal.ZERO) == 0);

        return balances;
    }

    /**
     * Converts an amount from one currency to base currency.
     *
     * @contract
     *   - pre: amount != null, fromCurrency != null, baseCurrency != null
     *   - post: returns amount in base currency
     *   - calledBy: calculateBalances, calculateTotalInBaseCurrency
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
                .map(expense -> convertToBaseCurrency(expense.getAmount(), expense.getCurrency(), baseCurrency, conversionWarnings))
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
