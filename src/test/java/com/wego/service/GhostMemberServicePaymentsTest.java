package com.wego.service;

import com.wego.testsupport.TestPermissions;
import com.wego.domain.permission.PermissionChecker;
import com.wego.entity.GhostMember;
import com.wego.entity.Role;
import com.wego.entity.TripMember;
import com.wego.exception.BusinessException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.PaymentRepository;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.wego.events.TripArea;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What {@link GhostMemberService} does with a placeholder's payments.
 *
 * @contract
 *   - Merged into a member: what the placeholder paid and received is the member's
 *   - A placeholder that paid or was paid cannot be removed
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("GhostMemberService and payments")
class GhostMemberServicePaymentsTest {

    @Mock
    private GhostMemberRepository ghostMemberRepository;

    @Mock
    private TripMemberRepository tripMemberRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private ExpenseSplitRepository expenseSplitRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PermissionChecker permissionChecker;

    @Mock
    private TripMoneyCaches tripMoneyCaches;

    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private GhostMemberService service;

    private final UUID tripId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID memberId = UUID.randomUUID();
    private final UUID ghostId = UUID.randomUUID();
    private GhostMember ghost;

    @BeforeEach
    void setUp() {
        TestPermissions.enforce(permissionChecker);
        ghost = GhostMember.builder().id(ghostId).tripId(tripId).displayName("阿嬤").build();
        when(permissionChecker.canManageMembers(tripId, ownerId)).thenReturn(true);
        when(ghostMemberRepository.findByIdAndTripIdForUpdate(ghostId, tripId)).thenReturn(Optional.of(ghost));
        when(ghostMemberRepository.findByIdAndTripId(ghostId, tripId)).thenReturn(Optional.of(ghost));
        when(tripMemberRepository.findByTripIdAndUserId(tripId, memberId)).thenReturn(Optional.of(
                TripMember.builder().tripId(tripId).userId(memberId).role(Role.EDITOR).build()));
        when(expenseSplitRepository.findDuplicateSplitsByUserIdAndTripId(memberId, tripId)).thenReturn(List.of());
    }

    @Test
    @DisplayName("merged into a member: the placeholder's payments become the member's, then one a person made to themselves is dropped")
    void merge() {
        service.mergeGhostToUser(tripId, ghostId, memberId, ownerId);

        InOrder order = inOrder(paymentRepository);
        order.verify(paymentRepository).updatePayerForTrip(tripId, ghostId, memberId);
        order.verify(paymentRepository).updatePayeeForTrip(tripId, ghostId, memberId);
        order.verify(paymentRepository).deleteSelfPaymentsByTripId(tripId);
        Announced.changed(events, tripId, TripArea.MEMBERS, TripArea.EXPENSES);
    }

    @Test
    @DisplayName("merged into a member: what was kept about the trip's money is forgotten, the statistics too")
    void merge_forgetsWhatWasKept() {
        service.mergeGhostToUser(tripId, ghostId, memberId, ownerId);

        verify(tripMoneyCaches).evict(tripId);
    }

    @Test
    @DisplayName("a placeholder that paid or was paid cannot be removed, like one with expenses")
    void remove_withPayments() {
        when(paymentRepository.existsByTripIdAndPerson(tripId, ghostId)).thenReturn(true);

        assertThatThrownBy(() -> service.removeGhostMember(tripId, ghostId, ownerId))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已參與分帳");

        verify(ghostMemberRepository, never()).delete(any(GhostMember.class));
        Announced.nothing(events);
    }

    @Test
    @DisplayName("a placeholder with no expenses, shares or payments is removed")
    void remove_free() {
        service.removeGhostMember(tripId, ghostId, ownerId);

        verify(ghostMemberRepository).delete(ghost);
    }
}
