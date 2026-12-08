package com.wego.controller.web;

import com.wego.entity.User;
import jakarta.servlet.RequestDispatcher;
import com.wego.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Collections;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_NONE;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Integration tests for the pages outside the app: the landing page (HomeController),
 * signing in and the error page, rendered through the whole application.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HomeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private User testUser;
    private UserPrincipal testPrincipal;

    @BeforeEach
    void setUp() {
        testUser = User.builder()
                .id(UUID.randomUUID())
                .email("test@example.com")
                .nickname("Test User")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-123456")
                .build();

        testPrincipal = new UserPrincipal(testUser, Collections.emptyMap());
    }

    @Test
    @DisplayName("the landing page leads to signing in and to the sample trip")
    void home_shouldReturnIndexView() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("index"))
                .andExpect(usesPageLayout(NAV_NONE))
                .andExpect(model().attribute("signedIn", false))
                .andExpect(content().string(containsString("data-testid=\"auth-google-login\"")))
                .andExpect(content().string(containsString("href=\"/oauth2/authorization/google\"")))
                .andExpect(content().string(containsString("data-testid=\"home-demo-link\"")))
                .andExpect(content().string(not(containsString("data-testid=\"home-trips\""))));
    }

    @Test
    @DisplayName("beside the board there is the film of what a trip holds and nothing else; the sample trip is one link away")
    void home_shouldShowTheFilmOnly() throws Exception {
        MvcResult result = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getModelAndView().getModel()).doesNotContainKey("sample");
        String html = result.getResponse().getContentAsString();
        // The sample trip is not shown as a card: the board's link leads to it
        assertThat(html).doesNotContain("home-sample").doesNotContain("ui-pass");
        assertThat(html).containsOnlyOnce("href=\"/demo/trip\"");
        assertThat(html).containsOnlyOnce("data-testid=\"home-reel\"");
        // Five scenes, and the five sentences that say what they show
        assertThat(html.split("class=\"reel-scene", -1)).hasSize(6);
        assertThat(html.split("class=\"home-in__text\"", -1)).hasSize(6);
        assertThat(html).containsOnlyOnce("<wego-flap");
        assertThat(html).containsOnlyOnce(" autoplay=");
    }

    @Test
    @DisplayName("someone signed in is led to their trips instead of to signing in")
    void home_whenSignedIn_shouldLeadToTrips() throws Exception {
        mockMvc.perform(get("/")
                        .with(SecurityMockMvcRequestPostProcessors.oauth2Login()
                                .oauth2User(testPrincipal)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("signedIn", true))
                .andExpect(content().string(containsString("data-testid=\"home-trips\"")))
                .andExpect(content().string(not(containsString("data-testid=\"auth-google-login\""))));
    }

    @Test
    @DisplayName("the landing page loads no script of its own and no animation library")
    void home_shouldLoadNoOldScripts() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(content().string(not(containsString("landing-animation"))))
                .andExpect(content().string(not(containsString("animejs"))))
                .andExpect(content().string(not(containsString("flatpickr"))));
    }

    @Test
    @DisplayName("the sign-in page says which browsers work and why one was sent there")
    void login_shouldSayBrowsersAndReason() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(usesPageLayout(NAV_NONE))
                .andExpect(content().string(containsString("Safari 16.4、Chrome 111、Firefox 128")))
                .andExpect(content().string(containsString("data-testid=\"auth-google-login\"")))
                .andExpect(content().string(not(containsString("data-testid=\"login-error\""))))
                .andExpect(content().string(not(containsString("data-testid=\"login-demo-note\""))));
        mockMvc.perform(get("/login").param("error", "true"))
                .andExpect(content().string(containsString("data-testid=\"login-error\"")));
        mockMvc.perform(get("/login").param("expired", "true"))
                .andExpect(content().string(containsString("data-testid=\"login-expired\"")));
        mockMvc.perform(get("/login").param("demo", ""))
                .andExpect(content().string(containsString("data-testid=\"login-demo-note\"")));
    }

    @Test
    @DisplayName("the error page says what happened and where to go; trying again is a link")
    void error_shouldRenderThePage() throws Exception {
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/trips/nowhere"))
                .andExpect(view().name("error/error"))
                .andExpect(usesPageLayout(NAV_NONE))
                .andExpect(content().string(containsString("找不到這一頁")))
                .andExpect(content().string(containsString("data-testid=\"error-home\"")))
                .andExpect(content().string(not(containsString("data-testid=\"error-retry\""))))
                .andExpect(content().string(not(containsString("location.reload"))))
                .andExpect(content().string(not(containsString("onclick"))));
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 503)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/trips"))
                .andExpect(content().string(containsString("data-testid=\"error-retry\"")))
                .andExpect(content().string(containsString("href=\"/trips\"")));
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 401)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/trips"))
                .andExpect(content().string(containsString("data-testid=\"error-login\"")))
                .andExpect(content().string(not(containsString("data-testid=\"error-home\""))));
    }

    @Test
    @DisplayName("the error page renders for a request that never got a CSRF token")
    void error_withoutCsrfToken_shouldStillRender() throws Exception {
        // With the error attributes set the security filters treat the request as an error
        // dispatch and skip it, as they do for a request rejected before it reached them.
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 400)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/trips"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-testid=\"error-page\"")))
                .andExpect(content().string(not(containsString("name=\"_csrf\""))));
    }

    @Test
    @DisplayName("the error page shows nothing from the exception")
    void error_shouldNotShowTheException() throws Exception {
        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("jdbc:postgresql://secret"))
                        .requestAttr(RequestDispatcher.ERROR_MESSAGE, "jdbc:postgresql://secret")
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/trips"))
                .andExpect(content().string(containsString("我們這邊出了問題")))
                .andExpect(content().string(not(containsString("jdbc"))));
    }

    @Test
    @DisplayName("/dashboard redirects to the trip list (the two pages were merged)")
    void dashboard_whenAuthenticated_shouldRedirectToTrips() throws Exception {
        mockMvc.perform(get("/dashboard")
                        .with(SecurityMockMvcRequestPostProcessors.oauth2Login()
                                .oauth2User(testPrincipal)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips"));
    }

    @Test
    @DisplayName("Should redirect to login when accessing dashboard unauthenticated")
    void dashboard_whenNotAuthenticated_shouldRedirectToLogin() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection());
    }
}
