package com.wego.controller.web;

import com.wego.dto.response.InvitePageData;
import com.wego.entity.User;
import com.wego.exception.ValidationException;
import com.wego.security.UserPrincipal;
import com.wego.service.InviteLinkService;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.leavesServerMessagesToThePage;
import static org.assertj.core.api.Assertions.assertThat;
import static com.wego.controller.web.LayoutAssertions.NAV_NONE;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests for InviteController.
 *
 * @contract
 *   - Tests invite page display and acceptance flow
 *   - Verifies token validation, error handling, and redirects
 *   - Tests already-member redirect and acceptance errors
 */
@WebMvcTest(InviteController.class)
@Import(ViewerTime.class)
@ActiveProfiles("test")
class InviteControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TripService tripService;

    @MockBean
    private InviteLinkService inviteLinkService;

    private UUID userId;
    private UUID tripId;
    private User testUser;
    private UserPrincipal testPrincipal;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        tripId = UUID.randomUUID();

        testUser = User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-id")
                .build();
        testPrincipal = new UserPrincipal(testUser);
    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    @Nested
    @DisplayName("GET /invite/{token}")
    class ShowInvitePageTests {

        private InvitePageData.InvitePageDataBuilder invite(String role) {
            return InvitePageData.builder()
                    .token("valid-token-123")
                    .tripTitle("Tokyo Trip")
                    .tripId(tripId)
                    .tripStartDate(LocalDate.of(2026, 12, 4))
                    .tripEndDate(LocalDate.of(2026, 12, 7))
                    .inviteRole(role)
                    .expiresAt(ZonedDateTime.parse("2026-11-29T06:30:00Z"))
                    .memberCount(3)
                    .expiresWithin24h(false)
                    .alreadyMember(false);
        }

        @Test
        @DisplayName("which trip, when, how many are in it, what one may do, and the button that joins")
        void showInvitePage_validToken_shouldReturnView() throws Exception {
            when(inviteLinkService.getInvitePageData("valid-token-123", userId)).thenReturn(invite("EDITOR").build());

            String html = mockMvc.perform(get("/invite/{token}", "valid-token-123").with(oidcLogin())
                            .cookie(new jakarta.servlet.http.Cookie(ViewerTime.COOKIE, "Asia/Tokyo")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/invite"))
                    .andExpect(usesPageLayout(NAV_NONE))
                    .andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");

            assertThat(html).contains("data-ui=\"v3\"").contains("data-page=\"invite\"");
            assertThat(html).contains(">Tokyo Trip</h1>").contains("2026/12/04 – 12/07").contains("3 人");
            assertThat(html).contains("加入後你是編輯者：可以排路線、記花費、上傳文件。");
            assertThat(html).contains("action=\"/invite/valid-token-123/accept\"").contains("data-testid=\"invite-accept\"");
            // The invite's last moment, where the reader is
            assertThat(html).contains("這個邀請 11/29 週日 15:30 前有效").doesNotContain("invite-ending");
            assertThat(html).doesNotContain("invite-problem");
        }

        @Test
        @DisplayName("an invite to look only says so; one that ends within a day is marked")
        void showInvitePage_viewerEndingSoon() throws Exception {
            when(inviteLinkService.getInvitePageData("valid-token-123", userId))
                    .thenReturn(invite("VIEWER").expiresWithin24h(true).build());

            String html = mockMvc.perform(get("/invite/{token}", "valid-token-123").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains("加入後你是檢視者：看得到全部內容，不能改。");
            assertThat(html).contains("data-testid=\"invite-ending\"").contains("快到期了");
            // Without the cookie: Taipei
            assertThat(html).contains("11/29 週日 14:30 前有效");
        }

        @Test
        @DisplayName("something that is not a token: the page says the link cannot be used, and asks nothing of the service")
        void showInvitePage_invalidFormat_shouldShowError() throws Exception {
            String html = mockMvc.perform(get("/invite/{token}", "invalid!@#token").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/invite"))
                    .andExpect(model().attribute("inviteProblem", InviteController.BAD_LINK))
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains("data-testid=\"invite-problem\"").contains(InviteController.BAD_LINK)
                    .contains("data-testid=\"invite-home\"");
            assertThat(html).doesNotContain("invite-accept");
            verifyNoInteractions(inviteLinkService);
        }

        @Test
        @DisplayName("what is wrong with the link is the page's content, not a notification as well")
        void showInvitePage_invalidFormat_shouldShowError_showsMessageOnce() throws Exception {
            mockMvc.perform(get("/invite/{token}", "invalid!@#token").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(leavesServerMessagesToThePage())
                    .andExpect(model().attributeDoesNotExist("error"));
        }

        @Test
        @DisplayName("what happened when joining was tried is a notification over the invite, which is still shown")
        void showInvitePage_afterFailedJoin() throws Exception {
            when(inviteLinkService.getInvitePageData("valid-token-123", userId)).thenReturn(invite("EDITOR").build());

            String html = mockMvc.perform(get("/invite/{token}", "valid-token-123").with(oidcLogin())
                            .flashAttr("error", "這個行程的人數已經到上限，請邀你的人先空出位置。"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains("data-server-message=").contains("這個行程的人數已經到上限");
            assertThat(html).contains("data-testid=\"invite-accept\"").doesNotContain("invite-problem");
        }

        @Test
        @DisplayName("should redirect when already a member")
        void showInvitePage_alreadyMember_shouldRedirect() throws Exception {
            InvitePageData pageData = InvitePageData.builder()
                    .tripId(tripId)
                    .alreadyMember(true)
                    .build();
            when(inviteLinkService.getInvitePageData("member-token", userId))
                    .thenReturn(pageData);

            mockMvc.perform(get("/invite/{token}", "member-token").with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId));
        }

        @Test
        @DisplayName("an invite that ended: the page says so in the service's words")
        void showInvitePage_expiredToken_shouldShowError() throws Exception {
            InvitePageData pageData = InvitePageData.builder()
                    .error("邀請連結已過期")
                    .build();
            when(inviteLinkService.getInvitePageData("expired-token", userId))
                    .thenReturn(pageData);

            String html = mockMvc.perform(get("/invite/{token}", "expired-token").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/invite"))
                    .andExpect(model().attribute("inviteProblem", "邀請連結已過期"))
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains(">邀請連結已過期</h1>").doesNotContain("invite-accept");
        }
    }

    @Nested
    @DisplayName("POST /invite/{token}/accept")
    class AcceptInviteTests {

        @Test
        @DisplayName("should accept invite and redirect to trip")
        void acceptInvite_valid_shouldRedirectToTrip() throws Exception {
            when(inviteLinkService.acceptInvite("valid-token-123", userId))
                    .thenReturn(tripId);

            mockMvc.perform(post("/invite/{token}/accept", "valid-token-123")
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId))
                    .andExpect(flash().attribute("success", InviteController.JOINED));
        }

        @Test
        @DisplayName("should redirect with error when invite is invalid")
        void acceptInvite_invalidInvite_shouldRedirectWithError() throws Exception {
            when(inviteLinkService.acceptInvite("bad-token", userId))
                    .thenThrow(new ValidationException("INVALID_INVITE_LINK", "邀請連結無效"));

            mockMvc.perform(post("/invite/{token}/accept", "bad-token")
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/invite/bad-token"))
                    .andExpect(flash().attribute("error", "邀請連結無效或已過期，請邀你的人再給你一個新的連結。"));
        }

        @Test
        @DisplayName("should not show the exception text for an unknown error code")
        void acceptInvite_unknownErrorCode_shouldShowReaderMessage() throws Exception {
            when(inviteLinkService.acceptInvite("some-token", userId))
                    .thenThrow(new ValidationException("SOMETHING_NEW", "InviteLink row 42 is in state X"));

            mockMvc.perform(post("/invite/{token}/accept", "some-token")
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/invite/some-token"))
                    .andExpect(flash().attribute("error", "沒有加入行程，請邀你的人再給你一個新的連結。"));
        }

        @Test
        @DisplayName("should redirect to the trip list for invalid token format")
        void acceptInvite_invalidFormat_shouldRedirectDashboard() throws Exception {
            mockMvc.perform(post("/invite/{token}/accept", "bad!@#format")
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", "邀請連結無效，請邀你的人再給你一個新的連結。"));
        }

        @Test
        @DisplayName("a full trip: back to the invite with why")
        void acceptInvite_full() throws Exception {
            when(inviteLinkService.acceptInvite("some-token", userId))
                    .thenThrow(new ValidationException("MEMBER_LIMIT_EXCEEDED", "行程成員已達上限"));

            mockMvc.perform(post("/invite/{token}/accept", "some-token").with(oidcLogin()).with(csrf()))
                    .andExpect(redirectedUrl("/invite/some-token"))
                    .andExpect(flash().attribute("error", "這個行程的人數已經到上限，請邀你的人先空出位置。"));
        }

        @Test
        @DisplayName("already in the trip: straight to it")
        void acceptInvite_alreadyIn() throws Exception {
            when(inviteLinkService.acceptInvite("some-token", userId))
                    .thenThrow(new ValidationException("DUPLICATE_MEMBER", "已是成員"));
            when(inviteLinkService.findTripIdByToken("some-token")).thenReturn(java.util.Optional.of(tripId));

            mockMvc.perform(post("/invite/{token}/accept", "some-token").with(oidcLogin()).with(csrf()))
                    .andExpect(redirectedUrl("/trips/" + tripId));
        }
    }
}
