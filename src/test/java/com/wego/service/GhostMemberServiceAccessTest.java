package com.wego.service;

import com.wego.testsupport.TestPermissions;
import com.wego.domain.permission.PermissionChecker;
import com.wego.entity.GhostMember;
import com.wego.exception.ForbiddenException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Who {@link GhostMemberService#getActiveGhosts} answers.
 *
 * @contract
 *   - A member of the trip gets its placeholders
 *   - Anyone else is refused before anything is read: someone who left or was removed and
 *     still knows the trip's id, and whoever reads through the trip's share link
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("GhostMemberService: who may read the placeholders")
class GhostMemberServiceAccessTest {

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

    @BeforeEach
    void enforcePermissions() {
        TestPermissions.enforce(permissionChecker);
    }

    @Mock
    private TripMoneyCaches tripMoneyCaches;

    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private GhostMemberService service;

    private final UUID tripId = UUID.randomUUID();
    private final UUID asker = UUID.randomUUID();

    @Test
    @DisplayName("a member gets the trip's placeholders")
    void member() {
        GhostMember ghost = GhostMember.builder().id(UUID.randomUUID()).tripId(tripId)
                .displayName("阿嬤").note("坐輪椅").build();
        when(permissionChecker.isMember(tripId, asker)).thenReturn(true);
        when(ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId)).thenReturn(List.of(ghost));

        assertThat(service.getActiveGhosts(tripId, asker)).containsExactly(ghost);
    }

    @Test
    @DisplayName("someone who is not a member is refused, and nothing is read")
    void notAMember() {
        when(permissionChecker.isMember(tripId, asker)).thenReturn(false);

        assertThatThrownBy(() -> service.getActiveGhosts(tripId, asker))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(ghostMemberRepository);
    }

    @Test
    @DisplayName("whoever reads through the share link may see the trip, but not this list")
    void shareLinkReader() {
        // The link's id: canView says yes (the trip's pages), isMember says no.
        when(permissionChecker.canView(tripId, asker)).thenReturn(true);
        when(permissionChecker.isMember(tripId, asker)).thenReturn(false);

        assertThatThrownBy(() -> service.getActiveGhosts(tripId, asker))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(ghostMemberRepository);
    }
}
