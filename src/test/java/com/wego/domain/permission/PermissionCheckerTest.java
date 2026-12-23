package com.wego.domain.permission;

import com.wego.entity.Role;
import com.wego.exception.ForbiddenException;
import com.wego.entity.TripMember;
import com.wego.repository.ShareLinkRepository;
import com.wego.repository.TripMemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/**
 * Unit tests for PermissionChecker.
 *
 * Covers test cases: P-001 to P-008
 */
@Tag("fast")
@ExtendWith(MockitoExtension.class)
@DisplayName("PermissionChecker Unit Tests")
class PermissionCheckerTest {

    @Mock
    private TripMemberRepository tripMemberRepository;

    @Mock
    private ShareLinkRepository shareLinkRepository;

    private PermissionChecker permissionChecker;

    private UUID tripId;
    private UUID ownerId;
    private UUID editorId;
    private UUID viewerId;
    private UUID nonMemberId;

    @BeforeEach
    void setUp() {
        // Use NoOpCacheManager so tests always hit the repository mock
        CacheManager cacheManager = new NoOpCacheManager();
        permissionChecker = new PermissionChecker(tripMemberRepository, shareLinkRepository, cacheManager);

        tripId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        editorId = UUID.randomUUID();
        viewerId = UUID.randomUUID();
        nonMemberId = UUID.randomUUID();
    }

    private TripMember createMember(UUID userId, Role role) {
        return TripMember.builder()
                .id(UUID.randomUUID())
                .tripId(tripId)
                .userId(userId)
                .role(role)
                .build();
    }

    @Nested
    @DisplayName("canEdit Permission")
    class CanEditPermission {

        @Test
        @DisplayName("P-001: OWNER can edit")
        void canEdit_owner_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, ownerId))
                    .thenReturn(Optional.of(createMember(ownerId, Role.OWNER)));

            assertTrue(permissionChecker.canEdit(tripId, ownerId));
        }

        @Test
        @DisplayName("P-002: EDITOR can edit")
        void canEdit_editor_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, editorId))
                    .thenReturn(Optional.of(createMember(editorId, Role.EDITOR)));

            assertTrue(permissionChecker.canEdit(tripId, editorId));
        }

        @Test
        @DisplayName("P-003: VIEWER cannot edit")
        void canEdit_viewer_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, viewerId))
                    .thenReturn(Optional.of(createMember(viewerId, Role.VIEWER)));

            assertFalse(permissionChecker.canEdit(tripId, viewerId));
        }

        @Test
        @DisplayName("Non-member cannot edit")
        void canEdit_nonMember_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, nonMemberId))
                    .thenReturn(Optional.empty());

            assertFalse(permissionChecker.canEdit(tripId, nonMemberId));
        }
    }

    @Nested
    @DisplayName("canDelete Permission")
    class CanDeletePermission {

        @Test
        @DisplayName("P-004: OWNER can delete")
        void canDelete_owner_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, ownerId))
                    .thenReturn(Optional.of(createMember(ownerId, Role.OWNER)));

            assertTrue(permissionChecker.canDelete(tripId, ownerId));
        }

        @Test
        @DisplayName("P-005: EDITOR cannot delete")
        void canDelete_editor_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, editorId))
                    .thenReturn(Optional.of(createMember(editorId, Role.EDITOR)));

            assertFalse(permissionChecker.canDelete(tripId, editorId));
        }

        @Test
        @DisplayName("VIEWER cannot delete")
        void canDelete_viewer_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, viewerId))
                    .thenReturn(Optional.of(createMember(viewerId, Role.VIEWER)));

            assertFalse(permissionChecker.canDelete(tripId, viewerId));
        }

        @Test
        @DisplayName("Non-member cannot delete")
        void canDelete_nonMember_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, nonMemberId))
                    .thenReturn(Optional.empty());

            assertFalse(permissionChecker.canDelete(tripId, nonMemberId));
        }
    }

    @Nested
    @DisplayName("canManageMembers Permission")
    class CanManageMembersPermission {

        @Test
        @DisplayName("P-006: OWNER can manage members")
        void canManageMembers_owner_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, ownerId))
                    .thenReturn(Optional.of(createMember(ownerId, Role.OWNER)));

            assertTrue(permissionChecker.canManageMembers(tripId, ownerId));
        }

        @Test
        @DisplayName("P-007: EDITOR cannot manage members")
        void canManageMembers_editor_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, editorId))
                    .thenReturn(Optional.of(createMember(editorId, Role.EDITOR)));

            assertFalse(permissionChecker.canManageMembers(tripId, editorId));
        }

        @Test
        @DisplayName("VIEWER cannot manage members")
        void canManageMembers_viewer_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, viewerId))
                    .thenReturn(Optional.of(createMember(viewerId, Role.VIEWER)));

            assertFalse(permissionChecker.canManageMembers(tripId, viewerId));
        }
    }

    @Nested
    @DisplayName("canInvite Permission")
    class CanInvitePermission {

        @Test
        @DisplayName("OWNER can invite")
        void canInvite_owner_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, ownerId))
                    .thenReturn(Optional.of(createMember(ownerId, Role.OWNER)));

            assertTrue(permissionChecker.canInvite(tripId, ownerId));
        }

        @Test
        @DisplayName("EDITOR can invite")
        void canInvite_editor_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, editorId))
                    .thenReturn(Optional.of(createMember(editorId, Role.EDITOR)));

            assertTrue(permissionChecker.canInvite(tripId, editorId));
        }

        @Test
        @DisplayName("VIEWER cannot invite")
        void canInvite_viewer_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, viewerId))
                    .thenReturn(Optional.of(createMember(viewerId, Role.VIEWER)));

            assertFalse(permissionChecker.canInvite(tripId, viewerId));
        }
    }

    @Nested
    @DisplayName("canView Permission")
    class CanViewPermission {

        @Test
        @DisplayName("OWNER can view")
        void canView_owner_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, ownerId))
                    .thenReturn(Optional.of(createMember(ownerId, Role.OWNER)));

            assertTrue(permissionChecker.canView(tripId, ownerId));
        }

        @Test
        @DisplayName("EDITOR can view")
        void canView_editor_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, editorId))
                    .thenReturn(Optional.of(createMember(editorId, Role.EDITOR)));

            assertTrue(permissionChecker.canView(tripId, editorId));
        }

        @Test
        @DisplayName("VIEWER can view")
        void canView_viewer_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, viewerId))
                    .thenReturn(Optional.of(createMember(viewerId, Role.VIEWER)));

            assertTrue(permissionChecker.canView(tripId, viewerId));
        }

        @Test
        @DisplayName("P-008: Non-member cannot view")
        void canView_nonMember_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, nonMemberId))
                    .thenReturn(Optional.empty());

            assertFalse(permissionChecker.canView(tripId, nonMemberId));
        }
    }

    @Nested
    @DisplayName("getRole")
    class GetRole {

        @Test
        @DisplayName("Should return role for member")
        void getRole_member_shouldReturnRole() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, editorId))
                    .thenReturn(Optional.of(createMember(editorId, Role.EDITOR)));

            Optional<Role> role = permissionChecker.getRole(tripId, editorId);

            assertTrue(role.isPresent());
            assertEquals(Role.EDITOR, role.get());
        }

        @Test
        @DisplayName("Should return empty for non-member")
        void getRole_nonMember_shouldReturnEmpty() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, nonMemberId))
                    .thenReturn(Optional.empty());

            Optional<Role> role = permissionChecker.getRole(tripId, nonMemberId);

            assertTrue(role.isEmpty());
        }
    }

    @Nested
    @DisplayName("isMember")
    class IsMember {

        @Test
        @DisplayName("Should return true for member")
        void isMember_member_shouldReturnTrue() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, ownerId))
                    .thenReturn(Optional.of(createMember(ownerId, Role.OWNER)));

            assertTrue(permissionChecker.isMember(tripId, ownerId));
        }

        @Test
        @DisplayName("Should return false for non-member")
        void isMember_nonMember_shouldReturnFalse() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, nonMemberId))
                    .thenReturn(Optional.empty());

            assertFalse(permissionChecker.isMember(tripId, nonMemberId));
        }
    }

    @Nested
    @DisplayName("someone reading through the trip's share link")
    class ShareViewerTests {

        @Test
        @DisplayName("may view, as a viewer, and nothing else: they are not a member")
        void shareViewer_shouldOnlyView() {
            UUID linkId = UUID.randomUUID();
            when(tripMemberRepository.findByTripIdAndUserId(tripId, linkId)).thenReturn(Optional.empty());
            when(shareLinkRepository.existsByIdAndTripId(linkId, tripId)).thenReturn(true);

            assertTrue(permissionChecker.canView(tripId, linkId));
            assertTrue(permissionChecker.isShareViewer(tripId, linkId));
            assertEquals(Optional.of(Role.VIEWER), permissionChecker.getRole(tripId, linkId));

            assertFalse(permissionChecker.isMember(tripId, linkId));
            assertFalse(permissionChecker.canEdit(tripId, linkId));
            assertFalse(permissionChecker.canInvite(tripId, linkId));
            assertFalse(permissionChecker.canManageMembers(tripId, linkId));
            assertFalse(permissionChecker.canDelete(tripId, linkId));
        }

        @Test
        @DisplayName("a link opens its own trip only")
        void shareViewer_ofAnotherTrip_shouldSeeNothing() {
            UUID linkId = UUID.randomUUID();
            UUID otherTrip = UUID.randomUUID();
            when(tripMemberRepository.findByTripIdAndUserId(otherTrip, linkId)).thenReturn(Optional.empty());
            when(shareLinkRepository.existsByIdAndTripId(linkId, otherTrip)).thenReturn(false);

            assertFalse(permissionChecker.canView(otherTrip, linkId));
            assertEquals(Optional.empty(), permissionChecker.getRole(otherTrip, linkId));
        }

        @Test
        @DisplayName("a member is not asked about share links at all")
        void member_shouldNotTouchShareLinks() {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, viewerId))
                    .thenReturn(Optional.of(createMember(viewerId, Role.VIEWER)));

            assertTrue(permissionChecker.canView(tripId, viewerId));
            assertEquals(Optional.of(Role.VIEWER), permissionChecker.getRole(tripId, viewerId));

            org.mockito.Mockito.verifyNoInteractions(shareLinkRepository);
        }

        @Test
        @DisplayName("the answer is remembered; after forget (sharing was stopped) the reader is refused at once")
        void forget_shouldAskAboutTheLinkAgain() {
            PermissionChecker remembering = new PermissionChecker(tripMemberRepository, shareLinkRepository,
                    new org.springframework.cache.concurrent.ConcurrentMapCacheManager("permission-check"));
            UUID linkId = UUID.randomUUID();
            when(tripMemberRepository.findByTripIdAndUserId(tripId, linkId)).thenReturn(Optional.empty());
            when(shareLinkRepository.existsByIdAndTripId(linkId, tripId)).thenReturn(true, false);

            assertTrue(remembering.canView(tripId, linkId));
            assertTrue(remembering.canView(tripId, linkId), "remembered: the repository now says no");

            remembering.forget(tripId, linkId);

            assertFalse(remembering.canView(tripId, linkId));
        }
    }

    @Nested
    @DisplayName("forget")
    class ForgetTests {

        @Test
        @DisplayName("an answer is remembered; after forget the next check asks again, so someone taken out is refused at once")
        void forget_shouldReadTheMembershipAgain() {
            PermissionChecker remembering = new PermissionChecker(tripMemberRepository, shareLinkRepository,
                    new org.springframework.cache.concurrent.ConcurrentMapCacheManager("permission-check"));
            UUID memberId = UUID.randomUUID();
            TripMember member = TripMember.builder().tripId(tripId).userId(memberId).role(Role.EDITOR).build();
            when(tripMemberRepository.findByTripIdAndUserId(tripId, memberId))
                    .thenReturn(Optional.of(member), Optional.empty());

            assertTrue(remembering.canView(tripId, memberId));
            assertTrue(remembering.canView(tripId, memberId), "remembered: the repository now says no");

            remembering.forget(tripId, memberId);

            assertFalse(remembering.canView(tripId, memberId));
        }

        @Test
        @DisplayName("forgetting what was never asked, or with no cache at all, does nothing")
        void forget_withoutAnything() {
            permissionChecker.forget(tripId, UUID.randomUUID());
        }
    }

    @Nested
    @DisplayName("require…: the question, and a refusal on a no")
    class Require {

        private void isOnTheTrip(UUID userId, Role role) {
            when(tripMemberRepository.findByTripIdAndUserId(tripId, userId))
                    .thenReturn(Optional.of(createMember(userId, role)));
        }

        private void refused(org.junit.jupiter.api.function.Executable asking, String saying) {
            ForbiddenException refusal = org.junit.jupiter.api.Assertions.assertThrows(ForbiddenException.class, asking);
            org.junit.jupiter.api.Assertions.assertEquals(saying, refusal.getMessage());
        }

        @Test
        @DisplayName("a viewer may see, and is told what they may not do")
        void viewer() {
            isOnTheTrip(viewerId, Role.VIEWER);

            permissionChecker.requireView(tripId, viewerId);
            permissionChecker.requireMember(tripId, viewerId);
            refused(() -> permissionChecker.requireEdit(tripId, viewerId), "你沒有權限修改這個行程。");
            refused(() -> permissionChecker.requireInvite(tripId, viewerId), "你沒有權限邀請別人或分享這個行程。");
            refused(() -> permissionChecker.requireOwner(tripId, viewerId, "刪除行程"), "只有行程建立者可以刪除行程。");
        }

        @Test
        @DisplayName("an editor may change and invite, but is not the owner")
        void editor() {
            isOnTheTrip(editorId, Role.EDITOR);

            permissionChecker.requireEdit(tripId, editorId);
            permissionChecker.requireInvite(tripId, editorId);
            refused(() -> permissionChecker.requireOwner(tripId, editorId, "移除成員"), "只有行程建立者可以移除成員。");
        }

        @Test
        @DisplayName("the owner passes every one")
        void owner() {
            isOnTheTrip(ownerId, Role.OWNER);

            permissionChecker.requireView(tripId, ownerId);
            permissionChecker.requireEdit(tripId, ownerId);
            permissionChecker.requireMember(tripId, ownerId);
            permissionChecker.requireInvite(tripId, ownerId);
            permissionChecker.requireOwner(tripId, ownerId, "刪除行程");
        }

        @Test
        @DisplayName("someone not on the trip is refused even a look")
        void stranger() {
            refused(() -> permissionChecker.requireView(tripId, nonMemberId), "你沒有權限查看這個行程。");
            refused(() -> permissionChecker.requireMember(tripId, nonMemberId), "你不是這個行程的成員。");
        }

        @Test
        @DisplayName("whoever reads through the share link may see, and is not a member")
        void shareLinkReader() {
            UUID linkId = UUID.randomUUID();
            when(shareLinkRepository.existsByIdAndTripId(linkId, tripId)).thenReturn(true);

            permissionChecker.requireView(tripId, linkId);
            refused(() -> permissionChecker.requireMember(tripId, linkId), "你不是這個行程的成員。");
        }
    }
}
