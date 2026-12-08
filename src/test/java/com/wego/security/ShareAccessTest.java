package com.wego.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link ShareAccess}: what a session remembers about the share links opened in it.
 */
@Tag("fast")
@DisplayName("ShareAccess")
class ShareAccessTest {

    @Test
    @DisplayName("a link opened in the session is found for its trip, and only for it")
    void grant_shouldBeFoundForItsTrip() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        UUID tripId = UUID.randomUUID();
        UUID linkId = UUID.randomUUID();

        ShareAccess.grant(request.getSession(true), tripId, linkId);

        assertThat(ShareAccess.linkFor(request, tripId)).isEqualTo(linkId);
        assertThat(ShareAccess.linkFor(request, UUID.randomUUID())).isNull();
    }

    @Test
    @DisplayName("asking never starts a session")
    void linkFor_withoutASession_shouldNotStartOne() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(ShareAccess.linkFor(request, UUID.randomUUID())).isNull();
        ShareAccess.drop(request, UUID.randomUUID());

        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("a new link for the same trip takes the old one's place; dropping the trip forgets it")
    void grantAgainAndDrop() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        UUID tripId = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        ShareAccess.grant(request.getSession(true), tripId, UUID.randomUUID());
        ShareAccess.grant(request.getSession(), tripId, second);
        assertThat(ShareAccess.linkFor(request, tripId)).isEqualTo(second);

        ShareAccess.drop(request, tripId);
        assertThat(ShareAccess.linkFor(request, tripId)).isNull();
    }

    @Test
    @DisplayName("a session keeps a bounded number of trips: one more forgets the one opened first")
    void grant_beyondTheBound_shouldForgetTheOldest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        UUID first = UUID.randomUUID();
        ShareAccess.grant(request.getSession(true), first, UUID.randomUUID());
        UUID last = null;
        for (int i = 0; i < ShareAccess.MAX_TRIPS; i++) {
            last = UUID.randomUUID();
            ShareAccess.grant(request.getSession(), last, UUID.randomUUID());
        }

        assertThat(ShareAccess.linkFor(request, first)).isNull();
        assertThat(ShareAccess.linkFor(request, last)).isNotNull();
    }
}
