package com.wego.service;

import java.util.UUID;

/**
 * Something in a trip was changed. Published by the service that made the change, inside
 * its transaction; whoever listens hears it only once the change is committed
 * (TripChangeRelay), so nobody is told about a change that was rolled back.
 *
 * It says where, not what: a page that is told fetches the part again with its own
 * reader's permissions.
 *
 * @contract
 *   - pre: tripId != null, area != null
 *   - actorId: who made the change, or null when nobody in particular did (a background
 *              recalculation)
 *   - calledBy: the write methods of ActivityService, ExpenseService, TodoService,
 *               DocumentService, SettlementService, TripService, InviteLinkService,
 *               GhostMemberService, ShareLinkService
 */
public record TripChanged(UUID tripId, TripArea area, UUID actorId) {

    public TripChanged {
        if (tripId == null || area == null) {
            throw new IllegalArgumentException("A change needs its trip and its area");
        }
    }
}
