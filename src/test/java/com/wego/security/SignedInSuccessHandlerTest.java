package com.wego.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @contract
 *   - tests: SignedInSuccessHandler
 */
@DisplayName("After signing in")
class SignedInSuccessHandlerTest {

    private final SignedInSuccessHandler handler = new SignedInSuccessHandler("/trips", Duration.ofDays(7));
    private final TestingAuthenticationToken user = new TestingAuthenticationToken("mia", "n/a", "ROLE_USER");

    @Test
    @DisplayName("the session is kept for the signed-in lifetime, and the person lands on their trips")
    void keepsTheSession_andGoesToTrips() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        request.getSession(true).setMaxInactiveInterval(1800);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, user);

        assertThat(request.getSession(false).getMaxInactiveInterval()).isEqualTo(7 * 24 * 60 * 60);
        assertThat(response.getRedirectedUrl()).isEqualTo("/trips");
    }

    @Test
    @DisplayName("someone who was sent to sign in from an invitation goes back to it")
    void returnsToWhereThePersonWasHeading() throws Exception {
        // The visit that was turned away: Spring Security notes it in the session
        MockHttpServletRequest turnedAway = new MockHttpServletRequest("GET", "/invite/abc123");
        turnedAway.setServerName("localhost");
        turnedAway.setServerPort(8080);
        turnedAway.setRequestURI("/invite/abc123");
        new HttpSessionRequestCache().saveRequest(turnedAway, new MockHttpServletResponse());

        // Signing in, in the same session
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        request.setSession(turnedAway.getSession(false));
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, user);

        assertThat(response.getRedirectedUrl()).contains("/invite/abc123");
        assertThat(request.getSession(false).getMaxInactiveInterval()).isEqualTo(7 * 24 * 60 * 60);
    }

    @Test
    @DisplayName("no session yet is not an error")
    void noSession_stillRedirects() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, user);

        assertThat(response.getRedirectedUrl()).isEqualTo("/trips");
    }
}
