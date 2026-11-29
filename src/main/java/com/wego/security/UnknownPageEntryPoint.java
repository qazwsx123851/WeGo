package com.wego.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;

import java.io.IOException;

/**
 * What a visitor who is not signed in gets for an address they may not open.
 *
 * An address with a page behind it leads to the sign-in page, as before, and
 * signing in brings them back to it. An address with nothing behind it is a
 * 404: sending someone to sign in, only to tell them afterwards that the page
 * never existed, wastes their sign-in.
 *
 * This runs after access was already refused. Whatever it decides, the request
 * does not reach a controller: a wrong decision shows the sign-in page or the
 * 404 page once too often, nothing more.
 *
 * @contract
 *   - post: /api/** and every address a controller could answer: the sign-in redirect
 *   - post: anything else: 404 through the error page; the address is not kept
 *           as the place to return to after signing in, and no session is left
 *           behind that this request started
 *   - calledBy: Spring Security's ExceptionTranslationFilter
 */
public class UnknownPageEntryPoint implements AuthenticationEntryPoint {

    static final String LOGIN_PAGE = "/login";

    private final KnownPages knownPages;
    private final AuthenticationEntryPoint signIn = new LoginUrlAuthenticationEntryPoint(LOGIN_PAGE);
    private final RequestCache requestCache = new HttpSessionRequestCache();

    public UnknownPageEntryPoint(KnownPages knownPages) {
        this.knownPages = knownPages;
    }

    /**
     * @contract
     *   - pre: access to the request was refused for lack of a signed-in user
     *   - post: a redirect to the sign-in page, or a 404 (see the class contract)
     */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException, ServletException {
        if (isApi(request) || knownPages.matches(request)) {
            signIn.commence(request, response, authException);
            return;
        }
        // The filter that called us has already noted this address as where to
        // go after signing in; there is nothing there to go back to.
        requestCache.removeRequest(request, response);
        // If it started a session just for that note, the session goes too:
        // anyone can ask for addresses that do not exist, and each session
        // would sit in memory until it timed out.
        HttpSession session = request.getSession(false);
        if (session != null && session.isNew()) {
            session.invalidate();
        }
        response.sendError(HttpStatus.NOT_FOUND.value());
    }

    private static boolean isApi(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.equals("/api") || path.startsWith("/api/");
    }
}
