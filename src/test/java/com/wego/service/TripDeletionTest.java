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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripDeletionTest {

    @Mock
    private TripRepository tripRepository;
    @Mock
    private TripMemberRepository tripMemberRepository;
    @Mock
    private ActivityRepository activityRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private ExpenseSplitRepository expenseSplitRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PersonalExpenseRepository personalExpenseRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private TodoRepository todoRepository;
    @Mock
    private InviteLinkRepository inviteLinkRepository;
    @Mock
    private ShareLinkRepository shareLinkRepository;
    @Mock
    private GhostMemberRepository ghostMemberRepository;
    @Mock
    private StorageCleanup storageCleanup;
    @Mock
    private CoverImageService coverImages;
    @Mock
    private SupabaseProperties supabaseProperties;
    @InjectMocks
    private TripDeletion tripDeletion;

    private final UUID tripId = UUID.randomUUID();
    private Trip trip;

    @BeforeEach
    void aTrip() {
        trip = Trip.builder()
                .id(tripId)
                .title("東京")
                .startDate(LocalDate.now().plusDays(1))
                .endDate(LocalDate.now().plusDays(5))
                .ownerId(UUID.randomUUID())
                .coverImageUrl("https://x.supabase.co/storage/v1/object/public/covers/covers/" + tripId + "/cover.jpg")
                .build();
        when(supabaseProperties.getStorageBucket()).thenReturn("documents");
    }

    @Test
    @DisplayName("every table that holds something of the trip is emptied, and the trip goes last")
    void everyTable() {
        tripDeletion.erase(trip);

        verify(expenseSplitRepository).deleteByTripId(tripId);
        verify(expenseRepository).deleteByTripId(tripId);
        verify(paymentRepository).deleteByTripId(tripId);
        verify(personalExpenseRepository).deleteByTripId(tripId);
        verify(documentRepository).deleteByTripId(tripId);
        verify(activityRepository).deleteByTripId(tripId);
        verify(todoRepository).deleteByTripId(tripId);
        verify(inviteLinkRepository).deleteByTripId(tripId);
        verify(shareLinkRepository).deleteByTripId(tripId);
        verify(ghostMemberRepository).deleteByTripId(tripId);

        InOrder order = inOrder(expenseSplitRepository, expenseRepository, tripMemberRepository, tripRepository);
        order.verify(expenseSplitRepository).deleteByTripId(tripId);
        order.verify(expenseRepository).deleteByTripId(tripId);
        order.verify(tripMemberRepository).deleteByTripId(tripId);
        order.verify(tripRepository).delete(trip);
    }

    @Test
    @DisplayName("the trip's files are left to StorageCleanup (after the commit), not removed inside the transaction")
    void filesAfterTheCommit() {
        when(documentRepository.findByTripIdOrderByCreatedAtDesc(tripId))
                .thenReturn(List.of(Document.builder().tripId(tripId).fileName("ticket.pdf").build()));

        tripDeletion.erase(trip);

        InOrder order = inOrder(documentRepository, storageCleanup);
        order.verify(documentRepository).findByTripIdOrderByCreatedAtDesc(tripId);
        order.verify(documentRepository).deleteByTripId(tripId);
        order.verify(storageCleanup).removeAfterCommit("documents", List.of(tripId + "/ticket.pdf"), tripId);
        verify(coverImages).removeAfterCommit(tripId, trip.getCoverImageUrl());
    }
}
