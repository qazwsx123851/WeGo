package com.wego.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Keeps the demo trip read-only.
 *
 * The demo pages are the product's own templates filled with sample data, so they contain
 * the same forms and buttons. Every request under /demo/ that would write something stops
 * here: nothing is written and no controller runs. The visitor is asked to sign in instead
 * (openspec/changes/ui-refactor/specs/demo-session/spec.md, "Demo 寫入動作攔截").
 *
 * In a browser with JavaScript the page already shows that prompt before sending anything
 * (src/main/frontend/src/js/lib/demo.js); this is what answers when it does not.
 *
 * A filter, not a handler interceptor: an interceptor only runs once a controller method
 * has been found for the request, and a POST to an address that only has a GET mapping is
 * answered with 405 before that. A filter sees every request, whatever is mapped. It runs
 * after Spring Security's filters, so a request without a CSRF token is refused there first.
 *
 * @contract
 *   - post: outside /demo/, and for GET, HEAD and OPTIONS: the request goes on unchanged
 *   - post: any other method under /demo/ never reaches a controller
 *   - post: /api/demo/** is not affected (the demo assistant posts there)
 */
@Component
public class DemoWriteFilter extends OncePerRequestFilter {

    /** Event the page listens for to show the sign-in prompt. */
    public static final String PROMPT_EVENT = "wego:demo-prompt";

    /** Where a visitor without JavaScript is sent; the login page explains why. */
    public static final String LOGIN_URL = "/login?demo";

    private static final String DEMO = "/demo";
    private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    /**
     * @contract
     *   - post: true (the filter does nothing) unless the request is a write under /demo/
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (READ_METHODS.contains(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !(path.equals(DEMO) || path.startsWith(DEMO + "/"));
    }

    /**
     * Answers a write to the demo with the sign-in prompt.
     *
     * @contract
     *   - post: the filter chain is not continued
     *   - post: htmx request (HX-Request header): 200 with an empty body, HX-Trigger naming
     *           {@link #PROMPT_EVENT} and HX-Reswap "none", so the page stays as it is
     *   - post: any other request: redirect to {@link #LOGIN_URL}
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException {
        if ("true".equals(request.getHeader("HX-Request"))) {
            response.setStatus(HttpServletResponse.SC_OK);
            response.setHeader("HX-Trigger", PROMPT_EVENT);
            response.setHeader("HX-Reswap", "none");
        } else {
            response.sendRedirect(request.getContextPath() + LOGIN_URL);
        }
    }
}
