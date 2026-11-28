package com.wego.controller.web;

import com.wego.dto.response.PaymentResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.security.UserPrincipal;
import com.wego.service.SettlementService;
import com.wego.service.SettlementViewHelper;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for {@link SettlementWebController}.
 *
 * @contract
 *   - The settling page: what it shows in each state, to someone who may edit and to a viewer
 *   - Marking a payment as paid (the amount on the card is recorded) and taking it back
 *     (the record is deleted): the board for htmx, a redirect for a plain form post; what is
 *     said when the trip no longer asks for the payment
 *   - 200 / 403 / 404 for every address
 */
@WebMvcTest(SettlementWebController.class)
@Import(SettlementViewHelper.class)
@ActiveProfiles("test")
class SettlementWebControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
    private SettlementService settlementService;

    private UUID userId;
    private UUID mika;
    private UUID daiki;
    private UUID tripId;
    private UUID record;
    private UserPrincipal testPrincipal;
    private TripResponse testTrip;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        mika = UUID.randomUUID();
        daiki = UUID.randomUUID();
        tripId = UUID.randomUUID();
        record = UUID.randomUUID();

        User testUser = User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("小明")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-id")
                .build();
        testPrincipal = new UserPrincipal(testUser);

        testTrip = TripResponse.builder()
                .id(tripId)
                .title("Tokyo Trip")
                .startDate(LocalDate.now().minusDays(1))
                .endDate(LocalDate.now().plusDays(2))
                .baseCurrency("JPY")
                .members(List.of(member(userId, "小明", Role.OWNER, false), member(mika, "美香", Role.EDITOR, false),
                        member(daiki, "大輝", Role.VIEWER, true)))
                .build();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
    }

    private static TripResponse.MemberSummary member(UUID id, String name, Role role, boolean ghost) {
        return TripResponse.MemberSummary.builder().userId(id).nickname(name).role(role).isGhost(ghost).build();
    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true").with(oidcLogin()).with(csrf());
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private String page() {
        return "/trips/" + tripId + "/settlement";
    }

    private SettlementResponse.SettlementItemResponse pays(UUID from, String fromName, UUID to, String toName, String amount) {
        return SettlementResponse.SettlementItemResponse.builder()
                .fromUserId(from).fromUserName(fromName).toUserId(to).toUserName(toName).amount(new BigDecimal(amount)).build();
    }

    private SettlementResponse settlement(int expenses, String total, SettlementResponse.SettlementItemResponse... open) {
        return SettlementResponse.builder().settlements(List.of(open)).totalExpenses(new BigDecimal(total))
                .baseCurrency("JPY").expenseCount(expenses).build();
    }

    private PaymentResponse paid(UUID id, UUID from, String fromName, UUID to, String toName, String amount) {
        return PaymentResponse.builder().id(id)
                .fromUserId(from).fromUserName(fromName).toUserId(to).toUserName(toName)
                .amount(new BigDecimal(amount)).currency("JPY").build();
    }

    private void stands(SettlementResponse settlement, PaymentResponse... paid) {
        when(settlementService.calculateSettlement(tripId, userId)).thenReturn(settlement);
        when(settlementService.getPayments(tripId, userId)).thenReturn(List.of(paid));
    }

    private SettlementViewHelper.Board boardOf(MvcResult result) {
        return (SettlementViewHelper.Board) result.getModelAndView().getModel().get("board");
    }

    @Nested
    @DisplayName("GET /settlement")
    class PageTests {

        @Test
        @DisplayName("an open page asking again (X-WeGo-Refresh) gets the board alone, not a page")
        void page_refresh() throws Exception {
            stands(settlement(4, "90000", pays(mika, "美香", userId, "小明", "12400")));

            ResultActions result = mockMvc.perform(get(page()).with(oidcLogin()).header("X-WeGo-Refresh", "1"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(SettlementWebController.BOARD_FRAGMENT));

            assertThat(body(result))
                    .contains("id=\"settle-board\"", "¥12,400")
                    .contains("data-live-area=\"expenses members trip\"", "data-live-href=\"" + page() + "\"")
                    .doesNotContain("<html");
        }

        @Test
        @DisplayName("payments still to be made and payments already marked, each with its action")
        void page_openAndPaid() throws Exception {
            stands(settlement(4, "90000", pays(mika, "美香", userId, "小明", "12400.50"), pays(daiki, "大輝", mika, "美香", "8150")),
                    paid(record, daiki, "大輝", userId, "小明", "3000"));

            ResultActions result = mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/settlement"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attribute("canEdit", true))
                    .andExpect(model().attribute("tripBase", "/trips/" + tripId))
                    .andExpect(model().attribute("settleBase", page()));
            String html = body(result);

            SettlementViewHelper.Board board = boardOf(result.andReturn());
            assertThat(board.state()).isEqualTo(SettlementViewHelper.STATE_OPEN);
            assertThat(board.open()).hasSize(2);
            assertThat(board.paid()).hasSize(1);
            assertThat(html)
                    .contains("data-page=\"settlement\"", "id=\"settle-board\"", "data-state=\"open\"")
                    .contains("還有 2 筆要付", "¥12,401", "¥8,150", "¥3,000", "¥90,000", "你會收到", "你收到了")
                    .contains("href=\"/trips/" + tripId + "/expenses\"")
                    // marking: a form that also works without JavaScript, sent with htmx into the board
                    .contains("action=\"" + page() + "/settle\"", "hx-post=\"" + page() + "/settle\"", "hx-target=\"#settle-board\"")
                    .contains("name=\"from\" value=\"" + mika + "\"", "name=\"to\" value=\"" + userId + "\"")
                    // the amount goes back to the cent, not as it is printed
                    .contains("name=\"amount\" value=\"12400.50\"")
                    .contains("aria-label=\"標記已付：美香付給小明 ¥12,401\"")
                    // taking back names the record
                    .contains("action=\"" + page() + "/unsettle\"", "aria-label=\"改回未付：大輝付給小明 ¥3,000\"")
                    .contains("name=\"payment\" value=\"" + record + "\"")
                    .contains("data-testid=\"settle-card\"", "data-testid=\"settle-card-paid\"", "data-paid=\"true\"")
                    .doesNotContain("data-testid=\"settle-problem\"", "data-testid=\"settle-failed\"", "location.reload", "onclick=");
        }

        @Test
        @DisplayName("someone who can only look sees the payments, without the actions")
        void page_viewer() throws Exception {
            testTrip.setMembers(List.of(member(userId, "小明", Role.VIEWER, false), member(mika, "美香", Role.OWNER, false)));
            stands(settlement(2, "9000", pays(userId, "小明", mika, "美香", "3000")), paid(record, mika, "美香", userId, "小明", "100"));

            String html = body(mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("canEdit", false)));

            assertThat(html).contains("你要付", "¥3,000", "data-testid=\"settle-card-paid\"")
                    .doesNotContain("data-testid=\"settle-pay\"", "data-testid=\"settle-undo\"", "/settle\"", "/unsettle\"");
        }

        @Test
        @DisplayName("everything paid, nobody owing, nothing recorded: each says so")
        void page_states() throws Exception {
            stands(settlement(2, "9000"), paid(record, mika, "美香", userId, "小明", "3000"));
            assertThat(body(mockMvc.perform(get(page()).with(oidcLogin())).andExpect(status().isOk())))
                    .contains("data-state=\"done\"", "全部結清", "data-testid=\"settle-paid\"")
                    .doesNotContain("data-testid=\"settle-open\"");

            stands(settlement(2, "9000"));
            assertThat(body(mockMvc.perform(get(page()).with(oidcLogin())).andExpect(status().isOk())))
                    .contains("data-state=\"even\"", "沒有人欠誰")
                    .doesNotContain("data-testid=\"settle-open\"", "data-testid=\"settle-paid\"");

            stands(settlement(0, "0"));
            assertThat(body(mockMvc.perform(get(page()).with(oidcLogin())).andExpect(status().isOk())))
                    .contains("data-state=\"none\"", "還沒有帳要結", "data-testid=\"settle-to-expenses\"")
                    .doesNotContain("data-testid=\"settle-figures\"");
        }

        @Test
        @DisplayName("a rate that could not be looked up is said on the page")
        void page_warning() throws Exception {
            SettlementResponse settlement = settlement(1, "100", pays(mika, "美香", userId, "小明", "50"));
            settlement.setConversionWarnings(List.of("USD → JPY 匯率服務不可用，使用原始金額"));
            stands(settlement);

            assertThat(body(mockMvc.perform(get(page()).with(oidcLogin())).andExpect(status().isOk())))
                    .contains("data-testid=\"settle-warning\"", "有外幣現在查不到匯率")
                    .doesNotContain("匯率服務不可用");
        }

        @Test
        @DisplayName("figures that cannot be worked out: the page still opens and says so, without the reason")
        void page_failed() throws Exception {
            when(settlementService.calculateSettlement(tripId, userId)).thenThrow(new IllegalStateException("db is down"));

            String html = body(mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/settlement")));

            assertThat(html).contains("data-testid=\"settle-failed\"", "role=\"alert\"", "現在算不出誰該付給誰")
                    .doesNotContain("db is down");
        }

        @Test
        @DisplayName("not a member - 403")
        void page_forbidden() throws Exception {
            when(settlementService.calculateSettlement(tripId, userId)).thenThrow(new ForbiddenException("No permission"));

            mockMvc.perform(get(page()).with(oidcLogin())).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void page_tripNotFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(page()).with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }

        @Test
        @DisplayName("not signed in - to the sign-in page")
        void page_notSignedIn() throws Exception {
            mockMvc.perform(get(page())).andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("POST /settlement/settle")
    class MarkTests {

        private MockHttpServletRequestBuilder marking(MockHttpServletRequestBuilder request, String amount) {
            return request.param("from", mika.toString()).param("to", userId.toString()).param("amount", amount);
        }

        @Test
        @DisplayName("htmx - the payment on the card is recorded, to the cent; the board comes back as it now is")
        void mark_htmx() throws Exception {
            when(settlementService.recordPayment(tripId, mika, userId, new BigDecimal("3000.40"), userId)).thenReturn(true);
            stands(settlement(2, "9000"), paid(record, mika, "美香", userId, "小明", "3000.40"));

            String html = body(mockMvc.perform(marking(htmx(post(page() + "/settle")), "3000.40"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: settle-board"))
                    .andExpect(model().attribute("settleProblem", (Object) null)));

            verify(settlementService).recordPayment(tripId, mika, userId, new BigDecimal("3000.40"), userId);
            assertThat(html).startsWith("<div id=\"settle-board\"")
                    .contains("data-state=\"done\"", "全部結清", "data-testid=\"settle-undo\"")
                    .doesNotContain("<html", "data-testid=\"settle-problem\"", "data-testid=\"settle-pay\"");
        }

        @Test
        @DisplayName("a plain form post - back to the page")
        void mark_plain() throws Exception {
            when(settlementService.recordPayment(tripId, mika, userId, new BigDecimal("3000"), userId)).thenReturn(true);

            mockMvc.perform(marking(post(page() + "/settle").with(oidcLogin()).with(csrf()), "3000"))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attributeCount(0));

            verify(settlementService).recordPayment(tripId, mika, userId, new BigDecimal("3000"), userId);
        }

        @Test
        @DisplayName("a payment the trip no longer asks for - nothing is recorded, and the board says so with what stands now")
        void mark_notAskedAnyMore() throws Exception {
            // someone changed an expense since the card was drawn: it now asks for 2,500
            when(settlementService.recordPayment(tripId, mika, userId, new BigDecimal("3000"), userId)).thenReturn(false);
            stands(settlement(3, "9000", pays(mika, "美香", userId, "小明", "2500")));

            String html = body(mockMvc.perform(marking(htmx(post(page() + "/settle")), "3000"))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("settleProblem", SettlementWebController.NOT_ASKED_ANY_MORE)));
            assertThat(html).contains("data-testid=\"settle-problem\"", "role=\"alert\"", "已經不在要付的清單裡", "¥2,500",
                    "data-testid=\"settle-pay\"", "name=\"amount\" value=\"2500\"");

            mockMvc.perform(marking(post(page() + "/settle").with(oidcLogin()).with(csrf()), "3000"))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("error", SettlementWebController.NOT_ASKED_ANY_MORE));
        }

        @Test
        @DisplayName("without the right to edit - 403")
        void mark_forbidden() throws Exception {
            doThrow(new ForbiddenException("No permission")).when(settlementService)
                    .recordPayment(tripId, mika, userId, new BigDecimal("3000"), userId);

            mockMvc.perform(marking(htmx(post(page() + "/settle")), "3000"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("a trip that cannot be opened, a person that is not an id, an amount that is no number or missing, no CSRF token - nothing is recorded")
        void mark_refused() throws Exception {
            mockMvc.perform(htmx(post(page() + "/settle")).param("from", "someone").param("to", userId.toString()).param("amount", "3000"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(marking(htmx(post(page() + "/settle")), "a lot"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(htmx(post(page() + "/settle")).param("from", mika.toString()).param("to", userId.toString()))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(marking(post(page() + "/settle").with(oidcLogin()), "3000"))
                    .andExpect(status().isForbidden());
            when(tripService.getTrip(tripId, userId)).thenReturn(null);
            mockMvc.perform(marking(htmx(post(page() + "/settle")), "3000"))
                    .andExpect(header().string("HX-Redirect", "/trips"));

            verify(settlementService, never()).recordPayment(any(), any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("POST /settlement/unsettle")
    class TakeBackTests {

        @Test
        @DisplayName("htmx - the record is deleted; the board comes back as it now is")
        void takeBack_htmx() throws Exception {
            when(settlementService.removePayment(tripId, record, userId)).thenReturn(true);
            stands(settlement(2, "9000", pays(mika, "美香", userId, "小明", "3000")));

            String html = body(mockMvc.perform(htmx(post(page() + "/unsettle")).param("payment", record.toString()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: settle-board")));

            verify(settlementService).removePayment(tripId, record, userId);
            assertThat(html).startsWith("<div id=\"settle-board\"")
                    .contains("data-state=\"open\"", "還有 1 筆要付", "data-testid=\"settle-pay\"")
                    .doesNotContain("<html");
        }

        @Test
        @DisplayName("a record that is already gone (taken back in another tab) - the board as it is, no message")
        void takeBack_alreadyGone() throws Exception {
            when(settlementService.removePayment(tripId, record, userId)).thenReturn(false);
            stands(settlement(2, "9000", pays(mika, "美香", userId, "小明", "3000")));

            mockMvc.perform(htmx(post(page() + "/unsettle")).param("payment", record.toString()))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("settleProblem", (Object) null));
        }

        @Test
        @DisplayName("a plain form post - back to the page")
        void takeBack_plain() throws Exception {
            mockMvc.perform(post(page() + "/unsettle").with(oidcLogin()).with(csrf()).param("payment", record.toString()))
                    .andExpect(redirectedUrl(page()));

            verify(settlementService).removePayment(tripId, record, userId);
        }

        @Test
        @DisplayName("without the right to edit - 403; a record that is no id - 400; a trip that cannot be opened - back to the trip list")
        void takeBack_refused() throws Exception {
            doThrow(new ForbiddenException("No permission")).when(settlementService).removePayment(tripId, record, userId);
            mockMvc.perform(htmx(post(page() + "/unsettle")).param("payment", record.toString()))
                    .andExpect(status().isForbidden());
            mockMvc.perform(htmx(post(page() + "/unsettle")).param("payment", "that one"))
                    .andExpect(status().isBadRequest());

            when(tripService.getTrip(tripId, userId)).thenReturn(null);
            mockMvc.perform(htmx(post(page() + "/unsettle")).param("payment", record.toString()))
                    .andExpect(header().string("HX-Redirect", "/trips"));
        }
    }
}
