package com.wego.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What a visitor who is not signed in gets, with the whole application and the
 * real SecurityConfig: the sign-in page where there is a page, 404 where there
 * is none — and never the page itself.
 *
 * @contract
 *   - tests: UnknownPageEntryPoint, KnownPages, SecurityConfig's use of them
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Not signed in: sign-in page or 404")
class UnknownPageEntryPointTest {

    private static final String SAVED_REQUEST = "SPRING_SECURITY_SAVED_REQUEST";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("an address with no page is 404, and leaves no session behind")
    void unknownAddress_is404_andLeavesNoSession() throws Exception {
        MvcResult result = mockMvc.perform(get("/no-such-page-here"))
                .andExpect(status().isNotFound())
                .andReturn();

        // The session that was started to remember the address is gone again
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    @DisplayName("a visitor who already had a session keeps it, without the address in it")
    void unknownAddress_keepsAnExistingSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setNew(false);
        session.setAttribute("something-of-theirs", "kept");

        mockMvc.perform(get("/no-such-page-here").session(session))
                .andExpect(status().isNotFound());

        assertThat(session.isInvalid()).isFalse();
        assertThat(session.getAttribute("something-of-theirs")).isEqualTo("kept");
        assertThat(session.getAttribute(SAVED_REQUEST)).isNull();
    }

    @Test
    @DisplayName("addresses that only look like pages are 404 too")
    void lookalikes_are404() throws Exception {
        for (String path : new String[] {
                "/trips/",                       // trailing slash: no controller answers it
                "/trip",
                "/trips/" + UUID.randomUUID() + "/no-such-tab",
                "/wp-login.php",
                "/.env",
                "/admin",
        }) {
            mockMvc.perform(get(path))
                    .andExpect(result -> assertThat(result.getResponse().getStatus())
                            .as(path).isEqualTo(404));
        }
    }

    @Test
    @DisplayName("an address with a page leads to sign-in, and is remembered")
    void knownAddress_goesToSignIn_andIsRemembered() throws Exception {
        String invite = "/invite/abc123";
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get(invite).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        // Signing in brings an invited person back to the invitation
        assertThat(session.getAttribute(SAVED_REQUEST)).isNotNull();
        assertThat(session.getAttribute(SAVED_REQUEST).toString()).contains(invite);
    }

    @Test
    @DisplayName("every kind of page a trip has leads to sign-in, whether or not the trip exists")
    void tripPages_goToSignIn() throws Exception {
        String trip = "/trips/" + UUID.randomUUID();
        for (String path : new String[] {
                "/trips", "/trips/create", trip, trip + "/edit", trip + "/activities",
                trip + "/expenses", trip + "/todos", trip + "/documents", trip + "/members",
                trip + "/settlement", "/profile", "/dashboard",
        }) {
            MvcResult result = mockMvc.perform(get(path)).andReturn();
            assertThat(result.getResponse().getStatus()).as(path).isEqualTo(302);
            assertThat(result.getResponse().getRedirectedUrl()).as(path).endsWith("/login");
        }
    }

    @Test
    @DisplayName("the API keeps answering with the sign-in redirect, known address or not")
    void api_keepsItsRedirect() throws Exception {
        mockMvc.perform(get("/api/trips"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/api/no-such-endpoint"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("a write to an address with no page is refused, not answered")
    void unknownWrite_isRefused() throws Exception {
        // Without a CSRF token the request stops there, as before
        mockMvc.perform(post("/no-such-page-here"))
                .andExpect(status().isForbidden());
        // With one, there is still nothing to reach
        mockMvc.perform(post("/no-such-page-here").with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("public pages and a signed-in user are not affected")
    void othersUnaffected() throws Exception {
        mockMvc.perform(get("/login")).andExpect(status().isOk());
        mockMvc.perform(get("/")).andExpect(status().isOk());
        // Signed in: the same 404 as before, from the dispatcher, not from the entry point
        mockMvc.perform(get("/no-such-page-here").with(oauth2Login()))
                .andExpect(status().isNotFound());
        // Signed in and on the home page: on to the trips
        mockMvc.perform(get("/").with(oauth2Login()))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(200, 302));
    }
}
