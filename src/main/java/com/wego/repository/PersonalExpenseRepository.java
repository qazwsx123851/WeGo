package com.wego.repository;

import com.wego.entity.PersonalExpense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PersonalExpenseRepository extends JpaRepository<PersonalExpense, UUID> {

    List<PersonalExpense> findByUserIdAndTripId(UUID userId, UUID tripId);

    Optional<PersonalExpense> findByIdAndUserIdAndTripId(UUID id, UUID userId, UUID tripId);

    void deleteByIdAndUserId(UUID id, UUID userId);

    /**
     * Deletes everyone's personal expenses of a trip (the trip is being deleted).
     *
     * @contract
     *   - pre: tripId != null
     *   - post: no personal expense of the trip is left; other trips' are untouched
     */
    @Modifying
    @Query("DELETE FROM PersonalExpense p WHERE p.tripId = :tripId")
    void deleteByTripId(@Param("tripId") UUID tripId);
}
