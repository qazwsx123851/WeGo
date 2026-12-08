package com.wego.security;

import com.wego.domain.permission.PermissionChecker;
import com.wego.entity.User;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ShareViewerFilter}: for whom a request for a trip runs as the share
 * link's reader, and what such a reader is refused.
 */
@Tag("fast")
@DisplayName("ShareViewerFilter")
class ShareViewerFilterTest {

    private PermissionChecker checker;
    private ShareViewerFilter filter;
    private UUID tripId;
    private UUID linkId;

    /** Who the request ran as, when it reached the rest of the chain. */
    private Authentication ranAs;
    private boolean ran;
    private final FilterChain chain = (request, response) -> {
        ran = true;
        ranAs = SecurityContextHolder.getContext().getAuthentication();
    };

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        checker = mock(PermissionChecker.class);
        ObjectProvider<PermissionChecker> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(checker);
        filter = new ShareViewerFilter(provider);
        tripId = UUID.randomUUID();
        linkId = UUID.randomUUID();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        return request;
    }

    /** A request from a browser in which the trip's share link was opened. */
    private MockHttpServletRequest shared(String method, String path) {
        MockHttpServletRequest request = request(method, path);
        ShareAccess.grant(request.getSession(true), tripId, linkId);
        return request;
    }

    private UserPrincipal signIn() {
        UserPrincipal principal = new UserPrincipal(User.builder()
                .id(UUID.randomUUID()).email("ming@example.com").nickname("小明")
                .provider("google").providerId("g-1").build());
        TestingAuthenticationToken token = new TestingAuthenticationToken(principal, null, "ROLE_USER");
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(token);
        SecurityContextHolder.setContext(context);
        return principal;
    }

    private String page() {
        return "/trips/" + tripId + "/expenses";
    }

    @Test
    @DisplayName("a trip whose link was opened here is read as the link's reader, for this request only")
    void sharedTrip_shouldRunAsTheReader() throws Exception {
        when(checker.isShareViewer(tripId, linkId)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(shared("GET", page()), response, chain);

        assertThat(ran).isTrue();
        assertThat(ranAs.isAuthenticated()).isTrue();
        assertThat(ranAs.getPrincipal()).isInstanceOfSatisfying(ShareViewerPrincipal.class, reader -> {
            assertThat(reader.getId()).isEqualTo(linkId);
            assertThat(reader.getTripId()).isEqualTo(tripId);
            assertThat(reader.isShareViewer()).isTrue();
            assertThat(reader.getAuthorities()).extracting("authority").containsExactly("ROLE_SHARE_VIEWER");
        });
        // Nothing is left behind for the next request
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("the trip's API addresses are read the same way")
    void sharedTrip_api_shouldRunAsTheReader() throws Exception {
        when(checker.isShareViewer(tripId, linkId)).thenReturn(true);

        filter.doFilter(shared("GET", "/api/trips/" + tripId + "/documents"), new MockHttpServletResponse(), chain);

        assertThat(ranAs.getPrincipal()).isInstanceOf(ShareViewerPrincipal.class);
    }

    @Test
    @DisplayName("no link was opened in this session: the request goes on as it came, and nothing is looked up")
    void noGrant_shouldPassThrough() throws Exception {
        filter.doFilter(request("GET", page()), new MockHttpServletResponse(), chain);

        assertThat(ran).isTrue();
        assertThat(ranAs).isNull();
        verifyNoInteractions(checker);
    }

    @Test
    @DisplayName("a link opens its own trip only: another trip, the trip list and the profile are untouched")
    void otherAddresses_shouldPassThrough() throws Exception {
        for (String path : new String[] {"/trips/" + UUID.randomUUID(), "/trips", "/profile", "/trips/create"}) {
            ran = false;
            filter.doFilter(shared("GET", path), new MockHttpServletResponse(), chain);
            assertThat(ran).as(path).isTrue();
            assertThat(ranAs).as(path).isNull();
        }
        verifyNoInteractions(checker);
    }

    @Test
    @DisplayName("someone signed in who is a member stays themselves")
    void member_shouldStayThemselves() throws Exception {
        UserPrincipal ming = signIn();
        when(checker.isMember(tripId, ming.getId())).thenReturn(true);

        filter.doFilter(shared("POST", page()), new MockHttpServletResponse(), chain);

        assertThat(ran).isTrue();
        assertThat(ranAs.getPrincipal()).isSameAs(ming);
    }

    @Test
    @DisplayName("someone signed in who is not a member reads as the reader, and is themselves again afterwards")
    void signedInStranger_shouldRunAsTheReader() throws Exception {
        UserPrincipal ming = signIn();
        when(checker.isMember(tripId, ming.getId())).thenReturn(false);
        when(checker.isShareViewer(tripId, linkId)).thenReturn(true);

        filter.doFilter(shared("GET", page()), new MockHttpServletResponse(), chain);

        assertThat(ranAs.getPrincipal()).isInstanceOf(ShareViewerPrincipal.class);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isSameAs(ming);
    }

    @Test
    @DisplayName("a write never reaches a controller: 403, or for htmx the event that makes the page say why")
    void write_shouldBeRefused() throws Exception {
        when(checker.isShareViewer(tripId, linkId)).thenReturn(true);

        for (String method : new String[] {"POST", "PUT", "PATCH", "DELETE"}) {
            MockHttpServletResponse plain = new MockHttpServletResponse();
            filter.doFilter(shared(method, page()), plain, chain);
            assertThat(plain.getStatus()).as(method).isEqualTo(403);
        }

        MockHttpServletRequest htmx = shared("POST", page());
        htmx.addHeader("HX-Request", "true");
        MockHttpServletResponse answer = new MockHttpServletResponse();
        filter.doFilter(htmx, answer, chain);
        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getHeader("HX-Trigger")).isEqualTo(ShareViewerFilter.PROMPT_EVENT);
        assertThat(answer.getHeader("HX-Reswap")).isEqualTo("none");

        assertThat(ran).isFalse();
    }

    @Test
    @DisplayName("sharing was stopped: the session forgets the link and the reader is sent to the page that says so")
    void stopped_shouldSendToThePageThatSaysSo() throws Exception {
        when(checker.isShareViewer(tripId, linkId)).thenReturn(false);
        MockHttpServletRequest request = shared("GET", page());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(ran).isFalse();
        assertThat(response.getRedirectedUrl()).isEqualTo("/share");
        assertThat(ShareAccess.linkFor(request, tripId)).isNull();
    }

    @Test
    @DisplayName("sharing was stopped, asked by htmx: the whole page goes there, not a fragment's place")
    void stopped_htmx_shouldRedirectThePage() throws Exception {
        when(checker.isShareViewer(tripId, linkId)).thenReturn(false);
        MockHttpServletRequest request = shared("GET", page());
        request.addHeader("HX-Request", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(ran).isFalse();
        assertThat(response.getHeader("HX-Redirect")).isEqualTo("/share");
    }

    @Test
    @DisplayName("sharing was stopped, someone signed in: they go on as themselves and get the trip's own refusal")
    void stopped_signedIn_shouldPassThrough() throws Exception {
        UserPrincipal ming = signIn();
        when(checker.isMember(tripId, ming.getId())).thenReturn(false);
        when(checker.isShareViewer(tripId, linkId)).thenReturn(false);

        filter.doFilter(shared("GET", page()), new MockHttpServletResponse(), chain);

        assertThat(ran).isTrue();
        assertThat(ranAs.getPrincipal()).isSameAs(ming);
    }

    @Test
    @DisplayName("without a permission checker (a test of one controller) the filter does nothing")
    @SuppressWarnings("unchecked")
    void withoutAChecker_shouldPassThrough() throws Exception {
        ObjectProvider<PermissionChecker> none = mock(ObjectProvider.class);
        when(none.getIfAvailable()).thenReturn(null);

        new ShareViewerFilter(none).doFilter(shared("POST", page()), new MockHttpServletResponse(), chain);

        assertThat(ran).isTrue();
        assertThat(ranAs).isNull();
    }
}
