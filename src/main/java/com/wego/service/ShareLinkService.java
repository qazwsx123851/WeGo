package com.wego.service;

import com.wego.domain.permission.PermissionChecker;
import com.wego.entity.ShareLink;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.repository.ShareLinkRepository;
import com.wego.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Sharing a trip with a link: whoever holds the link reads everything in the trip without
 * signing in, and can change nothing (ADR-011).
 *
 * This is not inviting (InviteLinkService): nobody becomes a member. The link has no end
 * date; it works until sharing is stopped.
 *
 * @contract
 *   - invariant: a trip has at most one link
 *   - invariant: only someone who may invite (owner, editor) starts sharing, stops it, or
 *                is told the link: the link is the whole key to the trip's content
 *
 * @see ShareLink
 * @see PermissionChecker#isShareViewer
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ShareLinkService {

    /** Where a share link leads; the token follows. */
    public static final String PATH = "/share/";

    private final ShareLinkRepository shareLinkRepository;
    private final TripRepository tripRepository;
    private final PermissionChecker permissionChecker;
    private final ApplicationEventPublisher events;

    @Value("${wego.base-url}")
    private String baseUrl;

    /**
     * What opening a link gives: which link, and which trip it shows.
     *
     * @param linkId the link's id, which is also who the reader is while reading
     * @param tripId the trip
     * @param member whoever opened it is a member of the trip already, and needs no link
     */
    public record Opened(UUID linkId, UUID tripId, boolean member) {}

    /**
     * Shares the trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: the user may invite (owner or editor)
     *   - post: the trip has a link; one that was already there is kept
     *   - post: returns the address to send
     *   - calls: ShareLinkRepository#save
     *   - calledBy: MemberWebController#share
     *
     * @param tripId The trip ID
     * @param userId Who shares it
     * @return The link's address
     * @throws ResourceNotFoundException if the trip does not exist
     * @throws ForbiddenException if the user may not share the trip
     */
    @Transactional
    public String start(UUID tripId, UUID userId) {
        if (!tripRepository.existsById(tripId)) {
            throw ResourceNotFoundException.withCode("TRIP_NOT_FOUND", "行程不存在");
        }
        mayShare(tripId, userId);

        Optional<ShareLink> existing = shareLinkRepository.findByTripId(tripId);
        if (existing.isPresent()) {
            return addressOf(existing.get());
        }
        ShareLink link = shareLinkRepository.save(ShareLink.builder()
                .tripId(tripId)
                .createdBy(userId)
                .build());
        log.info("Trip {} is shared with link {} by user {}", tripId, link.getId(), userId);
        permissionChecker.forget(tripId, link.getId());
        events.publishEvent(new TripChanged(tripId, TripArea.MEMBERS, userId));
        return addressOf(link);
    }

    /**
     * Stops sharing the trip.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: the user may invite (owner or editor)
     *   - post: the trip has no link; the old one never works again, and whoever was
     *           reading through it is refused from their next request on
     *   - post: nothing happens when the trip was not shared
     *   - calls: ShareLinkRepository#delete, PermissionChecker#forget
     *   - calledBy: MemberWebController#stopSharing
     *
     * @param tripId The trip ID
     * @param userId Who stops it
     * @throws ForbiddenException if the user may not share the trip
     */
    @Transactional
    public void stop(UUID tripId, UUID userId) {
        mayShare(tripId, userId);

        Optional<ShareLink> existing = shareLinkRepository.findByTripId(tripId);
        if (existing.isEmpty()) {
            return;
        }
        ShareLink link = existing.get();
        shareLinkRepository.delete(link);
        log.info("Trip {} is no longer shared (link {}, stopped by user {})", tripId, link.getId(), userId);
        permissionChecker.forget(tripId, link.getId());
        events.publishEvent(new TripChanged(tripId, TripArea.MEMBERS, userId));
    }

    /**
     * The address of the trip's link, for someone who may hand it out.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - pre: the user may invite (owner or editor)
     *   - post: the address, or empty when the trip is not shared
     *   - calledBy: MemberWebController
     *
     * @param tripId The trip ID
     * @param userId Who asks
     * @return The link's address, if the trip is shared
     * @throws ForbiddenException if the user may not share the trip
     */
    @Transactional(readOnly = true)
    public Optional<String> addressOf(UUID tripId, UUID userId) {
        mayShare(tripId, userId);
        return shareLinkRepository.findByTripId(tripId).map(this::addressOf);
    }

    /**
     * Whether the trip is shared: something everyone who sees the trip may know.
     *
     * @contract
     *   - pre: tripId != null, userId != null
     *   - post: true while the trip has a link; false for someone who may not see the trip
     *   - calledBy: TripOverviewModel
     *
     * @param tripId The trip ID
     * @param userId Who asks
     * @return true if the trip is shared
     */
    @Transactional(readOnly = true)
    public boolean isShared(UUID tripId, UUID userId) {
        return permissionChecker.canView(tripId, userId) && shareLinkRepository.existsByTripId(tripId);
    }

    /**
     * What a token opens.
     *
     * @contract
     *   - pre: token != null
     *   - post: the link and its trip while the link is shared; empty for anything else
     *   - post: member is true only when userId is given and is a member of the trip
     *   - calledBy: ShareController
     *
     * @param token The token in a share link's address
     * @param userId Who opened it when they are signed in, otherwise null
     * @return The link and the trip, if the token is a link's
     */
    @Transactional(readOnly = true)
    public Optional<Opened> open(String token, UUID userId) {
        return shareLinkRepository.findByToken(token)
                .map(link -> new Opened(link.getId(), link.getTripId(),
                        userId != null && permissionChecker.isMember(link.getTripId(), userId)));
    }

    private void mayShare(UUID tripId, UUID userId) {
        if (!permissionChecker.canInvite(tripId, userId)) {
            throw new ForbiddenException("您沒有權限分享這個行程");
        }
    }

    private String addressOf(ShareLink link) {
        return baseUrl + PATH + link.getToken();
    }
}
