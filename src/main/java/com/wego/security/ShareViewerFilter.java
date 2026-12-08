package com.wego.security;

import com.wego.domain.permission.PermissionChecker;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lets someone who opened a trip's share link read that trip (ADR-011).
 *
 * For a request to a trip's address — /trips/{id} and below, /api/trips/{id} and below —
 * from a session in which that trip's share link was opened (ShareAccess), the request
 * runs as that link's reader (ShareViewerPrincipal): the pages and services written for a
 * signed-in member answer it, and PermissionChecker lets the reader view and nothing more.
 *
 * The reader exists for this one request. The security context put in place here is a new
 * one and is never saved, so the session keeps whoever was signed in (or nobody), and no
 * other address — the trip list, the profile, another trip — is opened by a share link.
 *
 * A request that would change something is refused here, whatever a service would say:
 * reading is all a share link gives. That includes what a viewing member may still do
 * (their own spending, asking the assistant).
 *
 * Runs inside Spring Security's chain, after the session's context is loaded and CSRF is
 * checked, before access is decided.
 *
 * @contract
 *   - post: no share link opened for the trip in this session: the request goes on unchanged
 *   - post: someone signed in who is a member of the trip: unchanged; they are themselves
 *   - post: the link still works, GET/HEAD/OPTIONS: the request goes on as the link's reader
 *   - post: the link still works, any other method: never reaches a controller — an htmx
 *           request gets 200 with HX-Trigger {@link #PROMPT_EVENT} and HX-Reswap "none",
 *           anything else 403
 *   - post: the link was taken back: the session forgets it; a page request from someone
 *           not signed in is sent to {@link #ENDED_URL}, anything else goes on unchanged
 *   - post: without a PermissionChecker (a test of one controller) the filter does nothing
 *   - calledBy: SecurityConfig (created there, not a bean of its own)
 */
public class ShareViewerFilter extends OncePerRequestFilter {

    /** Event the page listens for to say that the trip can only be read (js/lib/share.js). */
    public static final String PROMPT_EVENT = "wego:share-prompt";

    /** The page that says a share link no longer works (ShareController). */
    public static final String ENDED_URL = "/share";

    private static final Pattern TRIP = Pattern.compile("/(api/)?trips/([0-9a-fA-F-]{36})(?:/.*)?");
    private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final ObjectProvider<PermissionChecker> permissions;

    public ShareViewerFilter(ObjectProvider<PermissionChecker> permissions) {
        this.permissions = permissions;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Matcher address = TRIP.matcher(request.getRequestURI().substring(request.getContextPath().length()));
        UUID tripId = address.matches() ? uuid(address.group(2)) : null;
        UUID linkId = tripId == null ? null : ShareAccess.linkFor(request, tripId);
        PermissionChecker checker = linkId == null ? null : permissions.getIfAvailable();
        if (checker == null) {
            chain.doFilter(request, response);
            return;
        }

        UUID signedIn = signedIn();
        if (signedIn != null && checker.isMember(tripId, signedIn)) {
            chain.doFilter(request, response);
            return;
        }

        if (!checker.isShareViewer(tripId, linkId)) {
            ShareAccess.drop(request, tripId);
            boolean page = address.group(1) == null && "GET".equals(request.getMethod());
            if (signedIn == null && page) {
                ended(request, response);
                return;
            }
            chain.doFilter(request, response);
            return;
        }

        if (!READ_METHODS.contains(request.getMethod())) {
            refuse(request, response);
            return;
        }

        SecurityContext before = SecurityContextHolder.getContext();
        SecurityContext reading = SecurityContextHolder.createEmptyContext();
        reading.setAuthentication(new Reader(new ShareViewerPrincipal(linkId, tripId)));
        SecurityContextHolder.setContext(reading);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.setContext(before);
        }
    }

    /** The link no longer works: the page that says so, instead of the sign-in page. */
    private static void ended(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String target = request.getContextPath() + ENDED_URL;
        if ("true".equals(request.getHeader("HX-Request"))) {
            // htmx would follow a redirect inside its own request and put the page in a fragment's place
            response.setStatus(HttpServletResponse.SC_OK);
            response.setHeader("HX-Redirect", target);
        } else {
            response.sendRedirect(target);
        }
    }

    /** A write: nothing is changed, and the page is told why (as DemoWriteFilter does). */
    private static void refuse(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if ("true".equals(request.getHeader("HX-Request"))) {
            response.setStatus(HttpServletResponse.SC_OK);
            response.setHeader("HX-Trigger", PROMPT_EVENT);
            response.setHeader("HX-Reswap", "none");
        } else {
            response.sendError(HttpStatus.FORBIDDEN.value());
        }
    }

    /** The id of the person signed in, or null when nobody is. */
    private static UUID signedIn() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UserPrincipal principal)
                || principal.isShareViewer()) {
            return null;
        }
        return principal.getId();
    }

    private static UUID uuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The authentication of a request that reads through a share link. */
    static final class Reader extends AbstractAuthenticationToken {

        private final ShareViewerPrincipal principal;

        Reader(ShareViewerPrincipal principal) {
            super(principal.getAuthorities());
            this.principal = principal;
            setAuthenticated(true);
        }

        @Override
        public Object getCredentials() {
            return "";
        }

        @Override
        public Object getPrincipal() {
            return principal;
        }
    }
}
