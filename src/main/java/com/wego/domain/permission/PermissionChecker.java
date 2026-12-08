package com.wego.domain.permission;

import com.wego.entity.Role;
import com.wego.entity.TripMember;
import com.wego.repository.ShareLinkRepository;
import com.wego.repository.TripMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;
import java.util.UUID;

/**
 * Domain service for checking user permissions on trips.
 *
 * Centralizes all permission logic to ensure consistent authorization
 * across the application. All permission checks delegate to Role methods.
 *
 * Uses a short-lived Caffeine cache (5s TTL) to deduplicate repeated
 * permission lookups within the same request. This eliminates 3+ redundant
 * DB queries per page load. What is remembered is forgotten when a person's
 * place in a trip changes (#forget).
 *
 * Someone reading a trip through its share link (ShareLink) is not a member, and is
 * known here by the link's id: they may view, as a VIEWER, for as long as the link exists,
 * and nothing else. Only {@link #canView} and {@link #getRole} know about them; every
 * other check is about members.
 *
 * @contract
 *   - All methods return false for non-members, except canView for a share link's reader
 *   - Permission hierarchy: OWNER > EDITOR > VIEWER
 *   - Thread-safe (stateless + cache)
 *
 * @see Role
 * @see TripMember
 * @see com.wego.entity.ShareLink
 */
@Component
@RequiredArgsConstructor
public class PermissionChecker {

    private static final String CACHE_NAME = "permission-check";

    private final TripMemberRepository tripMemberRepository;
    private final ShareLinkRepository shareLinkRepository;
    private final CacheManager cacheManager;

    /**
     * Checks if a user can edit trip content (activities, expenses, etc.).
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: returns true for OWNER and EDITOR roles
     *   - calledBy: ActivityService, ExpenseService, DocumentService
     *
     * @param tripId The trip ID
     * @param userId The user ID
     * @return true if user can edit
     */
    public boolean canEdit(UUID tripId, UUID userId) {
        return getMember(tripId, userId)
                .map(TripMember::canEdit)
                .orElse(false);
    }

    /**
     * Checks if a user can delete the trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: returns true only for OWNER role
     *   - calledBy: TripService#deleteTrip
     *
     * @param tripId The trip ID
     * @param userId The user ID
     * @return true if user can delete
     */
    public boolean canDelete(UUID tripId, UUID userId) {
        return getMember(tripId, userId)
                .map(TripMember::canDelete)
                .orElse(false);
    }

    /**
     * Checks if a user can manage members (add, remove, change roles).
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: returns true only for OWNER role
     *   - calledBy: TripService#addMember, TripService#removeMember
     *
     * @param tripId The trip ID
     * @param userId The user ID
     * @return true if user can manage members
     */
    public boolean canManageMembers(UUID tripId, UUID userId) {
        return getMember(tripId, userId)
                .map(TripMember::canManageMembers)
                .orElse(false);
    }

    /**
     * Checks if a user can generate invite links.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: returns true for OWNER and EDITOR roles
     *   - calledBy: InviteLinkService#createInviteLink
     *
     * @param tripId The trip ID
     * @param userId The user ID
     * @return true if user can invite
     */
    public boolean canInvite(UUID tripId, UUID userId) {
        return getMember(tripId, userId)
                .map(TripMember::canInvite)
                .orElse(false);
    }

    /**
     * Checks if a user can view trip content.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: returns true for any member (OWNER, EDITOR, VIEWER)
     *   - post: returns true when userId is the id of the trip's share link: whoever reads
     *           through the link
     *   - calledBy: TripService#getTrip, all read operations
     *
     * @param tripId The trip ID
     * @param userId The user ID, or the id of the share link someone reads through
     * @return true if user can view
     */
    public boolean canView(UUID tripId, UUID userId) {
        return getMember(tripId, userId).isPresent() || isShareViewer(tripId, userId);
    }

    /**
     * Checks if an id is that of the link the trip is shared with, which is how someone
     * reading through the link is known (ShareViewerPrincipal).
     *
     * @contract
     *   - pre: tripId != null, viewerId != null
     *   - post: true while the trip is shared with the link whose id is viewerId; false
     *           once sharing was stopped, and for any member's id
     *   - calledBy: #canView, #getRole, ShareViewerFilter
     *
     * @param tripId The trip ID
     * @param viewerId The share link's id
     * @return true if the trip can be read through that link
     */
    public boolean isShareViewer(UUID tripId, UUID viewerId) {
        String cacheKey = shareKeyOf(tripId, viewerId);
        Cache cache = cacheManager.getCache(CACHE_NAME);
        if (cache != null) {
            Cache.ValueWrapper cached = cache.get(cacheKey);
            if (cached != null && cached.get() instanceof Boolean answer) {
                return answer;
            }
        }
        boolean shared = shareLinkRepository.existsByIdAndTripId(viewerId, tripId);
        if (cache != null) {
            cache.put(cacheKey, shared);
        }
        return shared;
    }

    /**
     * Checks if a user is a member of a trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: returns true if membership exists
     *
     * @param tripId The trip ID
     * @param userId The user ID
     * @return true if user is a member
     */
    public boolean isMember(UUID tripId, UUID userId) {
        return getMember(tripId, userId).isPresent();
    }

    /**
     * Gets the role of a user in a trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: returns Optional containing role if member, VIEWER for whoever reads through
     *           the trip's share link, empty otherwise
     *
     * @param tripId The trip ID
     * @param userId The user ID
     * @return Optional containing the role if found
     */
    public Optional<Role> getRole(UUID tripId, UUID userId) {
        Optional<Role> role = getMember(tripId, userId).map(TripMember::getRole);
        if (role.isEmpty() && isShareViewer(tripId, userId)) {
            return Optional.of(Role.VIEWER);
        }
        return role;
    }

    /**
     * Forgets what is remembered about a person's place in a trip. Called when that place
     * changes (they join, leave, are taken out, get another role; a share link is made or
     * taken back), so the next check asks the database: without it, someone taken out of a
     * trip could go on reading it for as long as the answer is kept.
     *
     * Forgotten now, and again once the transaction this is called in has committed: a
     * check made in between would have remembered the old answer.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: the next check for this person and trip reads the membership again
     *   - calledBy: TripService#addMember, #changeMemberRole, #removeMember,
     *               ShareLinkService#start, #stop
     *
     * @param tripId The trip ID
     * @param userId The person whose place changed, or the share link's id
     */
    public void forget(UUID tripId, UUID userId) {
        String cacheKey = keyOf(tripId, userId);
        String shareKey = shareKeyOf(tripId, userId);
        evict(cacheKey, shareKey);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict(cacheKey, shareKey);
                }
            });
        }
    }

    private void evict(String... cacheKeys) {
        Cache cache = cacheManager.getCache(CACHE_NAME);
        if (cache != null) {
            for (String cacheKey : cacheKeys) {
                cache.evict(cacheKey);
            }
        }
    }

    private static String keyOf(UUID tripId, UUID userId) {
        return tripId.toString() + ":" + userId.toString();
    }

    private static String shareKeyOf(UUID tripId, UUID viewerId) {
        return "share:" + keyOf(tripId, viewerId);
    }

    /**
     * Gets the membership for a user in a trip, with short-lived caching.
     *
     * @param tripId The trip ID
     * @param userId The user ID
     * @return Optional containing the membership if found
     */
    @SuppressWarnings("unchecked")
    private Optional<TripMember> getMember(UUID tripId, UUID userId) {
        String cacheKey = keyOf(tripId, userId);

        Cache cache = cacheManager.getCache(CACHE_NAME);
        if (cache != null) {
            Cache.ValueWrapper cached = cache.get(cacheKey);
            if (cached != null) {
                return (Optional<TripMember>) cached.get();
            }
        }

        Optional<TripMember> result = tripMemberRepository.findByTripIdAndUserId(tripId, userId);

        if (cache != null) {
            cache.put(cacheKey, result);
        }

        return result;
    }
}
