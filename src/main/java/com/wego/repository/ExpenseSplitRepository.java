package com.wego.repository;

import com.wego.entity.ExpenseSplit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Repository for ExpenseSplit entity operations.
 *
 * @contract
 *   - pre: All parameters must be non-null unless marked Optional
 *   - calledBy: ExpenseService, SettlementService
 */
@Repository
public interface ExpenseSplitRepository extends JpaRepository<ExpenseSplit, UUID> {

    /**
     * Finds all splits for an expense.
     *
     * @param expenseId The expense ID
     * @return List of splits
     */
    List<ExpenseSplit> findByExpenseId(UUID expenseId);

    /**
     * Finds all splits for a user across all their expenses.
     *
     * @param userId The user ID
     * @return List of splits
     */
    List<ExpenseSplit> findByUserId(UUID userId);

    /**
     * Finds all splits for expenses in a trip.
     *
     * @param tripId The trip ID
     * @return List of all splits for the trip
     */
    @Query("SELECT es FROM ExpenseSplit es JOIN Expense e ON es.expenseId = e.id " +
           "WHERE e.tripId = :tripId")
    List<ExpenseSplit> findByTripId(@Param("tripId") UUID tripId);

    /**
     * The trips that still have shares marked as settled: from before payments were records
     * of their own (PaymentBackfill turns them into payments).
     *
     * @contract
     *   - post: each trip once; empty once every trip has been converted
     *   - calledBy: PaymentBackfill
     *
     * @return the ids of those trips
     */
    @Query("SELECT DISTINCT e.tripId FROM ExpenseSplit es JOIN Expense e ON es.expenseId = e.id "
            + "WHERE es.isSettled = true")
    List<UUID> findTripIdsWithSettledSplits();

    /**
     * Deletes all splits for an expense.
     *
     * @param expenseId The expense ID
     */
    void deleteByExpenseId(UUID expenseId);

    /**
     * Deletes all splits for expenses in a trip.
     * Used when deleting a trip to prevent orphaned data.
     *
     * @param tripId The trip ID
     */
    @Modifying
    @Query("DELETE FROM ExpenseSplit es WHERE es.expenseId IN " +
           "(SELECT e.id FROM Expense e WHERE e.tripId = :tripId)")
    void deleteByTripId(@Param("tripId") UUID tripId);

    /**
     * Counts splits for an expense.
     *
     * @param expenseId The expense ID
     * @return Number of splits
     */
    long countByExpenseId(UUID expenseId);

    // ========== Global Expense Methods ==========

    /**
     * Finds all expense splits for a user in a trip, joined with the expense data.
     * Used as the AUTO source for personal expense view.
     *
     * @contract
     *   - pre: userId != null, tripId != null
     *   - post: Returns all splits where the user is a split participant in the trip
     *   - calls: JOIN ExpenseSplit es with Expense e
     */
    @Query("SELECT es.id AS splitId, es.amount AS amount, " +
           "e.id AS tripExpenseId, e.description AS description, " +
           "e.currency AS currency, e.exchangeRate AS exchangeRate, " +
           "e.category AS category, e.expenseDate AS expenseDate, e.paidBy AS paidBy " +
           "FROM ExpenseSplit es JOIN Expense e ON es.expenseId = e.id " +
           "WHERE es.userId = :userId AND e.tripId = :tripId")
    List<AutoSplitProjection> findPersonalSplitsByUserIdAndTripId(
            @Param("userId") UUID userId, @Param("tripId") UUID tripId);

    /**
     * Projection for personal expense AUTO source (ExpenseSplit + Expense JOIN).
     */
    interface AutoSplitProjection {
        UUID getSplitId();
        BigDecimal getAmount();
        UUID getTripExpenseId();
        String getDescription();
        String getCurrency();
        BigDecimal getExchangeRate();  // nullable - null means same currency
        String getCategory();
        java.time.LocalDate getExpenseDate();
        UUID getPaidBy();
    }

    // ========== Ghost Member Methods ==========

    /**
     * Checks if any expense split in a trip involves a specific participant.
     * Used to prevent removal of ghost members with existing splits.
     *
     * @contract
     *   - pre: userId != null, tripId != null
     *   - post: Returns true if any split exists for this user in the trip
     *   - calledBy: GhostMemberService#removeGhostMember
     *
     * @param userId The participant UUID (User.id or GhostMember.id)
     * @param tripId The trip ID
     * @return true if splits exist
     */
    @Query("SELECT COUNT(es) > 0 FROM ExpenseSplit es JOIN Expense e ON es.expenseId = e.id " +
           "WHERE es.userId = :userId AND e.tripId = :tripId")
    boolean existsByUserIdAndTripId(@Param("userId") UUID userId, @Param("tripId") UUID tripId);

    /**
     * Bulk updates userId for all splits in a trip's expenses.
     * Used during ghost member merge to transfer split identity.
     *
     * @contract
     *   - pre: Must be called within a @Transactional context
     *   - post: All matching splits have userId updated
     *   - calledBy: GhostMemberService#mergeGhostToUser
     *
     * @param tripId The trip ID
     * @param oldUserId The UUID to replace (ghost member)
     * @param newUserId The UUID to set (real user)
     * @return Number of updated rows
     */
    @Modifying
    @Query("UPDATE ExpenseSplit es SET es.userId = :newUserId " +
           "WHERE es.userId = :oldUserId AND es.expenseId IN " +
           "(SELECT e.id FROM Expense e WHERE e.tripId = :tripId)")
    int updateUserIdForTrip(@Param("tripId") UUID tripId,
                            @Param("oldUserId") UUID oldUserId,
                            @Param("newUserId") UUID newUserId);

    /**
     * Finds duplicate splits (same expenseId + userId) that may result from a merge.
     * After a merge, the same expense may have two splits for the same user.
     *
     * @contract
     *   - pre: Must be called after updateUserIdForTrip within the same transaction
     *   - post: Returns splits grouped by expenseId where userId appears more than once
     *   - calledBy: GhostMemberService#mergeGhostToUser
     *
     * @param userId The merged user's UUID
     * @param tripId The trip ID
     * @return List of splits that have duplicates
     */
    @Query("SELECT es FROM ExpenseSplit es JOIN Expense e ON es.expenseId = e.id " +
           "WHERE es.userId = :userId AND e.tripId = :tripId " +
           "AND es.expenseId IN (" +
           "  SELECT es2.expenseId FROM ExpenseSplit es2 " +
           "  JOIN Expense e2 ON es2.expenseId = e2.id " +
           "  WHERE es2.userId = :userId AND e2.tripId = :tripId " +
           "  GROUP BY es2.expenseId HAVING COUNT(es2) > 1" +
           ") ORDER BY es.expenseId, es.createdAt")
    List<ExpenseSplit> findDuplicateSplitsByUserIdAndTripId(@Param("userId") UUID userId,
                                                             @Param("tripId") UUID tripId);
}
