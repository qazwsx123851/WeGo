package com.wego.service;

import com.wego.config.SupabaseProperties;
import com.wego.domain.TripConstants;
import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.request.CreateTripRequest;
import com.wego.dto.request.UpdateTripRequest;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service for trip-related business logic.
 *
 * @contract
 *   - All methods that modify data are transactional
 *   - Permission checks are performed before modifications
 *   - Cascading deletes handled for trip-related entities
 *
 * @see Trip
 * @see TripMember
 * @see PermissionChecker
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TripService {

    private static final int MAX_MEMBERS_PER_TRIP = com.wego.domain.TripConstants.MAX_MEMBERS_PER_TRIP;

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;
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
    private final PermissionChecker permissionChecker;
    private final StorageCleanup storageCleanup;
    private final CoverImageService coverImages;
    private final SupabaseProperties supabaseProperties;
    private final ApplicationEventPublisher events;

    /**
     * Creates a new trip and sets the creator as owner.
     *
     * @contract
     *   - pre: request != null, user != null
     *   - pre: request.endDate >= request.startDate
     *   - post: Trip is persisted, TripMember with OWNER role is created
     *
     * @param request The trip creation request
     * @param user The creating user (will become owner)
     * @return The created trip response
     * @throws ValidationException if validation fails
     */
    @Transactional
    public TripResponse createTrip(CreateTripRequest request, User user) {
        validateTripDates(request.getStartDate(), request.getEndDate());

        Trip trip = Trip.builder()
                .title(request.getTitle())
                .description(request.getDescription())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .baseCurrency(request.getBaseCurrency() != null ? request.getBaseCurrency() : "TWD")
                .coverImageUrl(request.getCoverImageUrl())
                .ownerId(user.getId())
                .build();

        trip = tripRepository.save(trip);
        log.info("Created trip: {} by user: {}", trip.getId(), user.getId());

        // Create owner membership
        TripMember ownerMember = TripMember.builder()
                .tripId(trip.getId())
                .userId(user.getId())
                .role(Role.OWNER)
                .build();

        tripMemberRepository.save(ownerMember);
        log.debug("Created owner membership for trip: {}", trip.getId());

        TripResponse response = TripResponse.fromEntity(trip);
        response.setMemberCount(1);
        response.setCurrentUserRole(Role.OWNER);

        return response;
    }

    /**
     * Gets a trip by ID with permission check.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: Returns trip if user is a member
     *
     * @param tripId The trip ID
     * @param userId The requesting user ID
     * @return The trip response
     * @throws ResourceNotFoundException if trip not found
     * @throws ForbiddenException if user is not a member
     */
    @Transactional(readOnly = true)
    public TripResponse getTrip(UUID tripId, UUID userId) {
        Trip trip = findTripById(tripId);

        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("您沒有權限查看此行程");
        }

        TripResponse response = TripResponse.fromEntity(trip);
        response.setMemberCount((int) tripMemberRepository.countByTripId(tripId));
        response.setCurrentUserRole(permissionChecker.getRole(tripId, userId).orElse(null));
        response.setMembers(getMemberSummaries(tripId));

        return response;
    }

    /**
     * Gets all trips for a user (as member).
     *
     * @contract
     *   - pre: userId != null, pageable != null
     *   - post: Returns paginated list of trips
     *
     * @param userId The user ID
     * @param pageable Pagination parameters
     * @return Page of trip responses
     */
    @Transactional(readOnly = true)
    public Page<TripResponse> getUserTrips(UUID userId, Pageable pageable) {
        Page<Trip> tripPage = tripRepository.findTripsByMemberId(userId, pageable);

        List<UUID> tripIds = tripPage.getContent().stream()
                .map(Trip::getId)
                .toList();

        if (tripIds.isEmpty()) {
            return tripPage.map(TripResponse::fromEntity);
        }

        // Batch load all members for all trips (1 query instead of N)
        Map<UUID, List<TripMember>> membersByTripId = tripMemberRepository.findByTripIdIn(tripIds)
                .stream()
                .collect(Collectors.groupingBy(TripMember::getTripId));

        // Batch load all users referenced by members (1 query instead of N)
        Set<UUID> allUserIds = membersByTripId.values().stream()
                .flatMap(List::stream)
                .map(TripMember::getUserId)
                .collect(Collectors.toSet());
        Map<UUID, User> userMap = userRepository.findAllById(allUserIds).stream()
                .collect(Collectors.toMap(User::getId, java.util.function.Function.identity(), (a, b) -> a));

        return tripPage.map(trip -> {
            TripResponse response = TripResponse.fromEntity(trip);
            List<TripMember> tripMembers = membersByTripId.getOrDefault(trip.getId(), List.of());

            // The people with an account; the ones added by name only appear inside the trip
            List<TripResponse.MemberSummary> memberSummaries = tripMembers.stream()
                    .map(member -> summaryOf(member, userMap.get(member.getUserId())))
                    .toList();

            response.setMembers(memberSummaries);
            response.setMemberCount(memberSummaries.size());

            // Get role from batch-loaded data (no extra query)
            Role currentUserRole = tripMembers.stream()
                    .filter(m -> m.getUserId().equals(userId))
                    .map(TripMember::getRole)
                    .findFirst()
                    .orElse(null);
            response.setCurrentUserRole(currentUserRole);

            return response;
        });
    }

    /**
     * Updates a trip (owner only for basic info).
     *
     * @contract
     *   - pre: tripId != null, request != null, userId != null
     *   - pre: user must be OWNER
     *   - post: Trip is updated; a field the request leaves out stays as it is
     *   - post: a new cover replaces the old one, whose file is removed after the commit
     *
     * @param tripId The trip ID
     * @param request The update request
     * @param userId The requesting user ID
     * @return The updated trip response
     * @throws ResourceNotFoundException if trip not found
     * @throws ForbiddenException if user is not owner
     * @throws ValidationException if validation fails
     */
    @Transactional
    public TripResponse updateTrip(UUID tripId, UpdateTripRequest request, UUID userId) {
        Trip trip = findTripById(tripId);

        if (!permissionChecker.canDelete(tripId, userId)) { // Only owner can update basic info
            throw new ForbiddenException("只有行程建立者可以修改基本資訊");
        }

        // Validate dates if either is being updated
        LocalDate newStartDate = request.getStartDate() != null ? request.getStartDate() : trip.getStartDate();
        LocalDate newEndDate = request.getEndDate() != null ? request.getEndDate() : trip.getEndDate();
        validateTripDates(newStartDate, newEndDate);

        // Update fields
        if (request.getTitle() != null) {
            trip.setTitle(request.getTitle());
        }
        if (request.getDescription() != null) {
            trip.setDescription(request.getDescription());
        }
        if (request.getStartDate() != null) {
            trip.setStartDate(request.getStartDate());
        }
        if (request.getEndDate() != null) {
            trip.setEndDate(request.getEndDate());
        }
        if (request.getBaseCurrency() != null) {
            trip.setBaseCurrency(request.getBaseCurrency());
        }
        if (request.getCoverImageUrl() != null && !request.getCoverImageUrl().equals(trip.getCoverImageUrl())) {
            // The cover it had goes once the new one is the trip's for good
            coverImages.removeAfterCommit(tripId, trip.getCoverImageUrl());
            trip.setCoverImageUrl(request.getCoverImageUrl());
        }

        trip = tripRepository.save(trip);
        log.info("Updated trip: {} by user: {}", tripId, userId);
        events.publishEvent(new TripChanged(tripId, TripArea.TRIP, userId));

        TripResponse response = TripResponse.fromEntity(trip);
        response.setMemberCount((int) tripMemberRepository.countByTripId(tripId));
        response.setCurrentUserRole(Role.OWNER);

        return response;
    }

    /**
     * Deletes a trip (owner only).
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: user must be OWNER
     *   - post: Trip and all related entities are deleted
     *   - post: its files are removed after the commit (StorageCleanup); when the
     *           transaction rolls back they stay
     *
     * @param tripId The trip ID
     * @param userId The requesting user ID
     * @throws ResourceNotFoundException if trip not found
     * @throws ForbiddenException if user is not owner
     */
    @Transactional
    public void deleteTrip(UUID tripId, UUID userId) {
        Trip trip = findTripById(tripId);

        if (!permissionChecker.canDelete(tripId, userId)) {
            throw new ForbiddenException("只有行程建立者可以刪除行程");
        }

        // Delete related entities (in proper order for FK constraints)
        // 1. ExpenseSplits first (depends on Expenses)
        expenseSplitRepository.deleteByTripId(tripId);

        // 2. Expenses (depends on Trip)
        expenseRepository.deleteByTripId(tripId);

        // 2b. Payments between the trip's people
        paymentRepository.deleteByTripId(tripId);

        // 2c. What each person spent on their own (no table refers to these)
        personalExpenseRepository.deleteByTripId(tripId);

        // 3. Documents: collect storage paths, then delete DB records
        List<String> storagePaths = new ArrayList<>();
        documentRepository.findByTripIdOrderByCreatedAtDesc(tripId).forEach(doc ->
            storagePaths.add(tripId + "/" + doc.getFileName())
        );
        documentRepository.deleteByTripId(tripId);

        // 4. Activities (depends on Trip)
        activityRepository.deleteByTripId(tripId);

        // 5. Todos (depends on Trip)
        todoRepository.deleteByTripId(tripId);

        // 6. InviteLinks (depends on Trip)
        inviteLinkRepository.deleteByTripId(tripId);
        shareLinkRepository.deleteByTripId(tripId);

        // 6.5 GhostMembers (depends on Trip)
        ghostMemberRepository.deleteByTripId(tripId);

        // 7. TripMembers (depends on Trip)
        tripMemberRepository.deleteByTripId(tripId);

        // 8. Collect cover image path for async deletion
        String coverImageUrl = trip.getCoverImageUrl();

        // 9. Finally delete the Trip itself
        tripRepository.delete(trip);

        // 10. The files go once this transaction has committed, off this thread
        storageCleanup.removeAfterCommit(supabaseProperties.getStorageBucket(), storagePaths, tripId);
        coverImages.removeAfterCommit(tripId, coverImageUrl);

        log.info("Deleted trip and all related data: {} by user: {}", tripId, userId);
        events.publishEvent(new TripChanged(tripId, TripArea.TRIP, userId));
    }

    /**
     * Gets members of a trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: Returns list of members if user can view
     *
     * @param tripId The trip ID
     * @param userId The requesting user ID
     * @return List of member summaries
     * @throws ForbiddenException if user cannot view
     */
    @Transactional(readOnly = true)
    public List<TripResponse.MemberSummary> getTripMembers(UUID tripId, UUID userId) {
        if (!permissionChecker.canView(tripId, userId)) {
            throw new ForbiddenException("您沒有權限查看此行程");
        }

        return getMemberSummaries(tripId);
    }

    /**
     * Changes a member's role (owner only).
     *
     * @contract
     *   - pre: tripId != null, targetUserId != null, newRole != null, requesterId != null
     *   - pre: requester must be OWNER
     *   - pre: newRole != OWNER (use transferOwnership instead)
     *   - post: Member's role is updated
     *
     * @param tripId The trip ID
     * @param targetUserId The target member's user ID
     * @param newRole The new role
     * @param requesterId The requesting user ID
     * @throws ForbiddenException if requester is not owner
     * @throws ValidationException if trying to assign OWNER role
     */
    @Transactional
    public void changeMemberRole(UUID tripId, UUID targetUserId, Role newRole, UUID requesterId) {
        if (!permissionChecker.canManageMembers(tripId, requesterId)) {
            throw new ForbiddenException("只有行程建立者可以變更成員角色");
        }

        if (newRole == Role.OWNER) {
            throw new ValidationException("INVALID_ROLE_CHANGE", "無法將角色變更為 OWNER，請使用轉移所有權功能");
        }

        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, targetUserId)
                .orElseThrow(() -> ResourceNotFoundException.withCode("MEMBER_NOT_FOUND", "找不到此成員"));

        if (member.getRole() == Role.OWNER) {
            throw new ValidationException("INVALID_ROLE_CHANGE", "無法變更行程建立者的角色");
        }

        member.setRole(newRole);
        tripMemberRepository.save(member);
        permissionChecker.forget(tripId, targetUserId);

        log.info("Changed role of user: {} to: {} in trip: {} by: {}",
                targetUserId, newRole, tripId, requesterId);
        events.publishEvent(new TripChanged(tripId, TripArea.MEMBERS, requesterId));
    }

    /**
     * Removes a member from a trip (owner only).
     *
     * @contract
     *   - pre: tripId != null, targetUserId != null, requesterId != null
     *   - pre: requester must be OWNER
     *   - pre: target cannot be OWNER
     *   - post: Member is removed
     *
     * @param tripId The trip ID
     * @param targetUserId The target member's user ID
     * @param requesterId The requesting user ID
     * @throws ForbiddenException if requester is not owner or target is owner
     */
    @Transactional
    public void removeMember(UUID tripId, UUID targetUserId, UUID requesterId) {
        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, targetUserId)
                .orElseThrow(() -> ResourceNotFoundException.withCode("MEMBER_NOT_FOUND", "找不到此成員"));

        if (member.getRole() == Role.OWNER) {
            throw new ForbiddenException("無法移除行程建立者");
        }

        if (targetUserId.equals(requesterId)) {
            // Self-removal (leaving the trip) - any non-owner can leave
            tripMemberRepository.delete(member);
            log.info("User {} left trip {}", targetUserId, tripId);
        } else {
            // Removing another member - requires manage permission
            if (!permissionChecker.canManageMembers(tripId, requesterId)) {
                throw new ForbiddenException("只有行程建立者可以移除成員");
            }
            tripMemberRepository.delete(member);
            log.info("Removed user: {} from trip: {} by: {}", targetUserId, tripId, requesterId);
        }
        permissionChecker.forget(tripId, targetUserId);
        events.publishEvent(new TripChanged(tripId, TripArea.MEMBERS, requesterId));
    }

    /**
     * Adds a member to a trip with specified role.
     *
     * @contract
     *   - pre: tripId != null, userId != null, role != null
     *   - pre: role != OWNER
     *   - pre: trip must exist and not be at member limit
     *   - post: New member is added
     *
     * @param tripId The trip ID
     * @param userId The user ID to add
     * @param role The role to assign
     * @throws ValidationException if already a member or limit exceeded
     */
    @Transactional
    public void addMember(UUID tripId, UUID userId, Role role) {
        findTripById(tripId); // Verify trip exists

        if (tripMemberRepository.existsByTripIdAndUserId(tripId, userId)) {
            throw new ValidationException("DUPLICATE_MEMBER", "已是行程成員");
        }

        long currentCount = tripMemberRepository.countByTripId(tripId)
                + ghostMemberRepository.countByTripIdAndMergedToUserIdIsNull(tripId);
        if (currentCount >= MAX_MEMBERS_PER_TRIP) {
            throw new ValidationException("MEMBER_LIMIT_EXCEEDED", "行程成員已達上限（" + MAX_MEMBERS_PER_TRIP + "人）");
        }

        TripMember member = TripMember.builder()
                .tripId(tripId)
                .userId(userId)
                .role(role)
                .build();

        tripMemberRepository.save(member);

        log.info("Added user: {} to trip: {} with role: {}", userId, tripId, role);
        permissionChecker.forget(tripId, userId);
        events.publishEvent(new TripChanged(tripId, TripArea.MEMBERS, userId));
    }

    /**
     * A member as the pages show them.
     *
     * @contract
     *   - pre: member != null; user may be null (the account is gone)
     *   - post: the user's name and picture, or the name for an unknown person and no picture
     */
    private static TripResponse.MemberSummary summaryOf(TripMember member, User user) {
        return TripResponse.MemberSummary.builder()
                .userId(member.getUserId())
                .nickname(user != null ? user.getNickname() : TripConstants.UNKNOWN_USER_NAME)
                .avatarUrl(user != null ? user.getAvatarUrl() : null)
                .role(member.getRole())
                .isGhost(false)
                .build();
    }

    /**
     * Gets the member count for a trip.
     *
     * @param tripId The trip ID
     * @return The number of members
     */
    public int getMemberCount(UUID tripId) {
        long real = tripMemberRepository.countByTripId(tripId);
        long ghost = ghostMemberRepository.countByTripIdAndMergedToUserIdIsNull(tripId);
        return (int) (real + ghost);
    }

    // Private helper methods

    private Trip findTripById(UUID tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> ResourceNotFoundException.withCode("TRIP_NOT_FOUND", "行程不存在"));
    }

    private void validateTripDates(LocalDate startDate, LocalDate endDate) {
        if (endDate.isBefore(startDate)) {
            throw new ValidationException("INVALID_DATE_RANGE", "結束日期不可早於開始日期");
        }
    }


    private List<TripResponse.MemberSummary> getMemberSummaries(UUID tripId) {
        List<TripMember> members = tripMemberRepository.findByTripId(tripId);

        List<UUID> userIds = members.stream()
                .map(TripMember::getUserId)
                .toList();
        Map<UUID, User> userMap = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, java.util.function.Function.identity()));

        List<TripResponse.MemberSummary> summaries = members.stream()
                .map(member -> summaryOf(member, userMap.get(member.getUserId())))
                .collect(Collectors.toCollection(ArrayList::new));

        // Append active ghost members
        ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(tripId)
                .forEach(ghost -> summaries.add(TripResponse.MemberSummary.builder()
                        .userId(ghost.getId())
                        .nickname(ghost.getDisplayName())
                        .avatarUrl(null)
                        .role(null)
                        .isGhost(true)
                        .build()));

        return summaries;
    }

    // ===== Cover Image Upload Methods =====
}
