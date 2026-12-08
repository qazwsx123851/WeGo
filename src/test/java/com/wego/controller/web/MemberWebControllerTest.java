package com.wego.controller.web;

import com.wego.dto.request.CreateInviteLinkRequest;
import com.wego.dto.response.InviteLinkResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.GhostMember;
import com.wego.entity.Role;
import com.wego.entity.User;
import com.wego.exception.BusinessException;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ValidationException;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.DocumentService;
import com.wego.service.ExpenseService;
import com.wego.service.GhostMemberService;
import com.wego.service.InviteLinkService;
import com.wego.service.MemberViewHelper;
import com.wego.service.ShareLinkService;
import com.wego.service.SettlementService;
import com.wego.service.StatisticsService;
import com.wego.service.TodoService;
import com.wego.service.TripOverviewViewHelper;
import com.wego.service.TripService;
import com.wego.service.TripViewHelper;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for {@link MemberWebController}: the members sheet over the trip's overview —
 * everyone, one person, and each thing an owner, an editor and a viewer may ask for.
 *
 * The services decide who may do what and are mocked here: a test for someone who may not
 * makes the service refuse, as it would. Every test renders the real templates.
 */
@WebMvcTest(MemberWebController.class)
@Import({MemberViewHelper.class, TripOverviewModel.class, TripViewHelper.class, TripOverviewViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("MemberWebController")
class MemberWebControllerTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;
    @MockitoBean
    private TripService tripService;
    @MockitoBean
    private GhostMemberService ghostMemberService;
    @MockitoBean
    private InviteLinkService inviteLinkService;
    @MockitoBean
    private ShareLinkService shareLinkService;
    @MockitoBean
    private ActivityService activityService;
    @MockitoBean
    private TodoService todoService;
    @MockitoBean
    private ExpenseService expenseService;
    @MockitoBean
    private DocumentService documentService;
    @MockitoBean
    private SettlementService settlementService;
    @MockitoBean
    private StatisticsService statisticsService;

    private UUID userId;
    private UUID meikaId;
    private UUID dahuiId;
    private UUID ghostId;
    private UUID tripId;
    private UserPrincipal testPrincipal;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        meikaId = UUID.randomUUID();
        dahuiId = UUID.randomUUID();
        ghostId = UUID.randomUUID();
        tripId = UUID.randomUUID();
        testPrincipal = new UserPrincipal(User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("小明")
                .provider("google")
                .providerId("google-id")
                .build());
        as(Role.OWNER);
    }

    /**
     * The signed-in person's role on the trip. The others: 美香 (the owner when the person
     * is not, otherwise an editor), 大輝 (a viewer) and 阿哲, who has no account yet.
     */
    private void as(Role role) {
        LocalDate today = LocalDate.now(TAIPEI);
        TripResponse trip = TripResponse.builder()
                .id(tripId)
                .title("東京四天")
                .startDate(today.plusDays(10))
                .endDate(today.plusDays(13))
                .baseCurrency("JPY")
                .members(List.of(
                        TripResponse.MemberSummary.builder().userId(dahuiId).nickname("大輝").role(Role.VIEWER).build(),
                        TripResponse.MemberSummary.builder().userId(userId).nickname("小明").role(role).build(),
                        TripResponse.MemberSummary.builder().userId(meikaId).nickname("美香")
                                .role(role == Role.OWNER ? Role.EDITOR : Role.OWNER).build(),
                        TripResponse.MemberSummary.builder().userId(ghostId).nickname("阿哲").isGhost(true).build()))
                .build();
        when(tripService.getTrip(tripId, userId)).thenReturn(trip);
    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private String page() {
        return "/trips/" + tripId + "/members";
    }

    private MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true").with(oidcLogin()).with(csrf());
    }

    private MockHttpServletRequestBuilder plain(MockHttpServletRequestBuilder request) {
        return request.with(oidcLogin()).with(csrf());
    }

    private String noticeMessage(MvcResult result) throws Exception {
        String trigger = result.getResponse().getHeader("HX-Trigger");
        assertThat(trigger).isNotNull().contains(BaseWebController.NOTICE_EVENT).isASCII();
        return new tools.jackson.databind.ObjectMapper().readTree(trigger)
                .get(BaseWebController.NOTICE_EVENT).get("message").asString();
    }

    private InviteLinkResponse link() {
        return InviteLinkResponse.builder().id(UUID.randomUUID()).tripId(tripId).role(Role.EDITOR).token("tok")
                .inviteUrl("https://wego.example/invite/tok").expiresAt(Instant.parse("2026-11-29T06:30:00Z")).build();
    }

    /** The answer carries the overview's parts that show who is in the trip. */
    private void assertOverviewParts(String html) {
        assertThat(html).containsPattern("<a id=\"trip-members\"[^>]*hx-swap-oob=\"true\"");
        assertThat(html).containsPattern("<main id=\"main-content\"[^>]*hx-swap-oob=\"true\"");
    }

    @Nested
    @DisplayName("GET /members")
    class ListTests {

        @Test
        @DisplayName("owner: everyone with what they are, a link to manage each of the others, the invite and the place-holding form")
        void list_owner() throws Exception {
            String html = body(mockMvc.perform(htmx(get(page())))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.LIST_FRAGMENT)));

            assertThat(html).doesNotContain("<html").doesNotContain("trip-overview-page");
            assertThat(html).contains("data-sheet-title=\"成員\"").contains("data-sheet-address=\"" + page() + "\"");
            assertThat(html).contains("4 人，1 位還沒加入");
            // The owner first, then who has joined in the trip's order, then who is waiting
            assertThat(html.indexOf("小明")).isLessThan(html.indexOf("大輝"));
            assertThat(html.indexOf("大輝")).isLessThan(html.indexOf("美香"));
            assertThat(html.indexOf("美香")).isLessThan(html.indexOf("阿哲"));
            assertThat(html).contains("<b>小明</b><span>（你）</span>");
            assertThat(html).contains("建立者").contains("編輯者").contains("檢視者").contains("還沒加入");
            // Oneself is not managed; the others are
            assertThat(html).doesNotContain("href=\"" + page() + "/" + userId + "\"");
            assertThat(html).contains("href=\"" + page() + "/" + meikaId + "\"")
                    .contains("href=\"" + page() + "/" + dahuiId + "\"")
                    .contains("href=\"" + page() + "/" + ghostId + "\"");
            assertThat(html).contains("data-testid=\"member-invite-create\"").contains("hx-post=\"" + page() + "/invite\"");
            assertThat(html).contains("data-testid=\"member-waiting-form\"").doesNotContain("<details open");
            assertThat(html).doesNotContain("member-leave");
        }

        @Test
        @DisplayName("a link in use is shown with its last moment in the reader's time zone, not the button that makes one")
        void list_withLink() throws Exception {
            when(inviteLinkService.getActiveInviteLinks(tripId, userId)).thenReturn(List.of(link()));

            String html = body(mockMvc.perform(htmx(get(page()))
                            .cookie(new jakarta.servlet.http.Cookie(ViewerTime.COOKIE, "Asia/Tokyo")))
                    .andExpect(status().isOk()));

            assertThat(html).contains("value=\"https://wego.example/invite/tok\"");
            assertThat(html).contains("11/29 週日 15:30 前有效");
            assertThat(html).contains("data-copy=\"member-invite-link\"");
            assertThat(html).doesNotContain("member-invite-create");
        }

        @Test
        @DisplayName("editor: may invite and leave; manages nobody")
        void list_editor() throws Exception {
            as(Role.EDITOR);

            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).doesNotContain(page() + "/" + meikaId).doesNotContain(page() + "/" + ghostId);
            assertThat(html).contains("data-testid=\"member-invite-create\"");
            assertThat(html).doesNotContain("member-waiting-form");
            assertThat(html).contains("hx-post=\"" + page() + "/leave\"").contains("hx-confirm=\"離開「東京四天」？\"");
        }

        @Test
        @DisplayName("viewer: sees everyone and may leave; no invite, and the links are not even read")
        void list_viewer() throws Exception {
            as(Role.VIEWER);

            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).contains("美香").contains("阿哲");
            assertThat(html).doesNotContain("member-invite").doesNotContain("member-waiting-form");
            assertThat(html).contains("data-testid=\"member-leave\"");
            verifyNoInteractions(inviteLinkService);
        }

        @Test
        @DisplayName("opened directly: the overview with the sheet open over it")
        void list_wholePage() throws Exception {
            String html = body(mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view")));

            assertThat(html).contains("data-testid=\"trip-overview-page\"");
            assertThat(html).containsPattern("<wego-sheet id=\"route-sheet\"[^>]*open=\"open\"[^>]*data-close-href=\"/trips/" + tripId + "\"");
            assertThat(html).contains("data-testid=\"member-sheet\"");
            // The page's own parts are not marked as out-of-band
            assertThat(html).doesNotContain("hx-swap-oob");
        }

        @Test
        @DisplayName("of several links the one that makes editors is shown; one that only lets people look says so")
        void list_whichLink() throws Exception {
            InviteLinkResponse viewing = InviteLinkResponse.builder().inviteUrl("https://wego.example/invite/look")
                    .role(Role.VIEWER).expiresAt(Instant.parse("2026-11-29T06:30:00Z")).build();
            InviteLinkResponse editing = InviteLinkResponse.builder().inviteUrl("https://wego.example/invite/edit")
                    .role(Role.EDITOR).expiresAt(Instant.parse("2026-11-29T06:30:00Z")).build();

            when(inviteLinkService.getActiveInviteLinks(tripId, userId)).thenReturn(List.of(viewing, editing));
            String both = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));
            assertThat(both).contains("value=\"https://wego.example/invite/edit\"").contains("用連結加入的人是編輯者。")
                    .doesNotContain("invite/look");

            when(inviteLinkService.getActiveInviteLinks(tripId, userId)).thenReturn(List.of(viewing));
            String one = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));
            assertThat(one).contains("value=\"https://wego.example/invite/look\"").contains("用連結加入的人是檢視者。");
        }

        @Test
        @DisplayName("the invite links cannot be read: everyone is still shown")
        void list_linksUnreadable() throws Exception {
            when(inviteLinkService.getActiveInviteLinks(tripId, userId)).thenThrow(new IllegalStateException("db"));

            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).contains("美香").contains("data-testid=\"member-invite-create\"");
        }

        @Test
        @DisplayName("a trip that cannot be opened: the trip list says so — also when htmx asked")
        void list_noTrip() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));

            // A redirect would be followed inside the htmx request and the message lost
            MvcResult result = mockMvc.perform(htmx(get(page())))
                    .andExpect(status().isOk())
                    .andExpect(header().string("HX-Redirect", "/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND))
                    .andReturn();
            assertThat(result.getResponse().getContentAsString()).isBlank();
        }
    }

    @Nested
    @DisplayName("GET /members/{memberId}")
    class PersonTests {

        @Test
        @DisplayName("owner, someone who has joined: their role to change and the way out")
        void person_joined() throws Exception {
            String address = page() + "/" + meikaId;

            String html = body(mockMvc.perform(htmx(get(address)))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.PERSON_FRAGMENT)));

            assertThat(html).contains("data-sheet-title=\"美香\"").contains("data-sheet-address=\"" + address + "\"");
            assertThat(html).containsPattern("<a class=\"mem-back\" href=\"" + page() + "\" data-sheet-link");
            assertThat(html).contains("hx-post=\"" + address + "/role\"");
            assertThat(html).containsPattern("<input type=\"radio\" id=\"member-role-editor\" name=\"role\" value=\"EDITOR\"[^>]*checked");
            assertThat(html).doesNotContainPattern("<input type=\"radio\" id=\"member-role-viewer\"[^>]*checked");
            assertThat(html).contains("hx-post=\"" + address + "/remove\"").contains("hx-confirm=\"把美香移出行程？\"")
                    .contains("data-confirm-danger");
            assertThat(html).doesNotContain("member-merge");
        }

        @Test
        @DisplayName("a viewer's role is shown as it is")
        void person_viewer() throws Exception {
            String html = body(mockMvc.perform(htmx(get(page() + "/" + dahuiId))).andExpect(status().isOk()));

            assertThat(html).containsPattern("<input type=\"radio\" id=\"member-role-viewer\" name=\"role\" value=\"VIEWER\"[^>]*checked");
        }

        @Test
        @DisplayName("owner, someone without an account: whom their records can go to (not the owner), and removing them")
        void person_waiting() throws Exception {
            String address = page() + "/" + ghostId;

            String html = body(mockMvc.perform(htmx(get(address))).andExpect(status().isOk()));

            assertThat(html).contains("還沒加入").doesNotContain("member-role-form");
            assertThat(html).contains("hx-post=\"" + address + "/merge\"");
            assertThat(html).contains("<option value=\"" + meikaId + "\">美香</option>")
                    .contains("<option value=\"" + dahuiId + "\">大輝</option>")
                    .doesNotContain("<option value=\"" + userId + "\"");
            assertThat(html).contains("hx-post=\"" + address + "/remove\"").contains("hx-confirm=\"把阿哲從行程移除？\"");
        }

        @Test
        @DisplayName("nobody else has joined: no merge form, and why")
        void person_waitingAlone() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(TripResponse.builder().id(tripId).title("東京四天")
                    .members(List.of(
                            TripResponse.MemberSummary.builder().userId(userId).nickname("小明").role(Role.OWNER).build(),
                            TripResponse.MemberSummary.builder().userId(ghostId).nickname("阿哲").isGhost(true).build()))
                    .build());

            String html = body(mockMvc.perform(htmx(get(page() + "/" + ghostId))).andExpect(status().isOk()));

            assertThat(html).doesNotContain("member-merge-form").contains("等本人用邀請連結加入之後");
        }

        @Test
        @DisplayName("opened directly: the overview with the person in the open sheet")
        void person_wholePage() throws Exception {
            String html = body(mockMvc.perform(get(page() + "/" + meikaId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view")));

            assertThat(html).contains("data-testid=\"trip-overview-page\"").contains("data-testid=\"member-person\"");
            assertThat(html).containsPattern("id=\"route-sheet-title\"[^>]*>美香<");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"EDITOR", "VIEWER"})
        @DisplayName("someone who does not own the trip is sent to everyone")
        void person_notOwner(Role role) throws Exception {
            as(role);

            mockMvc.perform(get(page() + "/" + dahuiId).with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl(page()));
        }

        @Test
        @DisplayName("nothing to manage — oneself, or someone who is not in the trip: sent to everyone")
        void person_nothingToManage() throws Exception {
            mockMvc.perform(get(page() + "/" + userId).with(oidcLogin()))
                    .andExpect(redirectedUrl(page()));
            mockMvc.perform(get(page() + "/" + UUID.randomUUID()).with(oidcLogin()))
                    .andExpect(redirectedUrl(page()));
        }
    }

    @Nested
    @DisplayName("POST /members/invite")
    class InviteTests {

        @Test
        @DisplayName("makes a link for an editor that lasts seven days, and answers with everyone")
        void invite_makesLink() throws Exception {
            when(inviteLinkService.getActiveInviteLinks(tripId, userId)).thenReturn(List.of(link()));

            MvcResult result = mockMvc.perform(htmx(post(page() + "/invite")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.LIST_FRAGMENT))
                    .andReturn();

            ArgumentCaptor<CreateInviteLinkRequest> request = ArgumentCaptor.forClass(CreateInviteLinkRequest.class);
            verify(inviteLinkService).createInviteLink(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getRole()).isEqualTo(Role.EDITOR);
            assertThat(request.getValue().getExpiryDays()).isEqualTo(7);
            String html = result.getResponse().getContentAsString();
            assertThat(html).contains("https://wego.example/invite/tok").doesNotContain("hx-swap-oob");
            assertThat(noticeMessage(result)).isEqualTo("邀請連結好了，複製後傳給朋友。");
        }

        @Test
        @DisplayName("without JavaScript: back to everyone with the message")
        void invite_plain() throws Exception {
            mockMvc.perform(plain(post(page() + "/invite")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "邀請連結好了，複製後傳給朋友。"));
        }

        @Test
        @DisplayName("viewer: refused")
        void invite_viewer() throws Exception {
            as(Role.VIEWER);
            when(inviteLinkService.createInviteLink(eq(tripId), any(), eq(userId)))
                    .thenThrow(new ForbiddenException("您沒有權限建立邀請連結"));

            mockMvc.perform(htmx(post(page() + "/invite"))).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("the share link")
    class ShareTests {

        private static final String ADDRESS = "https://wego.example/share/tok-share";

        @Test
        @DisplayName("a trip that is not shared: what sharing means, and the button that starts it")
        void list_notShared() throws Exception {
            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).contains("data-testid=\"member-share\"");
            assertThat(html).contains("拿到連結的人不用登入，就能看這個行程的全部內容，包含花費與文件，但不能修改。");
            assertThat(html).contains("data-testid=\"member-share-start\"").contains("hx-post=\"" + page() + "/share\"");
            assertThat(html).doesNotContain("member-share-on").doesNotContain("member-share-link")
                    .doesNotContain("member-share-stop");
        }

        @Test
        @DisplayName("a shared trip: that it is shared, the address to copy, and the way to stop, which asks first")
        void list_shared() throws Exception {
            when(shareLinkService.addressOf(tripId, userId)).thenReturn(Optional.of(ADDRESS));

            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).contains("data-testid=\"member-share-on\"").contains("分享中");
            assertThat(html).contains("value=\"" + ADDRESS + "\"").contains("data-copy=\"member-share-link\"");
            assertThat(html).contains("hx-post=\"" + page() + "/share/stop\"").contains("hx-confirm=\"停止分享？\"")
                    .contains("data-confirm-danger");
            assertThat(html).doesNotContain("member-share-start");
        }

        @Test
        @DisplayName("editor: may share and stop, like the owner")
        void list_editor() throws Exception {
            as(Role.EDITOR);
            when(shareLinkService.addressOf(tripId, userId)).thenReturn(Optional.of(ADDRESS));

            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).contains("data-testid=\"member-share-stop\"");
        }

        @Test
        @DisplayName("viewer: nothing about the share link, and the address is not even read")
        void list_viewer() throws Exception {
            as(Role.VIEWER);

            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).doesNotContain("member-share");
            verify(shareLinkService, never()).addressOf(any(), any());
        }

        @Test
        @DisplayName("the address cannot be read: the people are still shown")
        void list_addressFails() throws Exception {
            when(shareLinkService.addressOf(tripId, userId)).thenThrow(new IllegalStateException("database"));

            String html = body(mockMvc.perform(htmx(get(page()))).andExpect(status().isOk()));

            assertThat(html).contains("美香").contains("data-testid=\"member-share-start\"");
        }

        @Test
        @DisplayName("sharing answers with everyone and the overview's parts, which now say that the trip is shared")
        void share_starts() throws Exception {
            when(shareLinkService.addressOf(tripId, userId)).thenReturn(Optional.of(ADDRESS));
            when(shareLinkService.isShared(tripId, userId)).thenReturn(true);

            MvcResult result = mockMvc.perform(htmx(post(page() + "/share")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.CHANGED_FRAGMENT))
                    .andReturn();

            verify(shareLinkService).start(tripId, userId);
            String html = result.getResponse().getContentAsString().replaceAll("\\s+", " ");
            assertThat(html).contains(ADDRESS);
            assertOverviewParts(html);
            assertThat(html).contains("data-testid=\"trip-shared\"").contains("連結分享中");
            assertThat(noticeMessage(result)).isEqualTo("分享連結好了，複製後傳給要看的人。");
        }

        @Test
        @DisplayName("stopping answers the same way, without the address and without the word on the board")
        void share_stops() throws Exception {
            MvcResult result = mockMvc.perform(htmx(post(page() + "/share/stop")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.CHANGED_FRAGMENT))
                    .andReturn();

            verify(shareLinkService).stop(tripId, userId);
            String html = result.getResponse().getContentAsString().replaceAll("\\s+", " ");
            assertThat(html).contains("data-testid=\"member-share-start\"").doesNotContain("trip-shared");
            assertOverviewParts(html);
            assertThat(noticeMessage(result)).isEqualTo("已停止分享，原本的連結不能用了。");
        }

        @Test
        @DisplayName("without JavaScript: back to everyone with the message")
        void share_plain() throws Exception {
            mockMvc.perform(plain(post(page() + "/share")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "分享連結好了，複製後傳給要看的人。"));
            mockMvc.perform(plain(post(page() + "/share/stop")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已停止分享，原本的連結不能用了。"));
        }

        @Test
        @DisplayName("viewer: refused, both ways")
        void share_viewer() throws Exception {
            as(Role.VIEWER);
            when(shareLinkService.start(tripId, userId)).thenThrow(new ForbiddenException("您沒有權限分享這個行程"));
            doThrow(new ForbiddenException("您沒有權限分享這個行程"))
                    .when(shareLinkService).stop(tripId, userId);

            mockMvc.perform(htmx(post(page() + "/share"))).andExpect(status().isForbidden());
            mockMvc.perform(htmx(post(page() + "/share/stop"))).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("POST /members/waiting")
    class WaitingTests {

        @Test
        @DisplayName("gives the person a place and answers with everyone and the overview's parts")
        void waiting_adds() throws Exception {
            when(ghostMemberService.createGhostMember(tripId, "阿明", "大學同學", userId))
                    .thenReturn(GhostMember.builder().id(UUID.randomUUID()).tripId(tripId).displayName("阿明").build());

            MvcResult result = mockMvc.perform(htmx(post(page() + "/waiting")).param("name", " 阿明 ").param("note", "大學同學"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.CHANGED_FRAGMENT))
                    .andReturn();

            String html = result.getResponse().getContentAsString().replaceAll("\\s+", " ");
            assertThat(html).contains("data-testid=\"member-sheet\"").doesNotContain("<details open");
            assertOverviewParts(html);
            assertThat(noticeMessage(result)).isEqualTo("已加入：阿明");
            // Read again after the change: its members are what changed
            verify(tripService, times(2)).getTrip(tripId, userId);
        }

        @Test
        @DisplayName("no name: said at the field, the form stays open, nothing is made")
        void waiting_noName() throws Exception {
            String html = body(mockMvc.perform(htmx(post(page() + "/waiting")).param("name", "  ").param("note", "大學同學"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.LIST_FRAGMENT)));

            assertThat(html).contains("<details class=\"mem-more\" data-testid=\"member-waiting\" open");
            assertThat(html).containsPattern("id=\"member-waiting-name\"[^>]*aria-invalid=\"true\"");
            assertThat(html).contains(MemberWebController.NAME_NEEDED).contains("value=\"大學同學\"");
            verifyNoInteractions(ghostMemberService);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "DUPLICATE_GHOST_NAME, 已經有人叫這個名字了，換一個寫法。",
                "MEMBER_LIMIT_EXCEEDED, 這個行程的人數已經到上限，沒辦法再加人。",
                "INVALID_NAME, 寫上名字。",
                "SOMETHING_ELSE, 沒有加進去，請再試一次。"})
        @DisplayName("a name the service refuses: why, in the page's words, with what was typed")
        void waiting_refused(String code, String message) throws Exception {
            when(ghostMemberService.createGhostMember(tripId, "阿哲", null, userId))
                    .thenThrow(new ValidationException(code, "service wording"));

            String html = body(mockMvc.perform(htmx(post(page() + "/waiting")).param("name", "阿哲"))
                    .andExpect(status().isOk()));

            assertThat(html).contains(message).doesNotContain("service wording");
            assertThat(html).containsPattern("id=\"member-waiting-name\"[^>]*value=\"阿哲\"");
        }

        @Test
        @DisplayName("without JavaScript: the overview again with the form and what is wrong; saved: a redirect")
        void waiting_plain() throws Exception {
            String html = body(mockMvc.perform(plain(post(page() + "/waiting")).param("name", ""))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view")));
            assertThat(html).contains("data-testid=\"trip-overview-page\"").contains(MemberWebController.NAME_NEEDED);

            when(ghostMemberService.createGhostMember(tripId, "阿明", null, userId))
                    .thenReturn(GhostMember.builder().id(UUID.randomUUID()).tripId(tripId).displayName("阿明").build());
            mockMvc.perform(plain(post(page() + "/waiting")).param("name", "阿明"))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已加入：阿明"));
        }

        @Test
        @DisplayName("editor: refused")
        void waiting_editor() throws Exception {
            as(Role.EDITOR);
            when(ghostMemberService.createGhostMember(tripId, "阿明", null, userId))
                    .thenThrow(new ForbiddenException("只有行程擁有者可以新增虛擬成員"));

            mockMvc.perform(htmx(post(page() + "/waiting")).param("name", "阿明")).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("POST /members/{memberId}/role")
    class RoleTests {

        @Test
        @DisplayName("changes the role and answers with everyone; the overview shows no roles and is left alone")
        void role_changes() throws Exception {
            MvcResult result = mockMvc.perform(htmx(post(page() + "/" + meikaId + "/role")).param("role", "VIEWER"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.LIST_FRAGMENT))
                    .andReturn();

            verify(tripService).changeMemberRole(tripId, meikaId, Role.VIEWER, userId);
            assertThat(result.getResponse().getContentAsString()).contains("data-sheet-address=\"" + page() + "\"")
                    .doesNotContain("hx-swap-oob");
            assertThat(noticeMessage(result)).isEqualTo("已把美香改成檢視者");
        }

        @Test
        @DisplayName("without JavaScript: back to everyone with the message")
        void role_plain() throws Exception {
            mockMvc.perform(plain(post(page() + "/" + dahuiId + "/role")).param("role", "EDITOR"))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已把大輝改成編輯者"));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"EDITOR", "VIEWER"})
        @DisplayName("someone who does not own the trip: refused")
        void role_notOwner(Role role) throws Exception {
            as(role);
            doThrow(new ForbiddenException("只有行程建立者可以變更成員角色"))
                    .when(tripService).changeMemberRole(tripId, dahuiId, Role.EDITOR, userId);

            mockMvc.perform(htmx(post(page() + "/" + dahuiId + "/role")).param("role", "EDITOR"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("a role that cannot be given, or is not one: 400")
        void role_invalid() throws Exception {
            doThrow(new ValidationException("INVALID_ROLE_CHANGE", "無法將角色變更為 OWNER"))
                    .when(tripService).changeMemberRole(tripId, meikaId, Role.OWNER, userId);

            mockMvc.perform(htmx(post(page() + "/" + meikaId + "/role")).param("role", "OWNER"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(htmx(post(page() + "/" + meikaId + "/role")).param("role", "BOSS"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("someone who is not in the trip: 404, nothing is changed")
        void role_unknown() throws Exception {
            mockMvc.perform(htmx(post(page() + "/" + UUID.randomUUID() + "/role")).param("role", "VIEWER"))
                    .andExpect(status().isNotFound());

            verify(tripService, never()).changeMemberRole(any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("POST /members/{memberId}/remove")
    class RemoveTests {

        @Test
        @DisplayName("someone who has joined: taken out; everyone and the overview's parts come back")
        void remove_joined() throws Exception {
            MvcResult result = mockMvc.perform(htmx(post(page() + "/" + meikaId + "/remove")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.CHANGED_FRAGMENT))
                    .andReturn();

            verify(tripService).removeMember(tripId, meikaId, userId);
            verifyNoInteractions(ghostMemberService);
            assertOverviewParts(result.getResponse().getContentAsString().replaceAll("\\s+", " "));
            assertThat(noticeMessage(result)).isEqualTo("已移出行程：美香");
        }

        @Test
        @DisplayName("someone without an account: removed through the service that knows about their records")
        void remove_waiting() throws Exception {
            MvcResult result = mockMvc.perform(htmx(post(page() + "/" + ghostId + "/remove")))
                    .andExpect(status().isOk())
                    .andReturn();

            verify(ghostMemberService).removeGhostMember(tripId, ghostId, userId);
            verify(tripService, never()).removeMember(any(), any(), any());
            assertThat(noticeMessage(result)).isEqualTo("已移出行程：阿哲");
        }

        @Test
        @DisplayName("someone without an account who has expenses stays: the person again with why")
        void remove_waitingWithRecords() throws Exception {
            doThrow(new BusinessException("GHOST_HAS_EXPENSES", "此虛擬成員已參與分帳"))
                    .when(ghostMemberService).removeGhostMember(tripId, ghostId, userId);

            String html = body(mockMvc.perform(htmx(post(page() + "/" + ghostId + "/remove")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.PERSON_FRAGMENT)));
            assertThat(html).containsPattern("<p class=\"mem-wrong\" role=\"alert\"[^>]*>" + MemberWebController.HAS_RECORDS)
                    .doesNotContain("虛擬成員");

            mockMvc.perform(plain(post(page() + "/" + ghostId + "/remove")))
                    .andExpect(redirectedUrl(page() + "/" + ghostId))
                    .andExpect(flash().attribute("error", MemberWebController.HAS_RECORDS));
        }

        @Test
        @DisplayName("anything else the service refuses is not explained away: 403 stays 403, 400 stays 400")
        void remove_refused() throws Exception {
            doThrow(new ForbiddenException("只有行程擁有者可以移除虛擬成員"))
                    .when(ghostMemberService).removeGhostMember(tripId, ghostId, userId);
            mockMvc.perform(htmx(post(page() + "/" + ghostId + "/remove"))).andExpect(status().isForbidden());

            doThrow(new BusinessException("GHOST_ALREADY_MERGED", "此虛擬成員已被合併"))
                    .when(ghostMemberService).removeGhostMember(tripId, ghostId, userId);
            mockMvc.perform(htmx(post(page() + "/" + ghostId + "/remove"))).andExpect(status().isBadRequest());

            as(Role.EDITOR);
            doThrow(new ForbiddenException("只有行程建立者可以移除成員")).when(tripService).removeMember(tripId, dahuiId, userId);
            mockMvc.perform(htmx(post(page() + "/" + dahuiId + "/remove"))).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("oneself: 400 — leaving has its own address")
        void remove_self() throws Exception {
            as(Role.EDITOR);

            mockMvc.perform(htmx(post(page() + "/" + userId + "/remove"))).andExpect(status().isBadRequest());

            verify(tripService, never()).removeMember(any(), any(), any());
        }

        @Test
        @DisplayName("without JavaScript: back to everyone with the message")
        void remove_plain() throws Exception {
            mockMvc.perform(plain(post(page() + "/" + dahuiId + "/remove")))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已移出行程：大輝"));
        }
    }

    @Nested
    @DisplayName("POST /members/{memberId}/merge")
    class MergeTests {

        @Test
        @DisplayName("gives the records to the chosen member; everyone and the overview's parts come back")
        void merge_merges() throws Exception {
            MvcResult result = mockMvc.perform(htmx(post(page() + "/" + ghostId + "/merge")).param("target", meikaId.toString()))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.CHANGED_FRAGMENT))
                    .andReturn();

            verify(ghostMemberService).mergeGhostToUser(tripId, ghostId, meikaId, userId);
            assertOverviewParts(result.getResponse().getContentAsString().replaceAll("\\s+", " "));
            assertThat(noticeMessage(result)).isEqualTo("已把阿哲的紀錄併給美香");
        }

        @Test
        @DisplayName("nobody chosen: the person again with what to do; nothing is merged")
        void merge_noTarget() throws Exception {
            String html = body(mockMvc.perform(htmx(post(page() + "/" + ghostId + "/merge")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(MemberWebController.PERSON_FRAGMENT)));

            assertThat(html).contains(MemberWebController.TARGET_NEEDED);
            verifyNoInteractions(ghostMemberService);
        }

        @Test
        @DisplayName("the service refuses the member chosen: the person again, in the page's words")
        void merge_refused() throws Exception {
            doThrow(new ValidationException("CANNOT_MERGE_TO_OWNER", "不能將虛擬成員合併給行程擁有者"))
                    .when(ghostMemberService).mergeGhostToUser(tripId, ghostId, meikaId, userId);

            String html = body(mockMvc.perform(htmx(post(page() + "/" + ghostId + "/merge")).param("target", meikaId.toString()))
                    .andExpect(status().isOk()));
            assertThat(html).contains(MemberWebController.NOT_MERGED).doesNotContain("虛擬成員");

            mockMvc.perform(plain(post(page() + "/" + ghostId + "/merge")).param("target", meikaId.toString()))
                    .andExpect(redirectedUrl(page() + "/" + ghostId))
                    .andExpect(flash().attribute("error", MemberWebController.NOT_MERGED));
        }

        @Test
        @DisplayName("someone who has an account cannot be merged away: 404")
        void merge_notWaiting() throws Exception {
            mockMvc.perform(htmx(post(page() + "/" + dahuiId + "/merge")).param("target", meikaId.toString()))
                    .andExpect(status().isNotFound());

            verifyNoInteractions(ghostMemberService);
        }

        @Test
        @DisplayName("someone who does not own the trip: refused")
        void merge_notOwner() throws Exception {
            as(Role.EDITOR);
            doThrow(new ForbiddenException("只有行程擁有者可以合併成員"))
                    .when(ghostMemberService).mergeGhostToUser(tripId, ghostId, dahuiId, userId);

            mockMvc.perform(htmx(post(page() + "/" + ghostId + "/merge")).param("target", dahuiId.toString()))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("POST /members/leave")
    class LeaveTests {

        @Test
        @DisplayName("leaves, and the trip list says so")
        void leave_plain() throws Exception {
            as(Role.EDITOR);

            mockMvc.perform(plain(post(page() + "/leave")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("success", "已離開：東京四天"));

            verify(tripService).removeMember(tripId, userId, userId);
        }

        @Test
        @DisplayName("asked by htmx: the page is told to go to the trip list, and the message waits there")
        void leave_htmx() throws Exception {
            as(Role.VIEWER);

            MvcResult result = mockMvc.perform(htmx(post(page() + "/leave")))
                    .andExpect(status().isOk())
                    .andExpect(header().string("HX-Redirect", "/trips"))
                    .andExpect(flash().attribute("success", "已離開：東京四天"))
                    .andReturn();

            assertThat(result.getResponse().getContentAsString()).isBlank();
            verify(tripService).removeMember(tripId, userId, userId);
        }

        @Test
        @DisplayName("the owner cannot leave: refused")
        void leave_owner() throws Exception {
            doThrow(new ForbiddenException("無法移除行程建立者")).when(tripService).removeMember(tripId, userId, userId);

            mockMvc.perform(htmx(post(page() + "/leave"))).andExpect(status().isForbidden());
        }
    }
}
