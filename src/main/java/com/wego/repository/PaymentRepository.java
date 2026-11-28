package com.wego.repository;

import com.wego.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Payments between the people of a trip.
 *
 * @contract
 *   - calledBy: SettlementService, StatisticsCacheDelegate, GhostMemberService, TripService,
 *               PaymentBackfill
 */
@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    /**
     * @param tripId the trip
     * @return the trip's payments, the latest first
     */
    List<Payment> findByTripIdOrderByCreatedAtDesc(UUID tripId);

    /**
     * @param id the payment
     * @param tripId the trip it must belong to
     * @return the payment, when it is one of that trip's
     */
    Optional<Payment> findByIdAndTripId(UUID id, UUID tripId);

    /**
     * Deletes a trip's payments (the trip is being deleted).
     *
     * @param tripId the trip
     */
    @Modifying
    @Query("DELETE FROM Payment p WHERE p.tripId = :tripId")
    void deleteByTripId(@Param("tripId") UUID tripId);

    /**
     * Whether a person paid or was paid in a trip. A placeholder with payments cannot be
     * removed, like one with expenses.
     *
     * @param tripId the trip
     * @param personId a member's or a placeholder's id
     * @return true when a payment of the trip names the person
     */
    @Query("SELECT COUNT(p) > 0 FROM Payment p WHERE p.tripId = :tripId "
            + "AND (p.payerId = :personId OR p.payeeId = :personId)")
    boolean existsByTripIdAndPerson(@Param("tripId") UUID tripId, @Param("personId") UUID personId);

    /**
     * What one person paid in a trip becomes another's (a placeholder merged into a member).
     *
     * @return the number of payments changed
     */
    @Modifying
    @Query("UPDATE Payment p SET p.payerId = :newId WHERE p.tripId = :tripId AND p.payerId = :oldId")
    int updatePayerForTrip(@Param("tripId") UUID tripId, @Param("oldId") UUID oldId, @Param("newId") UUID newId);

    /**
     * What one person received in a trip becomes another's (a placeholder merged into a member).
     *
     * @return the number of payments changed
     */
    @Modifying
    @Query("UPDATE Payment p SET p.payeeId = :newId WHERE p.tripId = :tripId AND p.payeeId = :oldId")
    int updatePayeeForTrip(@Param("tripId") UUID tripId, @Param("oldId") UUID oldId, @Param("newId") UUID newId);

    /**
     * Deletes payments a person made to themselves: what is left of a payment between a
     * placeholder and the member it was merged into.
     *
     * @return the number of payments deleted
     */
    @Modifying
    @Query("DELETE FROM Payment p WHERE p.tripId = :tripId AND p.payerId = p.payeeId")
    int deleteSelfPaymentsByTripId(@Param("tripId") UUID tripId);
}
