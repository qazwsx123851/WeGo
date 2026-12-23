package com.wego.service;

import com.wego.testsupport.TestPermissions;
import com.wego.config.SupabaseProperties;
import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.request.CreateTripRequest;
import com.wego.dto.request.UpdateTripRequest;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.Document;
import com.wego.entity.Trip;
import com.wego.entity.TripMember;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.ValidationException;
import com.wego.repository.ActivityRepository;
import com.wego.repository.DocumentRepository;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.PaymentRepository;
import com.wego.repository.PersonalExpenseRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.InviteLinkRepository;
import com.wego.repository.ShareLinkRepository;
import com.wego.repository.TodoRepository;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import com.wego.repository.UserRepository;
import com.wego.testsupport.TestUsers;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Page;
import org.springframework.context.ApplicationEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TripService.
 *
 * Covers test cases: T-001 to T-050
 */
@Tag("fast")
@ExtendWith(MockitoExtension.class)
@DisplayName("TripService Unit Tests")
class TripServiceTest {

    @Mock
    private TripRepository tripRepository;

    @Mock
    private TripMemberRepository tripMemberRepository;

    @Mock
    private UserRepository userRepository;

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
    private PermissionChecker permissionChecker;

    @Mock
    private CoverImageService coverImages;

    @Mock
    private StorageCleanup storageCleanup;

    @Mock
    private SupabaseProperties supabaseProperties;

    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private TripService tripService;

    private User testUser;
    private UUID tripId;

    @BeforeEach
    void setUp() {
        TestPermissions.enforce(permissionChecker);
        testUser = TestUsers.user(UUID.randomUUID(), "Test User");

        tripId = UUID.randomUUID();
    }

    @Nested
    @DisplayName("Create Trip")
    class CreateTrip {

        @Test
        @DisplayName("T-001: Should create trip with valid input")
        void createTrip_withValidInput_shouldReturnCreatedTrip() {
            CreateTripRequest request = CreateTripRequest.builder()
                    .title("東京行")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .build();

            when(tripRepository.save(any(Trip.class))).thenAnswer(invocation -> {
                Trip trip = invocation.getArgument(0);
                trip.setId(tripId);
                return trip;
            });

            when(tripMemberRepository.save(any(TripMember.class))).thenAnswer(invocation -> {
                TripMember member = invocation.getArgument(0);
                member.setId(UUID.randomUUID());
                return member;
            });

            TripResponse response = tripService.createTrip(request, testUser);

            assertNotNull(response);
            assertEquals("東京行", response.getTitle());
            assertEquals(1, response.getMemberCount());
            assertEquals(Role.OWNER, response.getCurrentUserRole());

            // Verify trip was saved
            ArgumentCaptor<Trip> tripCaptor = ArgumentCaptor.forClass(Trip.class);
            verify(tripRepository).save(tripCaptor.capture());
            assertEquals(testUser.getId(), tripCaptor.getValue().getOwnerId());

            // Verify owner membership was created
            ArgumentCaptor<TripMember> memberCaptor = ArgumentCaptor.forClass(TripMember.class);
            verify(tripMemberRepository).save(memberCaptor.capture());
            assertEquals(Role.OWNER, memberCaptor.getValue().getRole());
            Announced.nothing(events);
        }

        @Test
        @DisplayName("T-004: Should reject when end date before start date")
        void createTrip_endDateBeforeStartDate_shouldThrowValidationException() {
            CreateTripRequest request = CreateTripRequest.builder()
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(5))
                    .endDate(LocalDate.now().plusDays(1))
                    .build();

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> tripService.createTrip(request, testUser));

            assertEquals("INVALID_DATE_RANGE", exception.getErrorCode());
        }

        @Test
        @DisplayName("Should default currency to TWD")
        void createTrip_withoutCurrency_shouldDefaultToTWD() {
            CreateTripRequest request = CreateTripRequest.builder()
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(3))
                    .build();

            when(tripRepository.save(any(Trip.class))).thenAnswer(invocation -> {
                Trip trip = invocation.getArgument(0);
                trip.setId(tripId);
                return trip;
            });
            when(tripMemberRepository.save(any(TripMember.class))).thenReturn(new TripMember());

            TripResponse response = tripService.createTrip(request, testUser);

            assertEquals("TWD", response.getBaseCurrency());
        }
    }

    @Nested
    @DisplayName("Get Trip")
    class GetTrip {

        @Test
        @DisplayName("T-012: Should return trip for member")
        void getTrip_asMember_shouldReturnTrip() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test Trip")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(testUser.getId())
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canView(tripId, testUser.getId())).thenReturn(true);
            when(permissionChecker.getRole(tripId, testUser.getId())).thenReturn(Optional.of(Role.OWNER));
            when(tripMemberRepository.countByTripId(tripId)).thenReturn(1L);
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Collections.emptyList());

            TripResponse response = tripService.getTrip(tripId, testUser.getId());

            assertNotNull(response);
            assertEquals("Test Trip", response.getTitle());
        }

        @Test
        @DisplayName("T-013: Should reject non-member")
        void getTrip_asNonMember_shouldThrowForbiddenException() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test Trip")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(UUID.randomUUID())
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canView(tripId, testUser.getId())).thenReturn(false);

            assertThrows(ForbiddenException.class,
                    () -> tripService.getTrip(tripId, testUser.getId()));
        }

        @Test
        @DisplayName("T-014: Should return 404 for non-existent trip")
        void getTrip_nonExistent_shouldThrowNotFoundException() {
            when(tripRepository.findById(tripId)).thenReturn(Optional.empty());

            ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                    () -> tripService.getTrip(tripId, testUser.getId()));

            assertEquals("TRIP_NOT_FOUND", exception.getErrorCode());
        }
    }

    @Nested
    @DisplayName("Update Trip")
    class UpdateTrip {

        @Test
        @DisplayName("T-020: Owner can update trip")
        void updateTrip_asOwner_shouldUpdateTrip() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Old Title")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(testUser.getId())
                    .build();

            UpdateTripRequest request = UpdateTripRequest.builder()
                    .title("New Title")
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(true);
            when(tripRepository.save(any(Trip.class))).thenReturn(trip);
            when(tripMemberRepository.countByTripId(tripId)).thenReturn(1L);

            TripResponse response = tripService.updateTrip(tripId, request, testUser.getId());

            assertEquals("New Title", response.getTitle());
            Announced.changed(events, tripId, TripArea.TRIP);
        }

        @Test
        @DisplayName("T-021: Editor cannot update basic info")
        void updateTrip_asEditor_shouldThrowForbiddenException() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(UUID.randomUUID())
                    .build();

            UpdateTripRequest request = UpdateTripRequest.builder()
                    .title("New Title")
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(false);

            assertThrows(ForbiddenException.class,
                    () -> tripService.updateTrip(tripId, request, testUser.getId()));
            Announced.nothing(events);
        }
    }

    @Nested
    @DisplayName("getUserTrips: the trips on someone's list")
    class UserTrips {

        private final Pageable firstPage = PageRequest.of(0, 10);

        private Trip trip(UUID id, String title) {
            return Trip.builder().id(id).title(title).startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5)).ownerId(testUser.getId()).build();
        }

        @Test
        @DisplayName("each trip carries its members with an account, their number, and the role of the one asking")
        void membersAndRole() {
            UUID other = UUID.randomUUID();
            UUID mikaId = UUID.randomUUID();
            UUID goneId = UUID.randomUUID();
            when(tripRepository.findTripsByMemberId(testUser.getId(), firstPage))
                    .thenReturn(new PageImpl<>(List.of(trip(tripId, "東京"), trip(other, "大阪")), firstPage, 2));
            when(tripMemberRepository.findByTripIdIn(List.of(tripId, other))).thenReturn(List.of(
                    TripMember.builder().tripId(tripId).userId(testUser.getId()).role(Role.OWNER).build(),
                    TripMember.builder().tripId(tripId).userId(mikaId).role(Role.EDITOR).build(),
                    TripMember.builder().tripId(other).userId(testUser.getId()).role(Role.VIEWER).build(),
                    TripMember.builder().tripId(other).userId(goneId).role(Role.OWNER).build()));
            when(userRepository.findAllById(Set.of(testUser.getId(), mikaId, goneId)))
                    .thenReturn(List.of(testUser, TestUsers.user(mikaId, "美香")));

            Page<TripResponse> page = tripService.getUserTrips(testUser.getId(), firstPage);

            TripResponse tokyo = page.getContent().get(0);
            assertEquals(2, tokyo.getMemberCount());
            assertEquals(Role.OWNER, tokyo.getCurrentUserRole());
            assertEquals(List.of("Test User", "美香"),
                    tokyo.getMembers().stream().map(TripResponse.MemberSummary::getNickname).toList());
            TripResponse osaka = page.getContent().get(1);
            assertEquals(Role.VIEWER, osaka.getCurrentUserRole());
            // a member whose account is gone still counts, under the name for an unknown person
            assertEquals(List.of("Test User", com.wego.domain.TripConstants.UNKNOWN_USER_NAME),
                    osaka.getMembers().stream().map(TripResponse.MemberSummary::getNickname).toList());
            // the list does not go looking for the people added by name only
            verifyNoInteractions(ghostMemberRepository);
        }

        @Test
        @DisplayName("no trips - an empty page, and nobody is looked up")
        void none() {
            when(tripRepository.findTripsByMemberId(testUser.getId(), firstPage)).thenReturn(Page.empty(firstPage));

            assertTrue(tripService.getUserTrips(testUser.getId(), firstPage).isEmpty());
            verifyNoInteractions(tripMemberRepository, userRepository);
        }
    }

    @Nested
    @DisplayName("updateTrip: the cover")
    class UpdateCover {

        private Trip tripWithCover(String cover) {
            Trip trip = Trip.builder().id(tripId).title("Test").startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5)).ownerId(testUser.getId()).coverImageUrl(cover).build();
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(true);
            when(tripRepository.save(any(Trip.class))).thenAnswer(invocation -> invocation.getArgument(0));
            return trip;
        }

        @Test
        @DisplayName("a new cover - it is the trip's, and the one it replaces is removed after the commit")
        void replaced() {
            Trip trip = tripWithCover("https://files.example/old.png");

            tripService.updateTrip(tripId, UpdateTripRequest.builder().coverImageUrl("https://files.example/new.png").build(),
                    testUser.getId());

            assertEquals("https://files.example/new.png", trip.getCoverImageUrl());
            verify(coverImages).removeAfterCommit(tripId, "https://files.example/old.png");
        }

        @Test
        @DisplayName("no cover in the request, or the one it already has - the cover stays and nothing is removed")
        void kept() {
            Trip trip = tripWithCover("https://files.example/old.png");

            tripService.updateTrip(tripId, UpdateTripRequest.builder().title("改名").build(), testUser.getId());
            tripService.updateTrip(tripId, UpdateTripRequest.builder().coverImageUrl("https://files.example/old.png").build(),
                    testUser.getId());

            assertEquals("https://files.example/old.png", trip.getCoverImageUrl());
            verifyNoInteractions(coverImages);
        }
    }

    @Nested
    @DisplayName("Delete Trip")
    class DeleteTrip {

        @Test
        @DisplayName("T-030: Owner can delete trip")
        void deleteTrip_asOwner_shouldDeleteTrip() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(testUser.getId())
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(true);

            tripService.deleteTrip(tripId, testUser.getId());

            verify(tripMemberRepository).deleteByTripId(tripId);
            verify(paymentRepository).deleteByTripId(tripId);
            verify(personalExpenseRepository).deleteByTripId(tripId);
            verify(tripRepository).delete(trip);
            Announced.changed(events, tripId, TripArea.TRIP);
        }

        @Test
        @DisplayName("the trip's files are left to StorageCleanup (after the commit), not removed inside the transaction")
        void deleteTrip_filesAreRemovedAfterTheCommit() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(testUser.getId())
                    .coverImageUrl("https://x.supabase.co/storage/v1/object/public/covers/covers/" + tripId + "/cover.jpg")
                    .build();
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(true);
            when(supabaseProperties.getStorageBucket()).thenReturn("documents");
            when(documentRepository.findByTripIdOrderByCreatedAtDesc(tripId))
                    .thenReturn(List.of(Document.builder().tripId(tripId).fileName("ticket.pdf").build()));

            tripService.deleteTrip(tripId, testUser.getId());

            verify(storageCleanup).removeAfterCommit("documents", List.of(tripId + "/ticket.pdf"), tripId);
            verify(coverImages).removeAfterCommit(tripId, trip.getCoverImageUrl());
        }

        @Test
        @DisplayName("T-031: Editor cannot delete trip")
        void deleteTrip_asEditor_shouldThrowForbiddenException() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(UUID.randomUUID())
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(false);

            assertThrows(ForbiddenException.class,
                    () -> tripService.deleteTrip(tripId, testUser.getId()));
            Announced.nothing(events);
        }
    }

    @Nested
    @DisplayName("Member Management")
    class MemberManagement {

        @Test
        @DisplayName("T-045: Should reject adding duplicate member")
        void addMember_duplicate_shouldThrowValidationException() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(UUID.randomUUID())
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(tripMemberRepository.existsByTripIdAndUserId(tripId, testUser.getId())).thenReturn(true);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> tripService.addMember(tripId, testUser.getId(), Role.EDITOR));

            assertEquals("DUPLICATE_MEMBER", exception.getErrorCode());
            Announced.nothing(events);
        }

        @Test
        @DisplayName("T-046: Should reject when member limit exceeded")
        void addMember_limitExceeded_shouldThrowValidationException() {
            Trip trip = Trip.builder()
                    .id(tripId)
                    .title("Test")
                    .startDate(LocalDate.now().plusDays(1))
                    .endDate(LocalDate.now().plusDays(5))
                    .ownerId(UUID.randomUUID())
                    .build();

            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(tripMemberRepository.existsByTripIdAndUserId(tripId, testUser.getId())).thenReturn(false);
            when(tripMemberRepository.countByTripId(tripId)).thenReturn(10L);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> tripService.addMember(tripId, testUser.getId(), Role.EDITOR));

            assertEquals("MEMBER_LIMIT_EXCEEDED", exception.getErrorCode());
        }

        @Test
        @DisplayName("T-047: Owner can remove member")
        void removeMember_asOwner_shouldRemoveMember() {
            UUID targetUserId = UUID.randomUUID();
            TripMember member = TripMember.builder()
                    .tripId(tripId)
                    .userId(targetUserId)
                    .role(Role.EDITOR)
                    .build();

            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(true);
            when(tripMemberRepository.findByTripIdAndUserId(tripId, targetUserId))
                    .thenReturn(Optional.of(member));

            tripService.removeMember(tripId, targetUserId, testUser.getId());

            verify(tripMemberRepository).delete(member);
            Announced.changed(events, tripId, TripArea.MEMBERS);
            // The next check of what this person may do asks the database again
            verify(permissionChecker).forget(tripId, targetUserId);
        }

        @Test
        @DisplayName("T-048: Editor cannot remove member")
        void removeMember_asEditor_shouldThrowForbiddenException() {
            UUID targetUserId = UUID.randomUUID();
            TripMember targetMember = TripMember.builder()
                    .tripId(tripId)
                    .userId(targetUserId)
                    .role(Role.EDITOR)
                    .build();
            when(tripMemberRepository.findByTripIdAndUserId(tripId, targetUserId))
                    .thenReturn(Optional.of(targetMember));
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(false);

            assertThrows(ForbiddenException.class,
                    () -> tripService.removeMember(tripId, targetUserId, testUser.getId()));
            Announced.nothing(events);
        }

        @Test
        @DisplayName("T-049: Owner can change member role")
        void changeMemberRole_asOwner_shouldChangeRole() {
            UUID targetUserId = UUID.randomUUID();
            TripMember member = TripMember.builder()
                    .tripId(tripId)
                    .userId(targetUserId)
                    .role(Role.EDITOR)
                    .build();

            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(true);
            when(tripMemberRepository.findByTripIdAndUserId(tripId, targetUserId))
                    .thenReturn(Optional.of(member));
            when(tripMemberRepository.save(any(TripMember.class))).thenReturn(member);

            tripService.changeMemberRole(tripId, targetUserId, Role.VIEWER, testUser.getId());

            assertEquals(Role.VIEWER, member.getRole());
            verify(tripMemberRepository).save(member);
            Announced.changed(events, tripId, TripArea.MEMBERS);
            // The next check of what this person may do asks the database again
            verify(permissionChecker).forget(tripId, targetUserId);
        }

        @Test
        @DisplayName("T-050: Cannot change role to OWNER")
        void changeMemberRole_toOwner_shouldThrowValidationException() {
            when(permissionChecker.canManageMembers(tripId, testUser.getId())).thenReturn(true);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> tripService.changeMemberRole(tripId, UUID.randomUUID(), Role.OWNER, testUser.getId()));

            assertEquals("INVALID_ROLE_CHANGE", exception.getErrorCode());
            Announced.nothing(events);
        }
    }
}
