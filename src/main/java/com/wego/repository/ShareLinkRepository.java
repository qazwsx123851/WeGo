package com.wego.repository;

import com.wego.entity.ShareLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for the link a trip is shared with.
 *
 * @contract
 *   - pre: All parameters must be non-null
 *   - post: Returns Optional.empty() when no match found
 *   - calledBy: ShareLinkService, PermissionChecker, TripService#deleteTrip
 */
@Repository
public interface ShareLinkRepository extends JpaRepository<ShareLink, UUID> {

    /**
     * @contract
     *   - post: the link with this token, if it is still shared
     *   - calledBy: ShareLinkService#open
     */
    Optional<ShareLink> findByToken(String token);

    /**
     * @contract
     *   - post: the trip's link, if the trip is shared
     *   - calledBy: ShareLinkService
     */
    Optional<ShareLink> findByTripId(UUID tripId);

    /**
     * @contract
     *   - post: true while the trip is shared
     *   - calledBy: ShareLinkService#isShared
     */
    boolean existsByTripId(UUID tripId);

    /**
     * @contract
     *   - post: true when the link exists and is this trip's
     *   - calledBy: PermissionChecker
     */
    boolean existsByIdAndTripId(UUID id, UUID tripId);

    /**
     * @contract
     *   - post: the trip is no longer shared
     *   - calledBy: TripService#deleteTrip
     */
    void deleteByTripId(UUID tripId);
}
