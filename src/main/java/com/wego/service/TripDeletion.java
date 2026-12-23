package com.wego.service;

import com.wego.config.SupabaseProperties;
import com.wego.entity.Document;
import com.wego.entity.Trip;
import com.wego.repository.ActivityRepository;
import com.wego.repository.DocumentRepository;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.InviteLinkRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.PersonalExpenseRepository;
import com.wego.repository.ShareLinkRepository;
import com.wego.repository.TodoRepository;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Removes a trip and everything that belongs to it.
 *
 * The database does not cascade: every table that holds something of a trip is emptied
 * here, by name. A new table of trip data needs a line in {@link #erase}.
 *
 * @contract
 *   - invariant: asks nothing about who may delete; the caller has decided
 */
@Component
@RequiredArgsConstructor
class TripDeletion {

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final ActivityRepository activityRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final PaymentRepository paymentRepository;
    private final PersonalExpenseRepository personalExpenseRepository;
    private final DocumentRepository documentRepository;
    private final TodoRepository todoRepository;
    private final InviteLinkRepository inviteLinkRepository;
    private final ShareLinkRepository shareLinkRepository;
    private final GhostMemberRepository ghostMemberRepository;
    private final StorageCleanup storageCleanup;
    private final CoverImageService coverImages;
    private final SupabaseProperties supabaseProperties;

    /**
     * @contract
     *   - pre: runs inside the caller's transaction
     *   - post: the trip's rows are gone from every table, what refers to another row
     *           before the row it refers to (shares before expenses, everything before
     *           the trip)
     *   - post: its files (documents, cover) are removed after the commit, off this
     *           thread; when the transaction rolls back they stay
     */
    void erase(Trip trip) {
        UUID tripId = trip.getId();

        expenseSplitRepository.deleteByTripId(tripId);
        expenseRepository.deleteByTripId(tripId);
        paymentRepository.deleteByTripId(tripId);
        personalExpenseRepository.deleteByTripId(tripId);

        List<String> files = documentRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .map(Document::storagePath)
                .toList();
        documentRepository.deleteByTripId(tripId);

        activityRepository.deleteByTripId(tripId);
        todoRepository.deleteByTripId(tripId);
        inviteLinkRepository.deleteByTripId(tripId);
        shareLinkRepository.deleteByTripId(tripId);
        ghostMemberRepository.deleteByTripId(tripId);
        tripMemberRepository.deleteByTripId(tripId);
        tripRepository.delete(trip);

        storageCleanup.removeAfterCommit(supabaseProperties.getStorageBucket(), files, tripId);
        coverImages.removeAfterCommit(tripId, trip.getCoverImageUrl());
    }
}
