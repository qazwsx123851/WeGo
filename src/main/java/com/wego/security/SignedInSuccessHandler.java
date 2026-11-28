package com.wego.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

import java.io.IOException;
import java.time.Duration;

/**
 * After signing in: keep this session for longer than a visitor's, then go
 * where the person was heading (or to their trips).
 *
 * Sessions live in memory. A visitor's session (someone who opened the sample
 * trip, or was sent to the sign-in page) ends after the server's ordinary
 * timeout; only a signed-in one is worth keeping for days.
 *
 * @contract
 *   - pre: keepFor is positive and fits in an int of seconds
 *   - post: the session's inactive interval is keepFor
 *   - post: redirects to the address saved before signing in, else to defaultTargetUrl
 *   - calledBy: the OAuth2 login filter (SecurityConfig)
 */
public class SignedInSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private final int keepForSeconds;

    public SignedInSuccessHandler(String defaultTargetUrl, Duration keepFor) {
        this.keepForSeconds = Math.toIntExact(keepFor.toSeconds());
        setDefaultTargetUrl(defaultTargetUrl);
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.setMaxInactiveInterval(keepForSeconds);
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
