package com.wego.controller.web;

import com.wego.dto.response.UserProfileResponse;
import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.leavesServerMessagesToThePage;
import static com.wego.controller.web.LayoutAssertions.SAMPLE_ERROR;
import static com.wego.controller.web.LayoutAssertions.SAMPLE_SUCCESS;
import static com.wego.controller.web.LayoutAssertions.showsServerMessages;
import static com.wego.controller.web.LayoutAssertions.NAV_GLOBAL;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests for ProfileController.
 *
 * @contract
 *   - the page, rendered: who is signed in, the choice of look, signing out
 *   - the name is changed in the page's sheet: opened by htmx, opened directly, sent with
 *     and without htmx, refused with the reason at the field
 */
@WebMvcTest(ProfileController.class)
@ActiveProfiles("test")
class ProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TripService tripService;

    private UUID userId;
    private User testUser;
    private UserPrincipal testPrincipal;
    private UserProfileResponse testProfile;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();

        testUser = User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-id")
                .build();
        testPrincipal = new UserPrincipal(testUser);

        testProfile = UserProfileResponse.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .createdAt(Instant.now())
                .tripCount(3)
                .documentsUploaded(10)
                .expensesCreated(20)
                .build();

    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true").with(oidcLogin()).with(csrf());
    }

    private MockHttpServletRequestBuilder plain(MockHttpServletRequestBuilder request) {
        return request.with(oidcLogin()).with(csrf());
    }

    @Nested
    @DisplayName("GET /profile")
    class ShowProfileTests {

        @Test
        @DisplayName("shows who is signed in, the counts, the choice of look and the way out")
        void showProfile_rendersThePage() throws Exception {
            when(userService.getUserProfile(testUser)).thenReturn(testProfile);

            ResultActions result = mockMvc.perform(get("/profile").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("profile/index"))
                    .andExpect(usesPageLayout(NAV_GLOBAL, "profile"));
            String page = body(result);

            assertThat(page).contains("data-ui=\"v3\"").contains("data-page=\"profile\"");
            assertThat(page).contains("data-testid=\"profile-name\">Test User<").contains("test@example.com")
                    .contains("用 Google 登入").contains("今天加入");
            assertThat(page).contains("data-testid=\"profile-trip-count\">3<")
                    .contains("data-testid=\"profile-document-count\">10<")
                    .contains("data-testid=\"profile-expense-count\">20<");
            assertThat(page).contains("href=\"/profile/edit\" data-sheet-link");
            assertThat(page).contains("id=\"theme-choice\"").contains("data-value=\"system\"")
                    .contains("data-value=\"light\"").contains("data-value=\"dark\"");
            assertThat(page).containsPattern("<form class=\"me-out\" method=\"post\" action=\"/logout\"[^>]*>\\s*<input type=\"hidden\" name=\"_csrf\"");
            // The sheet is closed
            assertThat(page).doesNotContain("data-testid=\"profile-form\"");
            // The old page's shortcuts and the word it used for expenses are gone
            assertThat(page).doesNotContain("分帳").doesNotContain("profile-expenses-link");
        }

        @Test
        @DisplayName("without a picture the first character of the name stands in")
        void showProfile_withoutPicture() throws Exception {
            testProfile.setAvatarUrl(null);
            testProfile.setNickname("小明");
            when(userService.getUserProfile(testUser)).thenReturn(testProfile);

            String page = body(mockMvc.perform(get("/profile").with(oidcLogin())).andExpect(status().isOk()));

            assertThat(page).containsPattern("<span class=\"ui-avatar ui-avatar--56\" aria-hidden=\"true\">\\s*小\\s*</span>");
        }

        @Test
        @DisplayName("shows the server's success and error messages")
        void showProfile_showsServerMessages() throws Exception {
            when(userService.getUserProfile(testUser)).thenReturn(testProfile);

            mockMvc.perform(get("/profile").with(oidcLogin())
                                .flashAttr("success", SAMPLE_SUCCESS)
                                .flashAttr("error", SAMPLE_ERROR))
                    .andExpect(status().isOk())
                    .andExpect(usesPageLayout(NAV_GLOBAL, "profile"))
                    .andExpect(showsServerMessages());
        }

        @Test
        @DisplayName("signing in is required")
        void showProfile_notAuthenticated_shouldRedirect() throws Exception {
            mockMvc.perform(get("/profile"))
                    .andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("GET /profile/edit")
    class ShowEditFormTests {

        @Test
        @DisplayName("htmx: the form alone, with the name as it is")
        void showEditForm_htmx() throws Exception {
            ResultActions result = mockMvc.perform(htmx(get("/profile/edit")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(ProfileController.FORM_FRAGMENT));
            String form = body(result);

            assertThat(form).doesNotContain("<html").doesNotContain("ui-nav__bar");
            assertThat(form).contains("data-sheet-title=\"修改暱稱\"");
            assertThat(form).containsPattern("<form id=\"profile-form\"[^>]*action=\"/profile/edit\"[^>]*hx-post=\"/profile/edit\"");
            assertThat(form).containsPattern("<input[^>]*name=\"nickname\"[^>]*value=\"Test User\"");
            assertThat(form).contains("maxlength=\"50\"").contains("name=\"_csrf\"");
            assertThat(form).containsPattern("href=\"/profile\" data-sheet-close");
        }

        @Test
        @DisplayName("opened directly: the page, with the form in its open sheet")
        void showEditForm_direct() throws Exception {
            when(userService.getUserProfile(testUser)).thenReturn(testProfile);

            ResultActions result = mockMvc.perform(get("/profile/edit").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("profile/index"))
                    .andExpect(usesPageLayout(NAV_GLOBAL, "profile"));
            String page = body(result);

            assertThat(page).contains("data-testid=\"profile-page\"").contains("data-testid=\"profile-form\"");
            assertThat(page).contains("data-close-href=\"/profile\"");
        }

        @Test
        @DisplayName("signing in is required")
        void showEditForm_notAuthenticated_shouldRedirect() throws Exception {
            mockMvc.perform(get("/profile/edit"))
                    .andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("POST /profile/edit")
    class UpdateProfileTests {

        @Test
        @DisplayName("htmx: saves, replaces the page's content with the new name and closes the sheet")
        void updateProfile_htmx() throws Exception {
            when(userService.getUserProfile(testUser)).thenAnswer(invocation -> UserProfileResponse.builder()
                    .id(userId).email("test@example.com").nickname(testUser.getNickname()).provider("google")
                    .createdAt(Instant.now()).build());

            ResultActions result = mockMvc.perform(htmx(post("/profile/edit")).param("nickname", "  小明  "))
                    .andExpect(status().isOk())
                    .andExpect(view().name(ProfileController.SAVED_FRAGMENT))
                    .andExpect(header().string("HX-Retarget", "#main-content"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"))
                    .andExpect(header().string("HX-Trigger", org.hamcrest.Matchers.containsString("wego:sheet-done")));
            String answer = body(result);

            verify(userService).updateNickname(userId, "小明");
            assertThat(answer).doesNotContain("<html").doesNotContain("ui-nav__bar");
            assertThat(answer).containsPattern("^\\s*<main id=\"main-content\"");
            assertThat(answer).contains("data-testid=\"profile-name\">小明<");
            assertThat(answer).doesNotContain("data-testid=\"profile-form\"");
        }

        @Test
        @DisplayName("the user kept in the session has the new name: the next page shows it")
        void updateProfile_updatesTheSessionsUser() throws Exception {
            mockMvc.perform(plain(post("/profile/edit")).param("nickname", "小明"))
                    .andExpect(status().is3xxRedirection());

            assertThat(testPrincipal.getUser().getNickname()).isEqualTo("小明");
        }

        @Test
        @DisplayName("without htmx: saves and redirects to the page with the message")
        void updateProfile_plain() throws Exception {
            mockMvc.perform(plain(post("/profile/edit")).param("nickname", "New Name"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/profile"))
                    .andExpect(flash().attribute("success", "已更新暱稱"));

            verify(userService).updateNickname(eq(userId), eq("New Name"));
        }

        @Test
        @DisplayName("a blank name: nothing is saved; the form again with the reason at the field")
        void updateProfile_blank() throws Exception {
            for (String blank : new String[] {"", "   ", "<b></b>"}) {
                ResultActions result = mockMvc.perform(htmx(post("/profile/edit")).param("nickname", blank))
                        .andExpect(status().isOk())
                        .andExpect(view().name(ProfileController.FORM_FRAGMENT))
                        .andExpect(header().doesNotExist("HX-Trigger"));
                String form = body(result);

                assertThat(form).contains("寫上暱稱。").contains("aria-invalid=\"true\"");
                assertThat(form).containsPattern("<p class=\"ui-field__msg\" role=\"alert\" id=\"profile-nickname-msg\">");
            }
            verify(userService, never()).updateNickname(any(), any());
            assertThat(testPrincipal.getUser().getNickname()).isEqualTo("Test User");
        }

        @Test
        @DisplayName("a name over 50 characters: nothing is saved; what was typed is still in the field")
        void updateProfile_tooLong() throws Exception {
            String longName = "A".repeat(51);

            String form = body(mockMvc.perform(htmx(post("/profile/edit")).param("nickname", longName))
                    .andExpect(status().isOk())
                    .andExpect(view().name(ProfileController.FORM_FRAGMENT)));

            assertThat(form).contains("暱稱最多 50 個字。").contains("value=\"" + longName + "\"");
            verify(userService, never()).updateNickname(any(), any());
        }

        @Test
        @DisplayName("without htmx a refused name comes back as the page with the form in its open sheet, said once")
        void updateProfile_blankPlain() throws Exception {
            when(userService.getUserProfile(testUser)).thenReturn(testProfile);

            ResultActions result = mockMvc.perform(plain(post("/profile/edit")).param("nickname", ""))
                    .andExpect(status().isOk())
                    .andExpect(view().name("profile/index"))
                    .andExpect(usesPageLayout(NAV_GLOBAL, "profile"))
                    .andExpect(leavesServerMessagesToThePage());

            assertThat(body(result)).contains("data-testid=\"profile-form\"").contains("寫上暱稱。");
        }

        @Test
        @DisplayName("signing in is required")
        void updateProfile_notAuthenticated_shouldRedirect() throws Exception {
            mockMvc.perform(post("/profile/edit").param("nickname", "小明").with(csrf()))
                    .andExpect(status().is3xxRedirection());
            verify(userService, never()).updateNickname(any(), any());
        }
    }
}
