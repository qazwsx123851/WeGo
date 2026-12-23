package com.wego.service;

import com.wego.domain.expense.SplitCalculator;
import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.request.CreateExpenseRequest;
import com.wego.dto.request.UpdateExpenseRequest;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.ExpenseSplitResponse;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.GhostMember;
import com.wego.entity.SplitType;
import com.wego.entity.TripMember;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.ValidationException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import com.wego.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service for managing expenses.
 *
 * @contract
 *   - All methods validate permissions before executing
 *   - Creates expense splits based on split type
 *   - Maintains referential integrity
 *
 * @see Expense
 * @see ExpenseSplit
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;
    private final GhostMemberRepository ghostMemberRepository;
    private final ParticipantResolver participantResolver;
    private final PermissionChecker permissionChecker;
    private final SettlementService settlementService;
    private final ApplicationEventPublisher events;
    /** May be absent in a test of this class alone; an expense then has no rate fixed. */
    private final ExchangeRateService exchangeRateService;

    /**
     * Creates a new expense for a trip.
     *
     * @contract
     *   - pre: tripId != null, request != null, userId != null
     *   - pre: user has edit permission on trip
     *   - pre: the shares can be divided as asked (SplitCalculator#split)
     *   - post: Expense and ExpenseSplits are persisted
     *   - post: an expense in another currency than the trip's has today's rate fixed on it
     *           (exchangeRate), so what it comes to in the trip's currency does not move
     *           afterwards; when no rate can be had now it stays without one
     *
     * @param tripId The trip ID
     * @param request The expense creation request
     * @param userId The ID of the user creating the expense
     * @return The created expense response
     * @throws ForbiddenException if user has no edit permission
     * @throws ResourceNotFoundException if trip not found
     * @throws ValidationException if the payer or someone sharing is not on the trip, or the
     *         shares cannot be divided as asked
     */
    @Transactional
    public ExpenseResponse createExpense(UUID tripId, CreateExpenseRequest request, UUID userId) {
        log.debug("Creating expense for trip {} by user {}", tripId, userId);

        // Check permission
        if (!permissionChecker.canEdit(tripId, userId)) {
            throw new ForbiddenException("No permission to edit this trip");
        }

        // Verify trip exists
        var trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", tripId.toString()));

        // Validate paidBy is a trip member or active ghost member (computed once, reused in split validation)
        Set<UUID> validParticipantIds = getAllValidParticipantIds(tripId);
        if (!validParticipantIds.contains(request.getPaidBy())) {
            throw new ValidationException("INVALID_PAYER", "付款人不是行程成員");
        }

        // Create expense entity
        String currency = request.getCurrency() != null ? request.getCurrency() : trip.getBaseCurrency();
        Expense expense = Expense.builder()
                .tripId(tripId)
                .description(request.getDescription())
                .amount(request.getAmount())
                .currency(currency)
                .exchangeRate(rateToFix(currency, trip.getBaseCurrency()))
                .paidBy(request.getPaidBy())
                .splitType(request.getSplitType())
                .category(request.getCategory())
                .expenseDate(request.getExpenseDate())
                .activityId(request.getActivityId())
                .note(request.getNote())
                .createdBy(userId)
                .build();

        // Worked out before anything is saved: shares that cannot be divided refuse the expense
        List<SplitCalculator.Share> shares = sharesOf(expense, request.getSplits(), validParticipantIds);

        expense = expenseRepository.save(expense);
        List<ExpenseSplit> splits = rows(expense.getId(), shares);
        expenseSplitRepository.saveAll(splits);

        log.info("Created expense {} for trip {}", expense.getId(), tripId);
        events.publishEvent(new TripChanged(tripId, TripArea.EXPENSES, userId));

        settlementService.evictExpenseCaches(tripId);

        return buildExpenseResponse(expense);
    }

    /**
     * Gets all expenses for a trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: returns list of expenses with splits
     *
     * @param tripId The trip ID
     * @param userId The ID of the user requesting
     * @return List of expense responses
     * @throws ForbiddenException if user has no view permission
     */
    @Transactional(readOnly = true)
    public List<ExpenseResponse> getExpensesByTrip(UUID tripId, UUID userId) {
        log.debug("Getting expenses for trip {} by user {}", tripId, userId);

        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("No permission to view this trip");
        }

        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);

        return buildExpenseResponsesBatch(expenses, tripId);
    }

    /**
     * Gets a single expense by ID with permission check.
     *
     * @contract
     *   - pre: expenseId != null, userId != null
     *   - pre: user has view permission on the expense's trip
     *   - post: Returns expense response
     *
     * @param expenseId The expense ID
     * @param userId The ID of the requesting user
     * @return The expense response
     * @throws ResourceNotFoundException if expense not found
     * @throws ForbiddenException if user has no view permission
     */
    @Transactional(readOnly = true)
    public ExpenseResponse getExpense(UUID expenseId, UUID userId) {
        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense", expenseId.toString()));

        if (!permissionChecker.canView(expense.getTripId(), userId)) {
            throw new ForbiddenException("No permission to view this expense");
        }

        return buildExpenseResponse(expense);
    }

    /**
     * Updates an expense.
     *
     * @contract
     *   - pre: expenseId != null, request != null, userId != null
     *   - pre: user has edit permission on the expense's trip
     *   - post: Expense is updated with non-null fields from request
     *   - post: the shares are worked out again (and are then all unpaid) when the way of
     *           sharing changes, when a new amount is given, or when the request names the
     *           shares; otherwise they stay as they are
     *   - post: an equally shared expense is shared among the people the request names,
     *           or, when it names none, among the people who share it now
     *
     * @param expenseId The expense ID
     * @param request The update request
     * @param userId The ID of the user updating
     * @return The updated expense response
     * @throws ResourceNotFoundException if expense not found
     * @throws ForbiddenException if user has no edit permission
     */
    @Transactional
    public ExpenseResponse updateExpense(UUID expenseId, UpdateExpenseRequest request, UUID userId) {
        log.debug("Updating expense {} by user {}", expenseId, userId);

        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense", expenseId.toString()));

        if (!permissionChecker.canEdit(expense.getTripId(), userId)) {
            throw new ForbiddenException("No permission to edit this expense");
        }

        // Update non-null fields
        if (request.getDescription() != null) {
            expense.setDescription(request.getDescription());
        }
        if (request.getAmount() != null) {
            expense.setAmount(request.getAmount());
        }
        if (request.getCurrency() != null && !request.getCurrency().equals(expense.getCurrency())) {
            // Another currency: another rate, today's (none when it is now the trip's own)
            expense.setCurrency(request.getCurrency());
            String baseCurrency = tripRepository.findById(expense.getTripId())
                    .map(trip -> trip.getBaseCurrency()).orElse(null);
            expense.setExchangeRate(rateToFix(request.getCurrency(), baseCurrency));
        }
        if (request.getPaidBy() != null) {
            // Validate paidBy is a trip member or active ghost member (CRITICAL: prevent cross-trip ghost injection)
            Set<UUID> validParticipantIds = getAllValidParticipantIds(expense.getTripId());
            if (!validParticipantIds.contains(request.getPaidBy())) {
                throw new ValidationException("INVALID_PAYER", "付款人不是行程成員");
            }
            expense.setPaidBy(request.getPaidBy());
        }
        if (request.getCategory() != null) {
            expense.setCategory(request.getCategory());
        }
        if (request.getExpenseDate() != null) {
            expense.setExpenseDate(request.getExpenseDate());
        }
        if (request.getActivityId() != null) {
            expense.setActivityId(request.getActivityId());
        }
        if (request.getNote() != null) {
            expense.setNote(request.getNote());
        }

        expense.setUpdatedAt(Instant.now());

        Optional<List<CreateExpenseRequest.SplitRequest>> asked = sharesToReplaceWith(expense, request);
        if (asked.isPresent()) {
            replaceSplits(expense, asked.get());
        } else if (request.getAmount() != null) {
            rescaleSplits(expense);
        }

        expense = expenseRepository.save(expense);

        log.info("Updated expense {}", expenseId);
        events.publishEvent(new TripChanged(expense.getTripId(), TripArea.EXPENSES, userId));

        settlementService.evictExpenseCaches(expense.getTripId());

        return buildExpenseResponse(expense);
    }

    /** The rate to fix on an expense in `currency`, or null (the trip's own currency, or none to be had). */
    private BigDecimal rateToFix(String currency, String baseCurrency) {
        return exchangeRateService != null ? exchangeRateService.rateToFix(currency, baseCurrency) : null;
    }

    private static boolean hasSplits(UpdateExpenseRequest request) {
        return request.getSplits() != null && !request.getSplits().isEmpty();
    }

    /**
     * Deletes an expense.
     *
     * @contract
     *   - pre: expenseId != null, userId != null
     *   - pre: user is the creator of the expense OR trip owner
     *   - post: Expense and all splits are deleted
     *
     * @param expenseId The expense ID
     * @param userId The ID of the user deleting
     * @throws ResourceNotFoundException if expense not found
     * @throws ForbiddenException if user cannot delete this expense
     */
    @Transactional
    public void deleteExpense(UUID expenseId, UUID userId) {
        log.debug("Deleting expense {} by user {}", expenseId, userId);

        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense", expenseId.toString()));

        // Check if user can delete: must be creator or trip owner
        boolean isCreator = expense.getCreatedBy().equals(userId);
        boolean canDeleteAsOwner = permissionChecker.canDelete(expense.getTripId(), userId);

        if (!isCreator && !canDeleteAsOwner) {
            if (!permissionChecker.canEdit(expense.getTripId(), userId)) {
                throw new ForbiddenException("No permission to delete this expense");
            }
            throw new ForbiddenException("Only the creator or trip owner can delete this expense");
        }

        UUID tripId = expense.getTripId();

        // Delete splits first (referential integrity)
        expenseSplitRepository.deleteByExpenseId(expenseId);
        expenseRepository.delete(expense);

        settlementService.evictExpenseCaches(tripId);

        log.info("Deleted expense {}", expenseId);
        events.publishEvent(new TripChanged(tripId, TripArea.EXPENSES, userId));
    }

    /**
     * Which shares an update replaces the expense's shares with.
     *
     * @contract
     *   - pre: expense still has the way of sharing it had before the update
     *   - post: empty when the request does not say how to share
     *   - post: another way of sharing: the shares the request names
     *   - post: shared equally and people are named: those people
     *   - post: shared any other way: the shares the request names, when it names any
     *           (with or without a new amount; they are checked against the amount)
     *   - post: shared equally and the amount changed while nobody is named: the people
     *           who share it now
     *   - post: expense has the way of sharing the request asks for
     */
    private Optional<List<CreateExpenseRequest.SplitRequest>> sharesToReplaceWith(Expense expense, UpdateExpenseRequest request) {
        if (request.getSplitType() != null && request.getSplitType() != expense.getSplitType()) {
            expense.setSplitType(request.getSplitType());
            return Optional.of(request.getSplits() != null ? request.getSplits() : List.of());
        }
        if (expense.getSplitType() != SplitType.EQUAL || hasSplits(request)) {
            return Optional.ofNullable(request.getSplits());
        }
        if (request.getAmount() == null) {
            return Optional.empty();
        }
        return Optional.of(expenseSplitRepository.findByExpenseId(expense.getId()).stream()
                .map(split -> CreateExpenseRequest.SplitRequest.builder().userId(split.getUserId()).build())
                .toList());
    }

    /**
     * @contract
     *   - pre: the expense's amount changed and nobody said how to share the new amount
     *   - post: the people who shared it keep their proportions and add up to the amount
     *           (SplitCalculator#rescale); an expense nobody shared stays that way, and
     *           shares that already add up to the amount are not touched
     */
    private void rescaleSplits(Expense expense) {
        List<SplitCalculator.Share> current = expenseSplitRepository.findByExpenseId(expense.getId()).stream()
                .map(split -> new SplitCalculator.Share(split.getUserId(), split.getAmount()))
                .toList();
        BigDecimal shared = current.stream().map(SplitCalculator.Share::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (current.isEmpty() || shared.compareTo(expense.getAmount()) == 0) {
            return;
        }
        List<SplitCalculator.Share> rescaled = SplitCalculator.rescale(expense.getAmount(), current);
        expenseSplitRepository.deleteByExpenseId(expense.getId());
        expenseSplitRepository.saveAll(rows(expense.getId(), rescaled));
    }

    /**
     * @contract
     *   - post: the expense's shares are the ones asked for; the ones it had are gone
     *   - throws: ValidationException as {@link #sharesOf}; nothing is changed then
     */
    private void replaceSplits(Expense expense, List<CreateExpenseRequest.SplitRequest> asked) {
        List<SplitCalculator.Share> shares = sharesOf(expense, asked, getAllValidParticipantIds(expense.getTripId()));
        expenseSplitRepository.deleteByExpenseId(expense.getId());
        expenseSplitRepository.saveAll(rows(expense.getId(), shares));
    }

    /**
     * What each person owes of an expense.
     *
     * @contract
     *   - pre: expense carries the trip, the amount, the way of sharing and the payer; it
     *          need not be saved yet
     *   - post: the shares add up to the expense's amount (SplitCalculator)
     *   - post: shared equally with nobody named: everyone on the trip, placeholders
     *           included; a trip with nobody yet: the payer alone
     *   - throws: ValidationException when someone named is not on the trip, or the
     *             shares cannot be divided as asked (SplitCalculator#split)
     */
    private List<SplitCalculator.Share> sharesOf(Expense expense, List<CreateExpenseRequest.SplitRequest> asked,
                                                 Set<UUID> validParticipantIds) {
        List<CreateExpenseRequest.SplitRequest> named = asked != null ? asked : List.of();
        validateSplitUserIds(named, validParticipantIds);

        List<SplitCalculator.Part> parts = named.stream()
                .map(split -> new SplitCalculator.Part(split.getUserId(), split.getAmount(), split.getPercentage(), split.getShares()))
                .toList();
        if (parts.isEmpty() && expense.getSplitType() == SplitType.EQUAL) {
            parts = everyoneOrThePayer(expense);
        }
        return SplitCalculator.split(expense.getSplitType(), expense.getAmount(), parts);
    }

    private static List<ExpenseSplit> rows(UUID expenseId, List<SplitCalculator.Share> shares) {
        return shares.stream()
                .map(share -> ExpenseSplit.builder()
                        .expenseId(expenseId)
                        .userId(share.personId())
                        .amount(share.amount())
                        .build())
                .toList();
    }

    /** Everyone on the trip, members first and then the placeholders; the payer alone when there is nobody. */
    private List<SplitCalculator.Part> everyoneOrThePayer(Expense expense) {
        UUID tripId = expense.getTripId();
        List<UUID> everyone = new ArrayList<>();
        tripMemberRepository.findByTripId(tripId).forEach(member -> everyone.add(member.getUserId()));
        ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId).forEach(ghost -> everyone.add(ghost.getId()));
        if (everyone.isEmpty()) {
            everyone.add(expense.getPaidBy());
        }
        return everyone.stream().map(SplitCalculator.Part::of).toList();
    }

    /**
     * @contract
     *   - throws: ValidationException INVALID_SPLIT_USER when someone named is neither a
     *             member of the trip nor one of its placeholders
     */
    private void validateSplitUserIds(List<CreateExpenseRequest.SplitRequest> splitRequests, Set<UUID> validIds) {
        for (CreateExpenseRequest.SplitRequest split : splitRequests) {
            if (split.getUserId() != null && !validIds.contains(split.getUserId())) {
                throw new ValidationException("INVALID_SPLIT_USER",
                        "分帳用戶不是行程成員: " + split.getUserId());
            }
        }
    }

    /**
     * Gets all valid participant IDs for a trip (real members + active ghost members).
     * Used for payer and split member validation.
     *
     * @contract
     *   - post: Returns Set containing User.id from TripMembers AND GhostMember.id (active only)
     */
    private Set<UUID> getAllValidParticipantIds(UUID tripId) {
        Set<UUID> validIds = tripMemberRepository.findByTripId(tripId).stream()
                .map(TripMember::getUserId)
                .collect(Collectors.toSet());
        ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId)
                .forEach(g -> validIds.add(g.getId()));
        return validIds;
    }

    /**
     * Builds an ExpenseResponse from an Expense entity.
     * Uses batch user loading to minimize DB queries (2 queries instead of 3).
     */
    private ExpenseResponse buildExpenseResponse(Expense expense) {
        ExpenseResponse response = ExpenseResponse.fromEntity(expense);

        // 1 query: get splits
        List<ExpenseSplit> splits = expenseSplitRepository.findByExpenseId(expense.getId());

        // Collect ALL participant IDs (payer + split participants) for batch resolve
        Set<UUID> allParticipantIds = new HashSet<>();
        allParticipantIds.add(expense.getPaidBy());
        splits.forEach(s -> allParticipantIds.add(s.getUserId()));

        // Max 2 queries: batch resolve from User + GhostMember tables
        Map<UUID, ParticipantResolver.ParticipantInfo> participantMap =
                participantResolver.resolveAll(allParticipantIds);

        // Set payer info
        ParticipantResolver.ParticipantInfo payer = participantMap.get(expense.getPaidBy());
        if (payer != null) {
            response.setPaidByName(payer.nickname());
            response.setPaidByAvatarUrl(payer.avatarUrl());
            response.setPaidByIsGhost(payer.isGhost());
        }

        List<ExpenseSplitResponse> splitResponses = splits.stream()
                .map(split -> {
                    ExpenseSplitResponse splitResponse = ExpenseSplitResponse.fromEntity(split);
                    ParticipantResolver.ParticipantInfo info = participantMap.get(split.getUserId());
                    if (info != null) {
                        splitResponse.setUserNickname(info.nickname());
                        splitResponse.setUserAvatarUrl(info.avatarUrl());
                        splitResponse.setGhost(info.isGhost());
                    }
                    return splitResponse;
                })
                .collect(Collectors.toList());

        response.setSplits(splitResponses);

        return response;
    }

    /**
     * Builds ExpenseResponses in batch to avoid N+1 queries.
     * Uses a single query for all splits and a single query for all users.
     */
    private List<ExpenseResponse> buildExpenseResponsesBatch(List<Expense> expenses, UUID tripId) {
        if (expenses.isEmpty()) {
            return List.of();
        }

        // 1 query: batch load all splits for the trip
        List<ExpenseSplit> allSplits = expenseSplitRepository.findByTripId(tripId);
        Map<UUID, List<ExpenseSplit>> splitsByExpenseId = allSplits.stream()
                .collect(Collectors.groupingBy(ExpenseSplit::getExpenseId));

        // Collect all participant IDs (payers + split participants)
        Set<UUID> allParticipantIds = new HashSet<>();
        expenses.forEach(e -> allParticipantIds.add(e.getPaidBy()));
        allSplits.forEach(s -> allParticipantIds.add(s.getUserId()));

        // Max 2 queries: batch resolve from User + GhostMember tables
        Map<UUID, ParticipantResolver.ParticipantInfo> participantMap =
                participantResolver.resolveAll(allParticipantIds);

        // Map in memory — no additional DB queries
        return expenses.stream()
                .map(expense -> {
                    ExpenseResponse response = ExpenseResponse.fromEntity(expense);

                    ParticipantResolver.ParticipantInfo payer = participantMap.get(expense.getPaidBy());
                    if (payer != null) {
                        response.setPaidByName(payer.nickname());
                        response.setPaidByAvatarUrl(payer.avatarUrl());
                        response.setPaidByIsGhost(payer.isGhost());
                    }

                    List<ExpenseSplit> splits = splitsByExpenseId.getOrDefault(expense.getId(), List.of());
                    List<ExpenseSplitResponse> splitResponses = splits.stream()
                            .map(split -> {
                                ExpenseSplitResponse splitResponse = ExpenseSplitResponse.fromEntity(split);
                                ParticipantResolver.ParticipantInfo info = participantMap.get(split.getUserId());
                                if (info != null) {
                                    splitResponse.setUserNickname(info.nickname());
                                    splitResponse.setUserAvatarUrl(info.avatarUrl());
                                    splitResponse.setGhost(info.isGhost());
                                }
                                return splitResponse;
                            })
                            .collect(Collectors.toList());

                    response.setSplits(splitResponses);
                    return response;
                })
                .collect(Collectors.toList());
    }

    /**
     * Gets expense count for a trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: returns count of expenses in trip
     *
     * @param tripId The trip ID
     * @param userId The ID of the user requesting
     * @return Number of expenses in trip
     * @throws ForbiddenException if user has no view permission
     */
    @Transactional(readOnly = true)
    public long getExpenseCount(UUID tripId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("您沒有權限查看此行程");
        }
        return expenseRepository.countByTripId(tripId);
    }

    /**
     * Gets total expense amount for a trip in a specific currency.
     *
     * @contract
     *   - pre: tripId != null, currency != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: returns sum of expenses in specified currency
     *
     * @param tripId The trip ID
     * @param currency The currency code (e.g., "TWD")
     * @param userId The ID of the user requesting
     * @return Total expense amount (0 if none)
     * @throws ForbiddenException if user has no view permission
     */
    @Transactional(readOnly = true)
    public BigDecimal getTotalExpense(UUID tripId, String currency, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("您沒有權限查看此行程");
        }
        return expenseRepository.sumAmountByTripIdAndCurrency(tripId, currency);
    }

    /**
     * Gets expenses linked to a specific activity.
     *
     * @contract
     *   - pre: tripId != null, activityId != null, userId != null
     *   - pre: user has view permission on trip
     *   - post: returns list of expenses for the activity
     *
     * @param tripId The trip ID
     * @param activityId The activity ID
     * @param userId The user requesting
     * @return List of expense responses linked to the activity
     */
    @Transactional(readOnly = true)
    public List<ExpenseResponse> getExpensesByActivity(UUID tripId, UUID activityId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("您沒有權限查看此行程");
        }
        List<Expense> expenses = expenseRepository.findByTripIdAndActivityIdOrderByCreatedAtDesc(tripId, activityId);
        return buildExpenseResponsesBatch(expenses, tripId);
    }
}
