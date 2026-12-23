package com.wego.controller.web;

import tools.jackson.databind.ObjectMapper;
import com.wego.dto.request.CreateExpenseRequest;
import com.wego.dto.request.UpdateExpenseRequest;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.ExpenseSplitResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.service.StatisticsService;
import com.wego.service.ExpenseChartViewHelper;
import com.wego.dto.response.TrendResponse;
import com.wego.dto.response.MemberStatisticsResponse;
import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.entity.Role;
import com.wego.entity.SplitType;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.ExpenseService;
import com.wego.service.ExpenseViewHelper;
import com.wego.service.SettlementService;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.wego.controller.web.WebTestSupport.sentBack;
import static com.wego.controller.web.WebTestSupport.body;
import static com.wego.controller.web.WebTestSupport.sheetDoneMessage;
import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.SAMPLE_ERROR;
import static com.wego.controller.web.LayoutAssertions.SAMPLE_SUCCESS;
import static com.wego.controller.web.LayoutAssertions.showsServerMessages;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for ExpenseWebController.
 *
 * @contract
 *   - The expense page: the summary and the expenses day by day, what an editor and a
 *     viewer get
 *   - The sheet's addresses (an expense, the form that records one, the form that edits
 *     one): a fragment for htmx, the whole page with the sheet open when opened directly
 *   - Recording, editing, deleting: the answer to htmx and to a plain form post; a form
 *     with something wrong comes back holding what was typed
 *   - 200 / 403 / 404 for every address
 */
@WebMvcTest(ExpenseWebController.class)
@Import({ExpenseViewHelper.class, ExpenseChartViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
class ExpenseWebControllerTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
    private ExpenseService expenseService;

    @MockitoBean
    private ActivityService activityService;

    @MockitoBean
    private SettlementService settlementService;

    @MockitoBean
    private StatisticsService statisticsService;

    private UUID userId;
    private UUID mika;
    private UUID daiki;
    private UUID tripId;
    private UserPrincipal testPrincipal;
    private TripResponse testTrip;
    private LocalDate day;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        mika = UUID.randomUUID();
        daiki = UUID.randomUUID();
        tripId = UUID.randomUUID();

        User testUser = User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("小明")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-id")
                .build();
        testPrincipal = new UserPrincipal(testUser);

        day = LocalDate.now(TAIPEI);
        testTrip = TripResponse.builder()
                .id(tripId)
                .title("Tokyo Trip")
                .startDate(day.minusDays(1))
                .endDate(day.plusDays(2))
                .baseCurrency("JPY")
                .members(List.of(member(userId, "小明", Role.OWNER, false), member(mika, "美香", Role.EDITOR, false),
                        member(daiki, "大輝", Role.VIEWER, true)))
                .build();
    }

    private static TripResponse.MemberSummary member(UUID id, String name, Role role, boolean ghost) {
        return TripResponse.MemberSummary.builder().userId(id).nickname(name).role(role).isGhost(ghost).build();
    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String base() {
        return "/trips/" + tripId;
    }

    private MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true").with(oidcLogin());
    }

    private ExpenseSplitResponse share(UUID person, String name, String amount) {
        return ExpenseSplitResponse.builder().userId(person).userNickname(name).amount(new BigDecimal(amount)).build();
    }

    /** An expense of 小明's, shared equally by the three. */
    private ExpenseResponse expense(String title, String amount, LocalDate date) {
        BigDecimal each = new BigDecimal(amount).divide(BigDecimal.valueOf(3), 2, java.math.RoundingMode.HALF_UP);
        return ExpenseResponse.builder()
                .id(UUID.randomUUID())
                .tripId(tripId)
                .description(title)
                .amount(new BigDecimal(amount))
                .currency("JPY")
                .paidBy(userId)
                .paidByName("小明")
                .splitType(SplitType.EQUAL)
                .splits(new ArrayList<>(List.of(share(userId, "小明", each.toPlainString()),
                        share(mika, "美香", each.toPlainString()), share(daiki, "大輝", each.toPlainString()))))
                .category("FOOD")
                .expenseDate(date)
                .createdBy(userId)
                .createdAt(Instant.now())
                .build();
    }

    /** The trip as someone who can only look sees it. */
    private void asViewer() {
        testTrip.setMembers(List.of(member(userId, "小明", Role.VIEWER, false), member(mika, "美香", Role.OWNER, false)));
    }

    /** The trip as an editor who does not own it sees it. */
    private void asEditor() {
        testTrip.setMembers(List.of(member(userId, "小明", Role.EDITOR, false), member(mika, "美香", Role.OWNER, false),
                member(daiki, "大輝", Role.VIEWER, true)));
    }

    private void tripWithExpenses(ExpenseResponse... expenses) {
        BigDecimal total = BigDecimal.ZERO;
        for (ExpenseResponse expense : expenses) {
            total = total.add(expense.getAmount());
            when(expenseService.getExpense(tripId, expense.getId(), userId)).thenReturn(expense);
        }
        List<SettlementResponse.SettlementItemResponse> open = expenses.length == 0 ? List.of() : List.of(
                SettlementResponse.SettlementItemResponse.builder().fromUserId(mika).toUserId(userId).amount(BigDecimal.TEN).build(),
                SettlementResponse.SettlementItemResponse.builder().fromUserId(daiki).toUserId(userId).amount(BigDecimal.TEN).build());
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(expenseService.getExpensesByTrip(tripId, userId)).thenReturn(new ArrayList<>(List.of(expenses)));
        when(settlementService.calculateSettlement(tripId, userId)).thenReturn(SettlementResponse.builder()
                .totalExpenses(total)
                .baseCurrency("JPY")
                .expenseCount(expenses.length)
                .settlements(open)
                .userBalances(expenses.length == 0 ? Map.of() : Map.of(userId, total.multiply(new BigDecimal("2"))
                        .divide(BigDecimal.valueOf(3), 2, java.math.RoundingMode.HALF_UP)))
                .conversionWarnings(new ArrayList<>())
                .build());
    }

    private ActivityResponse stop(String name, int dayNumber) {
        return ActivityResponse.builder()
                .id(UUID.randomUUID())
                .tripId(tripId)
                .place(PlaceResponse.builder().id(UUID.randomUUID()).name(name).build())
                .day(dayNumber)
                .build();
    }

    private ExpenseViewHelper.Board boardOf(MvcResult result) {
        return (ExpenseViewHelper.Board) result.getModelAndView().getModel().get("board");
    }

    @Nested
    @DisplayName("GET /expenses")
    class ListTests {

        @Test
        @DisplayName("an open page asking again (X-WeGo-Refresh) gets the list and the totals, not a page")
        void list_refresh() throws Exception {
            tripWithExpenses(expense("一蘭拉麵", "4500", day));

            ResultActions result = mockMvc.perform(get(base() + "/expenses").with(oidcLogin())
                            .header("X-WeGo-Refresh", "1"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(ExpenseWebController.LIST_UPDATE_FRAGMENT));

            assertThat(body(result))
                    .contains("id=\"expense-list\"", "一蘭拉麵", "hx-swap-oob=\"true\"")
                    .contains("data-live-area=\"expenses members trip\"", "data-live-href=\"" + base() + "/expenses\"")
                    .doesNotContain("<html");
        }

        @Test
        @DisplayName("the expense page, rebuilt: the summary, the days with their subtotals, the sheet closed")
        void list_shouldRenderThePage() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            ExpenseResponse hotel = expense("飯店", "60000", day.minusDays(1));
            tripWithExpenses(ramen, hotel);

            ResultActions result = mockMvc.perform(get(base() + "/expenses").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attributeExists("trip", "board", "canEdit", "tripBase", "personalHref", "settleHref"))
                    .andExpect(model().attribute("canEdit", true))
                    .andExpect(model().attribute("tripBase", base()));
            String page = body(result);

            ExpenseViewHelper.Board board = boardOf(result.andReturn());
            assertThat(board.count()).isEqualTo(2);
            assertThat(board.groups()).hasSize(2);
            assertThat(board.groups().get(0).rows().get(0).title()).isEqualTo("一蘭拉麵");

            assertThat(page)
                    .contains("data-page=\"expenses\"")
                    // the summary
                    .contains("id=\"expense-summary\"", "總支出", ">¥64,500<", "3 個人，每人平均", ">¥21,500<")
                    .contains("你可以收回", ">¥43,000<", "data-tone=\"pos\"")
                    .contains("href=\"" + base() + "/settlement\"", "2 筆未結清")
                    // the two views are links
                    .contains("id=\"expense-tabs\"", "role=\"tablist\"")
                    .contains("href=\"" + base() + "/expenses?tab=personal\"")
                    // the list
                    .contains("id=\"expense-list\"", "data-count=\"2\"", "一蘭拉麵", "小明先付，3 人均分", ">¥4,500<", ">¥60,000<")
                    // an expense opens in the sheet, at its own address; so does the form
                    .contains("href=\"" + base() + "/expenses/" + ramen.getId() + "\"")
                    .contains("href=\"" + base() + "/expenses/create\"", "data-testid=\"expense-add\"")
                    // the sheet is on the page, closed
                    .contains("id=\"route-sheet\"")
                    .doesNotContain("open=\"open\"", "hx-swap-oob", "還沒有花費")
                    // a rebuilt page loads none of the old scripts and libraries
                    .doesNotContain("expense-list.js", "expense.js")
                    // and says 花費, not 分帳
                    .doesNotContain("分帳");
            assertThat(page).containsPattern("href=\"" + base() + "/expenses/" + ramen.getId() + "\"[^>]*data-sheet-link");
        }

        @Test
        @DisplayName("nothing recorded, as an editor - the empty state invites the first expense")
        void list_empty_editor() throws Exception {
            tripWithExpenses();

            String page = body(mockMvc.perform(get(base() + "/expenses").with(oidcLogin())).andExpect(status().isOk()));

            assertThat(page)
                    .contains("還沒有花費", "data-testid=\"expense-add-first\"", "data-count=\"0\"", ">¥0<")
                    .contains("記下第一筆之後，這裡會算出誰該付給誰")
                    // one main action: the empty state's; nothing to settle or to chart yet
                    .doesNotContain("data-testid=\"expense-add\"", "data-testid=\"expense-settle\"", "data-testid=\"expense-stats\"",
                            "data-testid=\"expense-balance\"", "data-testid=\"expense-group\"");
        }

        @Test
        @DisplayName("as a viewer - the expenses, without the ways to record one")
        void list_viewer() throws Exception {
            asViewer();
            tripWithExpenses(expense("一蘭拉麵", "4500", day));

            String page = body(mockMvc.perform(get(base() + "/expenses").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("canEdit", false)));

            assertThat(page).contains("一蘭拉麵", "data-testid=\"expense-settle\"")
                    .doesNotContain("data-testid=\"expense-add\"", "/expenses/create");

            tripWithExpenses();
            String empty = body(mockMvc.perform(get(base() + "/expenses").with(oidcLogin())));
            assertThat(empty).contains("還沒有花費", "行程的編輯者記了花費之後，會出現在這裡。")
                    .doesNotContain("expense-add-first");
        }

        @Test
        @DisplayName("everything paid back - 已結清 instead of a count")
        void list_settled() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);
            when(settlementService.calculateSettlement(tripId, userId)).thenReturn(SettlementResponse.builder()
                    .totalExpenses(new BigDecimal("4500")).baseCurrency("JPY").settlements(List.of())
                    .userBalances(Map.of()).conversionWarnings(new ArrayList<>()).build());

            String page = body(mockMvc.perform(get(base() + "/expenses").with(oidcLogin())));

            assertThat(page).contains("data-testid=\"expense-settled\"", "你沒有要收或要付的錢")
                    .doesNotContain("筆未結清", "data-testid=\"expense-balance\"");
        }

        @Test
        @DisplayName("a rate that could not be looked up - one sentence for people, not the service's text")
        void list_warning() throws Exception {
            tripWithExpenses(expense("一蘭拉麵", "4500", day));
            when(settlementService.calculateSettlement(tripId, userId)).thenReturn(SettlementResponse.builder()
                    .totalExpenses(new BigDecimal("4500")).baseCurrency("JPY").settlements(List.of())
                    .userBalances(Map.of())
                    .conversionWarnings(List.of("Exchange rate unavailable for USD -> JPY")).build());

            String page = body(mockMvc.perform(get(base() + "/expenses").with(oidcLogin())));

            assertThat(page).contains("data-testid=\"expense-warning\"", "有外幣現在查不到匯率")
                    .doesNotContain("Exchange rate unavailable");
        }

        @Test
        @DisplayName("shows the server's success and error messages")
        void list_showsServerMessages() throws Exception {
            tripWithExpenses(expense("一蘭拉麵", "4500", day));

            mockMvc.perform(get(base() + "/expenses").with(oidcLogin())
                            .flashAttr("success", SAMPLE_SUCCESS)
                            .flashAttr("error", SAMPLE_ERROR))
                    .andExpect(status().isOk())
                    .andExpect(showsServerMessages());
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list with a message")
        void list_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(base() + "/expenses").with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }

        @Test
        @DisplayName("not signed in - to the sign-in page")
        void list_anonymous() throws Exception {
            mockMvc.perform(get(base() + "/expenses")).andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("GET /expenses/create (and /expenses/new)")
    class NewTests {

        @Test
        @DisplayName("with htmx - the form alone: the viewer paid, everyone shares, today, the trip's currency")
        void new_htmx_shouldReturnTheForm() throws Exception {
            tripWithExpenses();

            String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/create")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: expense-form"))
                    .andExpect(model().attributeExists("expenseForm", "formView", "formAction", "listHref")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"記一筆\"", "id=\"expense-form\"")
                    .contains("action=\"" + base() + "/expenses\"", "hx-post=\"" + base() + "/expenses\"",
                            "hx-target=\"#route-sheet-body\"")
                    .contains("name=\"_csrf\"")
                    // the amount comes first and takes the focus
                    .contains("name=\"amount\"", "data-sheet-focus")
                    .contains("品項，可以之後再補")
                    .contains("value=\"" + day + "\"")
                    .contains("全員均分", "data-people=\"3\"")
                    .contains("href=\"" + base() + "/expenses\"")
                    .doesNotContain("<html", "data-testid=\"app-shell\"", "role=\"alert\"", "name=\"activityId\"");
            // the viewer is the one who paid; everyone is ticked; the trip's currency is chosen
            assertThat(fragment)
                    .containsPattern("name=\"payerId\" value=\"" + userId + "\"[^>]*checked")
                    .doesNotContainPattern("name=\"payerId\" value=\"" + mika + "\"[^>]*checked")
                    .containsPattern("name=\"participantIds\"[^>]*value=\"" + daiki + "\"[^>]*checked")
                    .containsPattern("<option value=\"JPY\"[^>]*selected")
                    .containsPattern("name=\"category\"[^>]*value=\"OTHER\"[^>]*checked");
            // the part about sharing is folded away
            assertThat(fragment).doesNotContainPattern("<details[^>]*data-split[^>]* open");
        }

        @Test
        @DisplayName("opened directly (at either address) - the expense page with the form in the open sheet")
        void new_direct_shouldRenderThePageWithTheSheetOpen() throws Exception {
            tripWithExpenses(expense("一蘭拉麵", "4500", day));

            for (String address : List.of("/expenses/create", "/expenses/new")) {
                String page = body(mockMvc.perform(get(base() + address).with(oidcLogin()))
                        .andExpect(status().isOk())
                        .andExpect(view().name("expense/list"))
                        .andExpect(usesPageLayout(NAV_TRIP, "expenses")));

                assertThat(page)
                        .contains("open=\"open\"", "data-close-href=\"" + base() + "/expenses\"", ">記一筆</h2>")
                        .contains("id=\"expense-form\"", "id=\"expense-list\"", "一蘭拉麵");
            }
        }

        @Test
        @DisplayName("?activityId= of a stop of this trip - the expense belongs to the stop and takes its date")
        void new_forAStop() throws Exception {
            tripWithExpenses();
            ActivityResponse tower = stop("晴空塔", 3);
            when(activityService.getActivity(tripId, tower.getId(), userId)).thenReturn(tower);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/create")).param("activityId", tower.getId().toString()))
                    .andExpect(status().isOk()));

            assertThat(fragment)
                    .contains("這筆會記在「晴空塔」這一站。")
                    .contains("name=\"activityId\" value=\"" + tower.getId() + "\"")
                    .contains("value=\"" + testTrip.getStartDate().plusDays(2) + "\"");
        }

        @Test
        @DisplayName("?activityId= of a stop elsewhere, or one that is gone - an ordinary new expense")
        void new_forAStopElsewhere() throws Exception {
            tripWithExpenses();
            ActivityResponse elsewhere = stop("別人的行程", 1);
            elsewhere.setTripId(UUID.randomUUID());
            when(activityService.getActivity(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Activity", elsewhere.getId().toString()));
            UUID gone = UUID.randomUUID();
            when(activityService.getActivity(tripId, gone, userId)).thenThrow(new ResourceNotFoundException("Activity", gone.toString()));

            for (UUID id : List.of(elsewhere.getId(), gone)) {
                String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/create")).param("activityId", id.toString()))
                        .andExpect(status().isOk()));
                assertThat(fragment).doesNotContain("name=\"activityId\"", "這筆會記在").contains("value=\"" + day + "\"");
            }
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why")
        void new_viewer_shouldReturn403() throws Exception {
            asViewer();
            tripWithExpenses();

            mockMvc.perform(htmx(get(base() + "/expenses/create"))).andExpect(sentBack(base() + "/expenses", BaseWebController.VIEW_ONLY));
            mockMvc.perform(get(base() + "/expenses/new").with(oidcLogin())).andExpect(sentBack(base() + "/expenses", BaseWebController.VIEW_ONLY));
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void new_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(base() + "/expenses/create").with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("POST /expenses")
    class CreateTests {

        private MockHttpServletRequestBuilder validForm(MockHttpServletRequestBuilder request) {
            return request
                    .param("amount", "4500")
                    .param("currency", "JPY")
                    .param("description", "  一蘭拉麵  ")
                    .param("category", "FOOD")
                    .param("payerId", mika.toString())
                    .param("expenseDate", day.toString())
                    .param("splitMethod", "EQUAL")
                    .param("participantIds", userId.toString(), mika.toString(), daiki.toString())
                    .param("percentages[" + userId + "]", "")
                    .param("customAmounts[" + userId + "]", "")
                    .param("notes", "  含服務費  ")
                    .with(csrf());
        }

        @Test
        @DisplayName("with htmx - saves, answers with the list and the summary, and closes the sheet")
        void create_htmx_shouldReturnTheListAndCloseSheet() throws Exception {
            ExpenseResponse saved = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(saved, expense("飯店", "60000", day.minusDays(1)));
            when(expenseService.createExpense(eq(tripId), any(), eq(userId))).thenReturn(saved);

            ResultActions result = mockMvc.perform(validForm(htmx(post(base() + "/expenses"))))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: list-update"))
                    .andExpect(header().string("HX-Retarget", "#expense-list"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"));
            String fragment = body(result);

            assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已記一筆：一蘭拉麵 ¥4,500");
            assertThat(fragment)
                    .contains("id=\"expense-list\"", "data-count=\"2\"", "一蘭拉麵", "飯店")
                    // the summary carries the new figures to its own place
                    .contains("id=\"expense-summary\"", "hx-swap-oob=\"true\"", ">¥64,500<")
                    .doesNotContain("<html");
            // the new expense is pointed out, and only it
            assertThat(fragment).containsPattern("data-id=\"" + saved.getId() + "\"[^>]*data-fresh");
            assertThat(fragment.split("data-fresh", -1)).hasSize(2);

            ArgumentCaptor<CreateExpenseRequest> request = ArgumentCaptor.forClass(CreateExpenseRequest.class);
            verify(expenseService).createExpense(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getDescription()).isEqualTo("一蘭拉麵");
            assertThat(request.getValue().getAmount()).isEqualByComparingTo("4500");
            assertThat(request.getValue().getCurrency()).isEqualTo("JPY");
            assertThat(request.getValue().getPaidBy()).isEqualTo(mika);
            assertThat(request.getValue().getSplitType()).isEqualTo(SplitType.EQUAL);
            assertThat(request.getValue().getSplits()).extracting(CreateExpenseRequest.SplitRequest::getUserId)
                    .containsExactly(userId, mika, daiki);
            assertThat(request.getValue().getCategory()).isEqualTo("FOOD");
            assertThat(request.getValue().getExpenseDate()).isEqualTo(day);
            assertThat(request.getValue().getNote()).isEqualTo("含服務費");
            assertThat(request.getValue().getActivityId()).isNull();
        }

        @Test
        @DisplayName("without htmx - saves and redirects to the list with a message")
        void create_form_shouldRedirect() throws Exception {
            ExpenseResponse saved = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(saved);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId))).thenReturn(saved);

            mockMvc.perform(validForm(post(base() + "/expenses").with(oidcLogin())))
                    .andExpect(redirectedUrl(base() + "/expenses"))
                    .andExpect(flash().attribute("success", "已記一筆：一蘭拉麵 ¥4,500"));
        }

        @Test
        @DisplayName("only an amount (what a person fills in first) - named after its category, shared by everyone ticked")
        void create_minimal() throws Exception {
            ExpenseResponse saved = expense("其他", "800", day);
            tripWithExpenses(saved);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId))).thenReturn(saved);

            mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "800")
                            .param("currency", "JPY")
                            .param("description", "")
                            .param("category", "OTHER")
                            .param("payerId", userId.toString())
                            .param("expenseDate", "")
                            .param("splitMethod", "EQUAL")
                            .param("participantIds", userId.toString(), mika.toString())
                            .param("notes", "")
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: list-update"));

            ArgumentCaptor<CreateExpenseRequest> request = ArgumentCaptor.forClass(CreateExpenseRequest.class);
            verify(expenseService).createExpense(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getDescription()).isEqualTo("其他");
            assertThat(request.getValue().getExpenseDate()).isNull();
            assertThat(request.getValue().getNote()).isNull();
            assertThat(request.getValue().getSplits()).hasSize(2);
        }

        @Test
        @DisplayName("by amount - each person's share is sent as typed")
        void create_custom() throws Exception {
            ExpenseResponse saved = expense("藥妝", "4500", day);
            tripWithExpenses(saved);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId))).thenReturn(saved);

            mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("currency", "JPY").param("category", "SHOPPING")
                            .param("payerId", userId.toString())
                            .param("splitMethod", "CUSTOM")
                            .param("participantIds", userId.toString())
                            .param("customAmounts[" + userId + "]", "3,000")
                            .param("customAmounts[" + mika + "]", "1500")
                            .param("customAmounts[" + daiki + "]", "")
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: list-update"));

            ArgumentCaptor<CreateExpenseRequest> request = ArgumentCaptor.forClass(CreateExpenseRequest.class);
            verify(expenseService).createExpense(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getSplitType()).isEqualTo(SplitType.CUSTOM);
            // In the order the binder hands the fields over (by name, so by id): not a fixed one
            assertThat(request.getValue().getSplits()).extracting(CreateExpenseRequest.SplitRequest::getUserId)
                    .containsExactlyInAnyOrder(userId, mika);
            assertThat(request.getValue().getSplits())
                    .filteredOn(split -> split.getUserId().equals(userId))
                    .singleElement()
                    .satisfies(split -> assertThat(split.getAmount()).isEqualByComparingTo("3000"));
        }

        @Test
        @DisplayName("recorded at a stop - the stop is kept; a stop of another trip is dropped")
        void create_forAStop() throws Exception {
            ExpenseResponse saved = expense("門票", "3100", day);
            tripWithExpenses(saved);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId))).thenReturn(saved);
            ActivityResponse tower = stop("晴空塔", 2);
            when(activityService.getActivity(tripId, tower.getId(), userId)).thenReturn(tower);
            ActivityResponse elsewhere = stop("別人的行程", 1);
            elsewhere.setTripId(UUID.randomUUID());
            when(activityService.getActivity(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Activity", elsewhere.getId().toString()));

            mockMvc.perform(validForm(htmx(post(base() + "/expenses"))).param("activityId", tower.getId().toString()))
                    .andExpect(status().isOk());
            mockMvc.perform(validForm(htmx(post(base() + "/expenses"))).param("activityId", elsewhere.getId().toString()))
                    .andExpect(status().isOk());

            ArgumentCaptor<CreateExpenseRequest> request = ArgumentCaptor.forClass(CreateExpenseRequest.class);
            verify(expenseService, org.mockito.Mockito.times(2)).createExpense(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getAllValues()).extracting(CreateExpenseRequest::getActivityId)
                    .containsExactly(tower.getId(), null);
        }

        @Test
        @DisplayName("without an amount, with htmx - 200 and the form again, holding what was typed, the message at the field")
        void create_withoutAmount_htmx_shouldReturnTheForm() throws Exception {
            tripWithExpenses();

            ResultActions result = mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "")
                            .param("currency", "USD")
                            .param("description", "計程車")
                            .param("category", "TRANSPORT")
                            .param("payerId", mika.toString())
                            .param("expenseDate", day.minusDays(1).toString())
                            .param("splitMethod", "EQUAL")
                            .param("participantIds", userId.toString(), mika.toString())
                            .param("notes", "到機場")
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: expense-form"))
                    .andExpect(header().doesNotExist("HX-Trigger"))
                    .andExpect(header().doesNotExist("HX-Retarget"));
            String fragment = body(result);

            assertThat(fragment)
                    .contains("請輸入金額。", "aria-invalid=\"true\"", "role=\"alert\"")
                    // what was typed is still there
                    .contains("value=\"計程車\"", "到機場", "value=\"" + day.minusDays(1) + "\"", "2 人均分")
                    .doesNotContain("<html");
            assertThat(fragment)
                    .containsPattern("<option value=\"USD\"[^>]*selected")
                    .containsPattern("name=\"category\"[^>]*value=\"TRANSPORT\"[^>]*checked")
                    .containsPattern("name=\"payerId\" value=\"" + mika + "\"[^>]*checked")
                    .doesNotContainPattern("name=\"participantIds\"[^>]*value=\"" + daiki + "\"[^>]*checked")
                    // someone was left out: the part about sharing is unfolded
                    .containsPattern("<details[^>]*open");
            verify(expenseService, never()).createExpense(any(), any(), any());
        }

        @Test
        @DisplayName("without an amount, without htmx - the page with the form open and the message")
        void create_withoutAmount_form_shouldReturnThePage() throws Exception {
            tripWithExpenses(expense("飯店", "60000", day));

            String page = body(mockMvc.perform(post(base() + "/expenses").with(oidcLogin())
                            .param("amount", "")
                            .param("payerId", userId.toString())
                            .param("participantIds", userId.toString())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/list")));

            assertThat(page).contains("open=\"open\"", "請輸入金額。", "id=\"expense-list\"", "飯店");
        }

        @Test
        @DisplayName("an amount that is zero, not a number, or too precise - each says what to do")
        void create_badAmounts() throws Exception {
            tripWithExpenses();

            Map<String, String> cases = Map.of(
                    "0", "金額要大於 0。",
                    "abc", "金額請只填數字，例如 4500。",
                    "10.123", "金額最多 10 位數，小數最多 2 位。");
            for (Map.Entry<String, String> one : cases.entrySet()) {
                String fragment = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                                .param("amount", one.getKey())
                                .param("payerId", userId.toString())
                                .param("participantIds", userId.toString())
                                .with(csrf()))
                        .andExpect(status().isOk())
                        .andExpect(view().name("expense/fragments :: expense-form")));
                assertThat(fragment).as(one.getKey()).contains(one.getValue());
            }
            verify(expenseService, never()).createExpense(any(), any(), any());
        }

        @Test
        @DisplayName("nobody chosen as the payer, or someone who is not on the trip - says so at the payer")
        void create_badPayer() throws Exception {
            tripWithExpenses();

            String nobody = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("participantIds", userId.toString()).with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(nobody).contains("data-testid=\"expense-payer-error\"", "選這筆是誰先付的。");

            String outsider = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", UUID.randomUUID().toString())
                            .param("participantIds", userId.toString()).with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(outsider).contains("先付的人已經不在行程裡，請重新選。");

            String garbled = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", "not-an-id")
                            .param("participantIds", userId.toString()).with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(garbled).contains("請重新選這筆是誰先付的。");
            verify(expenseService, never()).createExpense(any(), any(), any());
        }

        @Test
        @DisplayName("shares that do not add up - says what they add up to, with the typed values still in their fields")
        void create_badShares() throws Exception {
            tripWithExpenses();

            String nobody = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", userId.toString()).param("splitMethod", "EQUAL")
                            .with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(nobody).contains("data-testid=\"expense-split-error\"", "至少選一個人來分攤。", "還沒選人");

            String percent = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", userId.toString()).param("splitMethod", "PERCENTAGE")
                            .param("percentages[" + userId + "]", "50")
                            .param("percentages[" + mika + "]", "30")
                            .with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(percent).contains("百分比加起來要是 100%，現在是 80%。", "依百分比")
                    .containsPattern("name=\"percentages\\[" + userId + "\\]\"[^>]*value=\"50\"")
                    .containsPattern("name=\"percentages\\[" + mika + "\\]\"[^>]*value=\"30\"")
                    // the percentage fields are the ones shown
                    .containsPattern("data-split-panel=\"EQUAL\"[^>]*hidden")
                    .doesNotContainPattern("data-split-panel=\"PERCENTAGE\"[^>]*hidden")
                    .containsPattern("<details[^>]*open");

            String custom = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", userId.toString()).param("splitMethod", "CUSTOM")
                            .param("customAmounts[" + userId + "]", "3000")
                            .param("customAmounts[" + mika + "]", "1000")
                            .with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(custom).contains("每個人的金額加起來要等於 ¥4,500，現在是 ¥4,000。");

            String outsider = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", userId.toString()).param("splitMethod", "EQUAL")
                            .param("participantIds", UUID.randomUUID().toString())
                            .with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(outsider).contains("分攤的人裡有人已經不在行程裡，請重新選。");

            String garbled = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", userId.toString()).param("splitMethod", "EQUAL")
                            .param("participantIds", "not-an-id")
                            .with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(garbled).contains("分攤的內容無法辨識，請重新填。");
            verify(expenseService, never()).createExpense(any(), any(), any());
        }

        @Test
        @DisplayName("a name or a note that is too long, a date that is not one - each says so at its field")
        void create_otherFields() throws Exception {
            tripWithExpenses();

            String fragment = body(mockMvc.perform(htmx(post(base() + "/expenses"))
                            .param("amount", "4500").param("payerId", userId.toString())
                            .param("participantIds", userId.toString())
                            .param("description", "長".repeat(201))
                            .param("notes", "長".repeat(501))
                            .param("expenseDate", "明天")
                            .param("currency", "yen")
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: expense-form")));

            assertThat(fragment).contains("品項最多 200 個字，請寫短一點。", "備註最多 500 個字，請寫短一點。", "日期請重新選一次。");
            verify(expenseService, never()).createExpense(any(), any(), any());
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why, and nothing is saved")
        void create_viewer_shouldReturn403() throws Exception {
            asViewer();
            tripWithExpenses();

            mockMvc.perform(validForm(htmx(post(base() + "/expenses")))).andExpect(sentBack(base() + "/expenses", BaseWebController.VIEW_ONLY));
            mockMvc.perform(validForm(post(base() + "/expenses").with(oidcLogin()))).andExpect(sentBack(base() + "/expenses", BaseWebController.VIEW_ONLY));
            verify(expenseService, never()).createExpense(any(), any(), any());
        }

        @Test
        @DisplayName("the service refuses - 403")
        void create_serviceForbidden() throws Exception {
            tripWithExpenses();
            when(expenseService.createExpense(eq(tripId), any(), eq(userId))).thenThrow(new ForbiddenException("expense", "create"));

            mockMvc.perform(validForm(htmx(post(base() + "/expenses")))).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void create_tripNotFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(validForm(post(base() + "/expenses").with(oidcLogin())))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }

        @Test
        @DisplayName("without the CSRF token - 403")
        void create_withoutCsrf() throws Exception {
            tripWithExpenses();

            mockMvc.perform(htmx(post(base() + "/expenses")).param("amount", "4500")).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("GET /expenses/{id}")
    class DetailTests {

        @Test
        @DisplayName("with htmx - the expense alone: amount, who paid, each person's share, the ways to change it")
        void detail_htmx_shouldReturnTheExpense() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            ramen.setNote("含服務費");
            tripWithExpenses(ramen);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/" + ramen.getId())))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: detail"))
                    .andExpect(model().attributeExists("expense")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"一蘭拉麵\"", "data-testid=\"expense-detail\"")
                    .contains(">¥4,500<", "餐飲", "小明", "3 人均分，每人 ¥1,500", "美香", "大輝", ">¥1,500<", "含服務費")
                    .contains("href=\"" + base() + "/expenses/" + ramen.getId() + "/edit\"")
                    .contains("action=\"" + base() + "/expenses/" + ramen.getId() + "/delete\"",
                            "hx-post=\"" + base() + "/expenses/" + ramen.getId() + "/delete\"")
                    .contains("hx-confirm=\"刪除這筆花費？\"", "data-confirm-danger", "name=\"_csrf\"")
                    .doesNotContain("<html", "結算時會換算成", "哪一站");
            // Whether a share was paid is on the settling page (payments), not on the expense
            assertThat(fragment).doesNotContain("已付清");
        }

        @Test
        @DisplayName("opened directly - the expense page with the expense in the open sheet")
        void detail_direct_shouldRenderThePageWithTheSheetOpen() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);

            String page = body(mockMvc.perform(get(base() + "/expenses/" + ramen.getId()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses")));

            assertThat(page)
                    .contains("open=\"open\"", "data-close-href=\"" + base() + "/expenses\"", ">一蘭拉麵</h2>")
                    .contains("data-testid=\"expense-detail\"", "id=\"expense-list\"");
        }

        @Test
        @DisplayName("an expense in another currency recorded at a stop - says both")
        void detail_foreignAtAStop() throws Exception {
            ExpenseResponse ticket = expense("門票", "120", day);
            ticket.setCurrency("USD");
            ActivityResponse tower = stop("晴空塔", 2);
            ticket.setActivityId(tower.getId());
            tripWithExpenses(ticket);
            when(activityService.getActivity(tripId, tower.getId(), userId)).thenReturn(tower);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/" + ticket.getId()))).andExpect(status().isOk()));

            assertThat(fragment)
                    .contains(">$120.00<", "結算時會換算成 JPY。", "晴空塔")
                    .contains("href=\"" + base() + "/activities/" + tower.getId() + "\"");
        }

        @Test
        @DisplayName("as a viewer - the details, without the ways to change them")
        void detail_viewer() throws Exception {
            asViewer();
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/" + ramen.getId()))).andExpect(status().isOk()));

            assertThat(fragment).contains("一蘭拉麵", ">¥4,500<")
                    .doesNotContain("expense-edit", "expense-delete", "hx-post", "/edit");
        }

        @Test
        @DisplayName("as an editor - someone else's expense can be edited but not deleted; their own can")
        void detail_editor() throws Exception {
            asEditor();
            ExpenseResponse theirs = expense("飯店", "60000", day);
            theirs.setCreatedBy(mika);
            ExpenseResponse mine = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(theirs, mine);

            String other = body(mockMvc.perform(htmx(get(base() + "/expenses/" + theirs.getId()))).andExpect(status().isOk()));
            assertThat(other).contains("data-testid=\"expense-edit\"").doesNotContain("expense-delete", "hx-confirm");

            String own = body(mockMvc.perform(htmx(get(base() + "/expenses/" + mine.getId()))).andExpect(status().isOk()));
            assertThat(own).contains("data-testid=\"expense-edit\"", "data-testid=\"expense-delete\"");
        }

        @Test
        @DisplayName("an expense that does not exist, or one of another trip - 404")
        void detail_notFound() throws Exception {
            tripWithExpenses();
            UUID missing = UUID.randomUUID();
            when(expenseService.getExpense(tripId, missing, userId)).thenThrow(new ResourceNotFoundException("Expense", missing.toString()));
            mockMvc.perform(htmx(get(base() + "/expenses/" + missing))).andExpect(status().isNotFound());

            ExpenseResponse elsewhere = expense("別人的行程", "100", day);
            elsewhere.setTripId(UUID.randomUUID());
            when(expenseService.getExpense(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Expense", elsewhere.getId().toString()));
            mockMvc.perform(htmx(get(base() + "/expenses/" + elsewhere.getId()))).andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("no right to see the expense - 403")
        void detail_forbidden() throws Exception {
            tripWithExpenses();
            UUID secret = UUID.randomUUID();
            when(expenseService.getExpense(tripId, secret, userId)).thenThrow(new ForbiddenException("expense", "view"));

            mockMvc.perform(htmx(get(base() + "/expenses/" + secret))).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void detail_tripNotFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(base() + "/expenses/" + UUID.randomUUID()).with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("GET /expenses/{id}/edit")
    class EditTests {

        @Test
        @DisplayName("with htmx - the form holding the expense, posting to the expense's own address")
        void edit_htmx_shouldReturnTheForm() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day.minusDays(1));
            ramen.setNote("含服務費");
            ramen.setPaidBy(mika);
            ramen.setSplits(new ArrayList<>(List.of(share(userId, "小明", "2250"), share(mika, "美香", "2250"))));
            tripWithExpenses(ramen);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/" + ramen.getId() + "/edit")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: expense-form"))
                    .andExpect(model().attribute("editingId", ramen.getId())));

            assertThat(fragment)
                    .contains("data-sheet-title=\"編輯這筆花費\"")
                    .contains("action=\"" + base() + "/expenses/" + ramen.getId() + "\"",
                            "hx-post=\"" + base() + "/expenses/" + ramen.getId() + "\"")
                    .contains("value=\"一蘭拉麵\"", "含服務費", "value=\"" + day.minusDays(1) + "\"", "2 人均分")
                    .doesNotContain("<html", "role=\"alert\"");
            assertThat(fragment)
                    .containsPattern("name=\"amount\"[^>]*value=\"4500\"")
                    .containsPattern("name=\"payerId\" value=\"" + mika + "\"[^>]*checked")
                    .containsPattern("name=\"category\"[^>]*value=\"FOOD\"[^>]*checked")
                    .containsPattern("name=\"participantIds\"[^>]*value=\"" + mika + "\"[^>]*checked")
                    .doesNotContainPattern("name=\"participantIds\"[^>]*value=\"" + daiki + "\"[^>]*checked");
        }

        @Test
        @DisplayName("an expense shared by amount - the amount fields are the ones shown, holding each share")
        void edit_custom() throws Exception {
            ExpenseResponse drugstore = expense("藥妝", "4500", day);
            drugstore.setSplitType(SplitType.CUSTOM);
            drugstore.setSplits(new ArrayList<>(List.of(share(userId, "小明", "3000.00"), share(mika, "美香", "1500.00"))));
            tripWithExpenses(drugstore);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/expenses/" + drugstore.getId() + "/edit")))
                    .andExpect(status().isOk()));

            assertThat(fragment).contains("各自金額")
                    .containsPattern("name=\"customAmounts\\[" + userId + "\\]\"[^>]*value=\"3000\"")
                    .containsPattern("name=\"customAmounts\\[" + mika + "\\]\"[^>]*value=\"1500\"")
                    .containsPattern("data-split-panel=\"EQUAL\"[^>]*hidden")
                    .doesNotContainPattern("data-split-panel=\"CUSTOM\"[^>]*hidden")
                    .containsPattern("<details[^>]*open");
        }

        @Test
        @DisplayName("opened directly - the expense page with the form in the open sheet")
        void edit_direct_shouldRenderThePageWithTheSheetOpen() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);

            String page = body(mockMvc.perform(get(base() + "/expenses/" + ramen.getId() + "/edit").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/list")));

            assertThat(page).contains("open=\"open\"", ">編輯這筆花費</h2>", "id=\"expense-form\"",
                    "data-close-href=\"" + base() + "/expenses\"");
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why; an expense that does not exist - 404")
        void edit_forbiddenAndNotFound() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);
            UUID missing = UUID.randomUUID();
            when(expenseService.getExpense(tripId, missing, userId)).thenThrow(new ResourceNotFoundException("Expense", missing.toString()));
            mockMvc.perform(htmx(get(base() + "/expenses/" + missing + "/edit"))).andExpect(status().isNotFound());

            asViewer();
            mockMvc.perform(htmx(get(base() + "/expenses/" + ramen.getId() + "/edit"))).andExpect(sentBack(base() + "/expenses", BaseWebController.VIEW_ONLY));
        }
    }

    @Nested
    @DisplayName("POST /expenses/{id}")
    class UpdateTests {

        private ExpenseResponse ramen;

        @BeforeEach
        void anExpense() {
            ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);
        }

        private MockHttpServletRequestBuilder sameMoney(MockHttpServletRequestBuilder request) {
            return request
                    .param("amount", "4500")
                    .param("currency", "JPY")
                    .param("description", "一蘭拉麵 淺草店")
                    .param("category", "FOOD")
                    .param("payerId", userId.toString())
                    .param("expenseDate", day.toString())
                    .param("splitMethod", "EQUAL")
                    .param("participantIds", userId.toString(), mika.toString(), daiki.toString())
                    .param("notes", "")
                    .with(csrf());
        }

        @Test
        @DisplayName("with htmx - saves, answers with the list and the summary, and closes the sheet")
        void update_htmx() throws Exception {
            ResultActions result = mockMvc.perform(sameMoney(htmx(post(base() + "/expenses/" + ramen.getId()))))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: list-update"))
                    .andExpect(header().string("HX-Retarget", "#expense-list"));

            assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已儲存這筆花費");
            assertThat(body(result)).contains("id=\"expense-list\"", "hx-swap-oob=\"true\"")
                    .containsPattern("data-id=\"" + ramen.getId() + "\"[^>]*data-fresh");
        }

        @Test
        @DisplayName("only the words changed - neither the amount nor the shares are sent, so a paid-back share stays paid")
        void update_wordsOnly_keepsTheShares() throws Exception {
            mockMvc.perform(sameMoney(htmx(post(base() + "/expenses/" + ramen.getId())))).andExpect(status().isOk());

            ArgumentCaptor<UpdateExpenseRequest> request = ArgumentCaptor.forClass(UpdateExpenseRequest.class);
            verify(expenseService).updateExpense(eq(ramen.getId()), request.capture(), eq(userId));
            assertThat(request.getValue().getDescription()).isEqualTo("一蘭拉麵 淺草店");
            assertThat(request.getValue().getAmount()).isNull();
            assertThat(request.getValue().getSplits()).isNull();
            assertThat(request.getValue().getNote()).isEmpty();
        }

        @Test
        @DisplayName("who shares changed - the shares are sent")
        void update_people() throws Exception {
            mockMvc.perform(htmx(post(base() + "/expenses/" + ramen.getId()))
                            .param("amount", "4500").param("currency", "JPY").param("description", "一蘭拉麵")
                            .param("category", "FOOD").param("payerId", userId.toString())
                            .param("splitMethod", "EQUAL")
                            .param("participantIds", userId.toString(), mika.toString())
                            .with(csrf()))
                    .andExpect(status().isOk());

            ArgumentCaptor<UpdateExpenseRequest> request = ArgumentCaptor.forClass(UpdateExpenseRequest.class);
            verify(expenseService).updateExpense(eq(ramen.getId()), request.capture(), eq(userId));
            assertThat(request.getValue().getAmount()).isNull();
            assertThat(request.getValue().getSplits()).extracting(CreateExpenseRequest.SplitRequest::getUserId)
                    .containsExactly(userId, mika);
        }

        @Test
        @DisplayName("the stop an expense belongs to cannot be changed from the form")
        void update_keepsTheStop() throws Exception {
            UUID stopId = UUID.randomUUID();
            ramen.setActivityId(stopId);

            mockMvc.perform(sameMoney(htmx(post(base() + "/expenses/" + ramen.getId())))
                            .param("activityId", UUID.randomUUID().toString()))
                    .andExpect(status().isOk());

            ArgumentCaptor<UpdateExpenseRequest> request = ArgumentCaptor.forClass(UpdateExpenseRequest.class);
            verify(expenseService).updateExpense(eq(ramen.getId()), request.capture(), eq(userId));
            assertThat(request.getValue().getActivityId()).isNull();
        }

        @Test
        @DisplayName("without htmx - saves and redirects to the list with a message")
        void update_form() throws Exception {
            mockMvc.perform(sameMoney(post(base() + "/expenses/" + ramen.getId()).with(oidcLogin())))
                    .andExpect(redirectedUrl(base() + "/expenses"))
                    .andExpect(flash().attribute("success", "已儲存這筆花費"));
        }

        @Test
        @DisplayName("with something wrong - 200 and the form again, still posting to the expense")
        void update_invalid() throws Exception {
            String fragment = body(mockMvc.perform(htmx(post(base() + "/expenses/" + ramen.getId()))
                            .param("amount", "0").param("currency", "JPY").param("description", "改了名字")
                            .param("payerId", userId.toString()).param("splitMethod", "EQUAL")
                            .param("participantIds", userId.toString())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: expense-form"))
                    .andExpect(header().doesNotExist("HX-Trigger")));

            assertThat(fragment).contains("金額要大於 0。", "value=\"改了名字\"", "data-sheet-title=\"編輯這筆花費\"",
                    "hx-post=\"" + base() + "/expenses/" + ramen.getId() + "\"");
            verify(expenseService, never()).updateExpense(any(), any(), any());
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why; an expense of another trip - 404; the service refuses - 403")
        void update_refused() throws Exception {
            ExpenseResponse elsewhere = expense("別人的行程", "100", day);
            elsewhere.setTripId(UUID.randomUUID());
            when(expenseService.getExpense(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Expense", elsewhere.getId().toString()));
            mockMvc.perform(sameMoney(htmx(post(base() + "/expenses/" + elsewhere.getId())))).andExpect(status().isNotFound());

            when(expenseService.updateExpense(eq(ramen.getId()), any(), eq(userId)))
                    .thenThrow(new ForbiddenException("expense", "edit"));
            mockMvc.perform(sameMoney(htmx(post(base() + "/expenses/" + ramen.getId())))).andExpect(status().isForbidden());

            asViewer();
            mockMvc.perform(sameMoney(htmx(post(base() + "/expenses/" + ramen.getId())))).andExpect(sentBack(base() + "/expenses", BaseWebController.VIEW_ONLY));
            verify(expenseService, never()).updateExpense(eq(elsewhere.getId()), any(), any());
        }
    }

    @Nested
    @DisplayName("POST /expenses/{id}/delete")
    class DeleteTests {

        @Test
        @DisplayName("with htmx - deletes, answers with the list and the summary, and closes the sheet")
        void delete_htmx() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);
            // after the delete the trip has nothing left
            when(expenseService.getExpensesByTrip(tripId, userId)).thenReturn(List.of());

            ResultActions result = mockMvc.perform(htmx(post(base() + "/expenses/" + ramen.getId() + "/delete")).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: list-update"))
                    .andExpect(header().string("HX-Retarget", "#expense-list"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"));

            assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已刪除這筆花費");
            assertThat(body(result)).contains("id=\"expense-list\"", "data-count=\"0\"", "還沒有花費", "hx-swap-oob=\"true\"")
                    .doesNotContain("data-fresh");
            verify(expenseService).deleteExpense(ramen.getId(), userId);
        }

        @Test
        @DisplayName("without htmx - deletes and redirects to the list with a message")
        void delete_form() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);

            mockMvc.perform(post(base() + "/expenses/" + ramen.getId() + "/delete").with(oidcLogin()).with(csrf()))
                    .andExpect(redirectedUrl(base() + "/expenses"))
                    .andExpect(flash().attribute("success", "已刪除這筆花費"));
            verify(expenseService).deleteExpense(ramen.getId(), userId);
        }

        @Test
        @DisplayName("the service refuses (not the one who recorded it, not the owner) - 403")
        void delete_forbidden() throws Exception {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", day);
            tripWithExpenses(ramen);
            doThrow(new ForbiddenException("expense", "delete")).when(expenseService).deleteExpense(ramen.getId(), userId);

            mockMvc.perform(htmx(post(base() + "/expenses/" + ramen.getId() + "/delete")).with(csrf()))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("an expense of another trip - 404, and nothing is deleted")
        void delete_elsewhere() throws Exception {
            tripWithExpenses();
            ExpenseResponse elsewhere = expense("別人的行程", "100", day);
            elsewhere.setTripId(UUID.randomUUID());
            when(expenseService.getExpense(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Expense", elsewhere.getId().toString()));

            mockMvc.perform(htmx(post(base() + "/expenses/" + elsewhere.getId() + "/delete")).with(csrf()))
                    .andExpect(status().isNotFound());
            verify(expenseService, never()).deleteExpense(any(), any());
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void delete_tripNotFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(post(base() + "/expenses/" + UUID.randomUUID() + "/delete").with(oidcLogin()).with(csrf()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
            verify(expenseService, never()).deleteExpense(any(), any());
        }
    }

    @Nested
    @DisplayName("GET /expenses/statistics")
    class StatisticsTests {

        private void figures() {
            when(statisticsService.getCategoryBreakdown(tripId, userId)).thenReturn(CategoryBreakdownResponse.builder()
                    .categories(List.of(
                            CategoryBreakdownResponse.CategoryItem.builder().category("ACCOMMODATION").amount(new BigDecimal("9000")).build(),
                            CategoryBreakdownResponse.CategoryItem.builder().category("FOOD").amount(new BigDecimal("3000")).build()))
                    .build());
            when(statisticsService.getTrend(tripId, userId)).thenReturn(TrendResponse.builder()
                    .dataPoints(List.of(
                            TrendResponse.TrendItem.builder().date(day.minusDays(1)).amount(new BigDecimal("9000")).build(),
                            TrendResponse.TrendItem.builder().date(day).amount(new BigDecimal("3000")).build()))
                    .build());
            when(statisticsService.getMemberStatistics(tripId, userId)).thenReturn(MemberStatisticsResponse.builder()
                    .members(List.of(
                            MemberStatisticsResponse.MemberItem.builder().userId(userId).nickname("小明")
                                    .totalPaid(new BigDecimal("9000")).expenseCount(1).build(),
                            MemberStatisticsResponse.MemberItem.builder().userId(daiki).nickname("大輝").isGhost(true)
                                    .totalPaid(new BigDecimal("3000")).expenseCount(2).build(),
                            MemberStatisticsResponse.MemberItem.builder().userId(mika).nickname("美香")
                                    .totalPaid(BigDecimal.ZERO).expenseCount(0).build()))
                    .build());
        }

        @Test
        @DisplayName("htmx - the three pictures as a fragment, every figure also in words")
        void statistics_fragment() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            figures();

            ResultActions result = mockMvc.perform(htmx(get(base() + "/expenses/statistics")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/fragments :: stats"));
            String fragment = body(result);

            ExpenseChartViewHelper.Stats stats =
                    (ExpenseChartViewHelper.Stats) result.andReturn().getModelAndView().getModel().get("stats");
            assertThat(stats.shares()).hasSize(2);
            assertThat(stats.daily().days()).hasSize(2);
            assertThat(stats.payers()).hasSize(2);
            assertThat(fragment)
                    .startsWith("<div class=\"grid gap-6\" data-sheet-title=\"統計\"")
                    .contains("錢花在哪裡", "住宿", "¥9,000", "75%", "餐飲", "¥3,000", "25%")
                    .contains("每天花多少", "data-testid=\"daily-chart\"", "role=\"img\"", "viewBox=\"0 0 20.0 100\"")
                    .contains("aria-label=\"2 天，平均每天 ¥6,000；花最多的是", "data-testid=\"daily-average\">¥6,000<")
                    .contains("誰先付了多少", "小明", "大輝", "1 筆", "2 筆")
                    .doesNotContain("<html", "<canvas", "chart.js", "style=\"", "美香", "data-testid=\"stats-none\"");
        }

        @Test
        @DisplayName("opened directly - the expense page with the sheet open")
        void statistics_page() throws Exception {
            tripWithExpenses(expense("一蘭拉麵", "3000", day));
            figures();

            String page = body(mockMvc.perform(get(base() + "/expenses/statistics").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attribute("sheetCloseHref", base() + "/expenses")));

            assertThat(page).contains("open=\"open\"", "data-close-href=\"" + base() + "/expenses\"", "id=\"expense-list\"",
                    "data-testid=\"expense-stats-box\"", "錢花在哪裡");
        }

        @Test
        @DisplayName("figures that cannot be worked out leave their part out; nothing at all says so")
        void statistics_missing() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            figures();
            when(statisticsService.getTrend(tripId, userId)).thenThrow(new IllegalStateException("db is down"));

            assertThat(body(mockMvc.perform(htmx(get(base() + "/expenses/statistics"))).andExpect(status().isOk())))
                    .contains("錢花在哪裡", "誰先付了多少")
                    .doesNotContain("每天花多少", "db is down");

            when(statisticsService.getCategoryBreakdown(tripId, userId)).thenReturn(null);
            when(statisticsService.getMemberStatistics(tripId, userId)).thenReturn(null);
            assertThat(body(mockMvc.perform(htmx(get(base() + "/expenses/statistics"))).andExpect(status().isOk())))
                    .contains("data-testid=\"stats-none\"", "還沒有花費可以統計")
                    .doesNotContain("錢花在哪裡");
        }

        @Test
        @DisplayName("not a member - 403")
        void statistics_forbidden() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(statisticsService.getCategoryBreakdown(tripId, userId)).thenThrow(new ForbiddenException("No permission"));

            mockMvc.perform(htmx(get(base() + "/expenses/statistics"))).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void statistics_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(base() + "/expenses/statistics").with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }
}
