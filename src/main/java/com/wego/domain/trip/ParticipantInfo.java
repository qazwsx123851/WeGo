package com.wego.domain.trip;

import java.util.UUID;

/**
 * Someone who takes part in a trip's money, as the pages name them: a member with an
 * account, or a person added without one (a ghost member).
 *
 * @contract
 *   - invariant: id is a User's id when isGhost is false, a GhostMember's id when true
 */
public record ParticipantInfo(
        UUID id,
        String nickname,
        String avatarUrl,
        boolean isGhost
) {}
