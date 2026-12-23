package com.wego.controller.web;

import com.wego.dto.request.CreatePersonalExpenseRequest;
import com.wego.dto.request.SetPersonalBudgetRequest;
import com.wego.dto.request.UpdatePersonalExpenseRequest;
import com.wego.dto.response.PersonalExpenseItemResponse;
import com.wego.dto.response.PersonalExpenseItemResponse.Source;
import com.wego.dto.response.PersonalExpenseSummaryResponse;
import com.wego.dto.response.PersonalExpenseSummaryResponse.BudgetStatus;
import com.wego.dto.response.TripResponse;
import com.wego.entity.PersonalExpense;
import com.wego.entity.Role;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.ValidationException;
import com.wego.security.UserPrincipal;
import com.wego.service.ExpenseChartViewHelper;
import com.wego.service.PersonalExpenseService;
import com.wego.service.PersonalExpenseViewHelper;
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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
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
 * Tests for {@link PersonalExpenseWebController}.
 *
 * @contract
 *   - The page of the viewer's own spending: what it shows, also to someone who can only
 *     look at the trip, and when the figures cannot be loaded
 *   - The sheet's addresses (the form that records one, the form that edits one, the
 *     budget): a fragment for htmx, the whole page with the sheet open when opened directly
 *   - Recording, editing, deleting, the budget: the answer to htmx and to a plain form
 *     post; a form with something wrong comes back holding what was typed
 *   - 200 / 403 / 404 for every address
 */
@WebMvcTest(PersonalExpenseWebController.class)
@Import({PersonalExpenseViewHelper.class, ExpenseChartViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
class PersonalExpenseWebControllerTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
    private PersonalExpenseService personalExpenseService;

    private UUID userId;
    private UUID tripId;
    private UserPrincipal testPrincipal;
    private TripResponse testTrip;
    private LocalDate day;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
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
                .members(List.of(
                        TripResponse.MemberSummary.builder().userId(userId).nickname("小明").role(Role.VIEWER).build(),
                        TripResponse.MemberSummary.builder().userId(UUID.randomUUID()).nickname("美香").role(Role.OWNER).build()))
                .build();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private String base() {
        return "/trips/" + tripId;
    }

    private String page() {
        return base() + "/expenses?tab=personal";
    }

    private MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true").with(oidcLogin()).with(csrf());
    }

    private MockHttpServletRequestBuilder plain(MockHttpServletRequestBuilder request) {
        return request.with(oidcLogin()).with(csrf());
    }

    private String sheetDoneMessage(MvcResult result) throws Exception {
        String trigger = result.getResponse().getHeader("HX-Trigger");
        assertThat(trigger).isNotNull().contains(BaseWebController.SHEET_DONE_EVENT).isASCII();
        return new tools.jackson.databind.ObjectMapper().readTree(trigger)
                .get(BaseWebController.SHEET_DONE_EVENT).get("message").asString();
    }

    private PersonalExpenseItemResponse mine(UUID id, String name, String amount) {
        return PersonalExpenseItemResponse.builder().source(Source.MANUAL).id(id).description(name)
                .amount(new BigDecimal(amount)).originalAmount(new BigDecimal(amount)).originalCurrency("JPY")
                .category("FOOD").expenseDate(day).build();
    }

    private PersonalExpense stored(UUID id) {
        return PersonalExpense.builder().id(id).userId(userId).tripId(tripId).description("一蘭拉麵")
                .amount(new BigDecimal("1500")).currency("JPY").category("FOOD").expenseDate(day).note("加麵").build();
    }

    /** What the person spent: the rows, and a summary that adds them up. */
    private void spent(String budget, BudgetStatus status, PersonalExpenseItemResponse... items) {
        BigDecimal total = BigDecimal.ZERO;
        for (PersonalExpenseItemResponse item : items) {
            total = total.add(item.getAmount());
        }
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        Map<LocalDate, BigDecimal> byDay = new LinkedHashMap<>();
        if (total.signum() > 0) {
            byCategory.put("FOOD", total);
            byDay.put(day, total);
        }
        when(personalExpenseService.getPersonalExpenses(userId, tripId)).thenReturn(List.of(items));
        when(personalExpenseService.getPersonalSummary(userId, tripId)).thenReturn(PersonalExpenseSummaryResponse.builder()
                .totalAmount(total).categoryBreakdown(byCategory).dailyAmounts(byDay)
                .budget(budget != null ? new BigDecimal(budget) : null).budgetStatus(status).build());
    }

    @Nested
    @DisplayName("GET /expenses?tab=personal")
    class PageTests {

        @Test
        @DisplayName("the total against the budget, the pictures, the rows day by day - also for someone who can only look at the trip")
        void page_withContent() throws Exception {
            UUID ramen = UUID.randomUUID();
            UUID hotel = UUID.randomUUID();
            PersonalExpenseItemResponse part = PersonalExpenseItemResponse.builder().source(Source.AUTO).tripExpenseId(hotel)
                    .description("飯店").amount(new BigDecimal("32000")).originalAmount(new BigDecimal("32000"))
                    .originalCurrency("JPY").category("ACCOMMODATION").paidByName("美香").expenseDate(day.minusDays(1)).build();
            spent("50000", BudgetStatus.GREEN, mine(ramen, "一蘭拉麵", "1500"), part);

            ResultActions result = mockMvc.perform(get(base() + "/expenses").param("tab", "personal").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attribute("tripBase", base()))
                    .andExpect(model().attribute("personalBase", base() + "/personal-expenses"))
                    .andExpect(model().attribute("personalHref", page()));
            String html = body(result);

            PersonalExpenseViewHelper.Board board =
                    (PersonalExpenseViewHelper.Board) result.andReturn().getModelAndView().getModel().get("board");
            assertThat(board.count()).isEqualTo(2);
            assertThat(board.groups()).hasSize(2);
            assertThat(html)
                    .contains("data-page=\"expenses\"", "id=\"personal-summary\"", "id=\"personal-list\"")
                    .contains("data-testid=\"personal-total\">¥33,500<", "¥50,000", "已使用 67%，還剩 ¥16,500。")
                    .contains("role=\"progressbar\"", "aria-valuenow=\"67\"")
                    // the tabs: this side is the one chosen, the other is a link to the team's
                    .contains("id=\"expense-tab-personal\" aria-selected=\"true\"", "id=\"expense-tab-team\" aria-selected=\"false\"")
                    .contains("href=\"" + base() + "/expenses\"")
                    // a personal expense opens its form in the sheet; a part of a shared one is a plain link to it
                    .contains("href=\"" + base() + "/personal-expenses/" + ramen + "/edit\"", "自己記的")
                    .contains("href=\"" + base() + "/expenses/" + hotel + "\"", "美香先付，你的部分")
                    .contains("href=\"" + base() + "/personal-expenses/create\"", "href=\"" + base() + "/personal-expenses/budget/edit\"")
                    .contains("錢花在哪裡", "每天花多少", "data-testid=\"daily-chart\"")
                    .doesNotContain("<canvas", "chart.js", "personal-expense.js", "location.reload", "onclick=",
                            "data-testid=\"personal-failed\"", "data-testid=\"empty-state\"", "open=\"open\"");
            // only the personal expense is marked as opening in the sheet
            assertThat(html.split("data-testid=\"personal-row-shared\"")[0]).contains("data-sheet-link");
            assertThat(html).containsPattern("href=\"" + base() + "/expenses/" + hotel + "\"(?:(?!data-sheet-link)[^>])*>");
        }

        @Test
        @DisplayName("nothing spent: the empty state holds the way to record one; no budget: the way to set one")
        void page_empty() throws Exception {
            spent(null, BudgetStatus.NONE);

            String html = body(mockMvc.perform(get(base() + "/expenses").param("tab", "personal").with(oidcLogin()))
                    .andExpect(status().isOk()));

            assertThat(html)
                    .contains("data-testid=\"empty-state\"", "還沒有自己的花費", "data-testid=\"personal-add-first\"")
                    .contains("data-testid=\"personal-budget-none\"", "設定預算", "data-testid=\"personal-total\">¥0<")
                    .doesNotContain("data-testid=\"personal-add\"", "data-testid=\"personal-charts\"", "role=\"progressbar\"");
        }

        @Test
        @DisplayName("the budget nearly used and exceeded: said in words, not only by colour")
        void page_budgetLevels() throws Exception {
            spent("1600", BudgetStatus.YELLOW, mine(UUID.randomUUID(), "一蘭拉麵", "1500"));
            assertThat(body(mockMvc.perform(get(base() + "/expenses").param("tab", "personal").with(oidcLogin()))))
                    .contains("data-level=\"warn\"", "快到預算上限了：已使用 94%，還剩 ¥100。");

            spent("1000", BudgetStatus.RED, mine(UUID.randomUUID(), "一蘭拉麵", "1500"));
            assertThat(body(mockMvc.perform(get(base() + "/expenses").param("tab", "personal").with(oidcLogin()))))
                    .contains("data-level=\"over\"", "已超出預算 ¥500。", "aria-valuenow=\"100\"", "調整預算");
        }

        @Test
        @DisplayName("figures that cannot be loaded: the page still opens and says so, without the reason")
        void page_failed() throws Exception {
            when(personalExpenseService.getPersonalExpenses(userId, tripId)).thenThrow(new IllegalStateException("db is down"));

            String html = body(mockMvc.perform(get(base() + "/expenses").param("tab", "personal").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal")));

            assertThat(html).contains("data-testid=\"personal-failed\"", "role=\"alert\"", "現在讀不到你的花費")
                    .doesNotContain("db is down", "data-testid=\"empty-state\"", "data-testid=\"personal-budget\"");
        }

        @Test
        @DisplayName("not a member - 403; a trip that cannot be opened - back to the trip list; not signed in - to the sign-in page")
        void page_refused() throws Exception {
            when(personalExpenseService.getPersonalExpenses(userId, tripId)).thenThrow(new ForbiddenException("Not a member"));
            mockMvc.perform(get(base() + "/expenses").param("tab", "personal").with(oidcLogin()))
                    .andExpect(status().isForbidden());

            when(tripService.getTrip(tripId, userId)).thenReturn(null);
            mockMvc.perform(get(base() + "/expenses").param("tab", "personal").with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));

            mockMvc.perform(get(base() + "/expenses").param("tab", "personal")).andExpect(status().is3xxRedirection());
        }

        @Test
        @DisplayName("GET /personal-expenses - the address the sample trip uses leads to the page")
        void page_otherAddress() throws Exception {
            mockMvc.perform(get(base() + "/personal-expenses").with(oidcLogin())).andExpect(redirectedUrl(page()));
        }
    }

    @Nested
    @DisplayName("GET /personal-expenses/create")
    class NewTests {

        @Test
        @DisplayName("htmx - the form alone: the trip's currency, today, the trip's days")
        void new_fragment() throws Exception {
            String fragment = body(mockMvc.perform(htmx(get(base() + "/personal-expenses/create")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-form")));

            assertThat(fragment)
                    .startsWith("<div class=\"grid gap-4\" data-testid=\"personal-form-box\" data-sheet-title=\"記一筆自己的\"")
                    .contains("action=\"" + base() + "/personal-expenses\"", "hx-post=\"" + base() + "/personal-expenses\"")
                    .contains("name=\"amount\"", "name=\"currency\"", "<option value=\"JPY\" selected=\"selected\">JPY</option>")
                    .contains("name=\"expenseDate\"", "value=\"" + day + "\"", "min=\"" + day.minusDays(1) + "\"", "max=\"" + day.plusDays(2) + "\"")
                    .containsPattern("name=\"category\"[^>]*value=\"OTHER\"[^>]*checked")
                    .contains("name=\"notes\"")
                    .contains("href=\"" + page().replace("&", "&amp;") + "\"")
                    .doesNotContain("<html", "data-testid=\"personal-delete\"", "exchangeRate");
        }

        @Test
        @DisplayName("opened directly - the page with the sheet open")
        void new_page() throws Exception {
            spent(null, BudgetStatus.NONE);

            String html = body(mockMvc.perform(get(base() + "/personal-expenses/create").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attribute("sheetCloseHref", page())));

            assertThat(html).contains("open=\"open\"", "id=\"personal-list\"", "data-testid=\"personal-form\"");
        }

        @Test
        @DisplayName("a trip that is over: the date starts on its last day")
        void new_afterTheTrip() throws Exception {
            testTrip.setStartDate(day.minusDays(30));
            testTrip.setEndDate(day.minusDays(27));

            assertThat(body(mockMvc.perform(htmx(get(base() + "/personal-expenses/create"))).andExpect(status().isOk())))
                    .contains("value=\"" + day.minusDays(27) + "\"");
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void new_tripNotFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(htmx(get(base() + "/personal-expenses/create"))).andExpect(header().string("HX-Redirect", "/trips"));
        }
    }

    @Nested
    @DisplayName("POST /personal-expenses")
    class CreateTests {

        private MockHttpServletRequestBuilder valid(MockHttpServletRequestBuilder request) {
            return request.param("amount", "1500").param("currency", "JPY").param("description", "一蘭拉麵")
                    .param("category", "FOOD").param("expenseDate", day.toString()).param("notes", "加麵");
        }

        @Test
        @DisplayName("htmx - saved: the list and the summary again, the sheet is told to close")
        void create_htmx() throws Exception {
            UUID id = UUID.randomUUID();
            when(personalExpenseService.createPersonalExpense(eq(userId), eq(tripId), any())).thenReturn(mine(id, "一蘭拉麵", "1500"));
            spent(null, BudgetStatus.NONE, mine(id, "一蘭拉麵", "1500"));

            MvcResult result = mockMvc.perform(valid(htmx(post(base() + "/personal-expenses"))))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-update"))
                    .andExpect(header().string("HX-Retarget", "#personal-list"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"))
                    .andReturn();

            ArgumentCaptor<CreatePersonalExpenseRequest> sent = ArgumentCaptor.forClass(CreatePersonalExpenseRequest.class);
            verify(personalExpenseService).createPersonalExpense(eq(userId), eq(tripId), sent.capture());
            assertThat(sent.getValue().getDescription()).isEqualTo("一蘭拉麵");
            assertThat(sent.getValue().getAmount()).isEqualByComparingTo("1500");
            assertThat(sent.getValue().getCurrency()).isEqualTo("JPY");
            assertThat(sent.getValue().getCategory()).isEqualTo("FOOD");
            assertThat(sent.getValue().getExpenseDate()).isEqualTo(day);
            assertThat(sent.getValue().getNote()).isEqualTo("加麵");
            assertThat(sent.getValue().getExchangeRate()).isNull();
            assertThat(sheetDoneMessage(result)).isEqualTo("已記一筆：一蘭拉麵 ¥1,500");
            String html = result.getResponse().getContentAsString().replaceAll("\\s+", " ").trim();
            assertThat(html).startsWith("<section id=\"personal-list\"")
                    .contains("id=\"personal-summary\"", "hx-swap-oob=\"true\"", "一蘭拉麵", "data-fresh=\"true\"")
                    .doesNotContain("<html");
        }

        @Test
        @DisplayName("a plain form post - back to the page with the message")
        void create_plain() throws Exception {
            when(personalExpenseService.createPersonalExpense(eq(userId), eq(tripId), any()))
                    .thenReturn(mine(UUID.randomUUID(), "一蘭拉麵", "1500"));

            mockMvc.perform(valid(plain(post(base() + "/personal-expenses"))))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已記一筆：一蘭拉麵 ¥1,500"));
        }

        @Test
        @DisplayName("only an amount - the expense is called after its category")
        void create_onlyAmount() throws Exception {
            when(personalExpenseService.createPersonalExpense(eq(userId), eq(tripId), any()))
                    .thenReturn(mine(UUID.randomUUID(), "交通", "320"));

            mockMvc.perform(htmx(post(base() + "/personal-expenses")).param("amount", "320").param("category", "TRANSPORT"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-update"));

            ArgumentCaptor<CreatePersonalExpenseRequest> sent = ArgumentCaptor.forClass(CreatePersonalExpenseRequest.class);
            verify(personalExpenseService).createPersonalExpense(eq(userId), eq(tripId), sent.capture());
            assertThat(sent.getValue().getDescription()).isEqualTo("交通");
            assertThat(sent.getValue().getCurrency()).isEqualTo("JPY");
            assertThat(sent.getValue().getExpenseDate()).isNull();
        }

        @Test
        @DisplayName("something wrong - 200 and the form again, holding what was typed, each message at its field")
        void create_invalid() throws Exception {
            String fragment = body(mockMvc.perform(htmx(post(base() + "/personal-expenses"))
                            .param("amount", "").param("currency", "USD").param("description", "藥妝")
                            .param("category", "SHOPPING").param("expenseDate", day.plusDays(9).toString()).param("notes", "送人的"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-form")));

            assertThat(fragment)
                    .contains("請輸入金額。", "aria-invalid=\"true\"")
                    .contains("日期要在行程期間內（" + PersonalExpenseViewHelper.period(testTrip) + "）。")
                    .contains("value=\"藥妝\"", "<option value=\"USD\" selected=\"selected\">USD</option>")
                    .containsPattern("name=\"category\"[^>]*value=\"SHOPPING\"[^>]*checked")
                    .contains("送人的", "value=\"" + day.plusDays(9) + "\"");
            verify(personalExpenseService, never()).createPersonalExpense(any(), any(), any());

            assertThat(body(mockMvc.perform(htmx(post(base() + "/personal-expenses")).param("amount", "abc"))
                    .andExpect(status().isOk())))
                    .contains("金額請只填數字，例如 4500。");
            assertThat(body(mockMvc.perform(htmx(post(base() + "/personal-expenses")).param("amount", "100").param("expenseDate", "tomorrow"))
                    .andExpect(status().isOk())))
                    .contains("日期請重新選一次。");
        }

        @Test
        @DisplayName("something wrong, a plain form post - the page with the sheet open and the form in it")
        void create_invalidPlain() throws Exception {
            spent(null, BudgetStatus.NONE);

            String html = body(mockMvc.perform(plain(post(base() + "/personal-expenses")).param("amount", "0"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal")));

            assertThat(html).contains("open=\"open\"", "金額要大於 0。", "id=\"personal-list\"");
        }

        @Test
        @DisplayName("the service refuses the day - the form again with the message at the date, not the service's words")
        void create_serviceRefusesTheDay() throws Exception {
            when(personalExpenseService.createPersonalExpense(eq(userId), eq(tripId), any()))
                    .thenThrow(new ValidationException("INVALID_DATE", "日期超出行程期間"));

            assertThat(body(mockMvc.perform(valid(htmx(post(base() + "/personal-expenses")))).andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-form"))))
                    .contains("日期要在行程期間內（", "value=\"一蘭拉麵\"")
                    .doesNotContain("日期超出行程期間");
        }

        @Test
        @DisplayName("the service refuses something else - not shown as a wrong date: the page that says it was not done")
        void create_serviceRefusesSomethingElse() throws Exception {
            when(personalExpenseService.createPersonalExpense(eq(userId), eq(tripId), any()))
                    .thenThrow(new ValidationException("INVALID_AMOUNT", "金額不對"));

            assertThat(body(mockMvc.perform(valid(htmx(post(base() + "/personal-expenses"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(view().name("error/error"))))
                    .doesNotContain("日期要在行程期間內");
        }

        @Test
        @DisplayName("not a member - 403; no CSRF token - 403; a trip that cannot be opened - back to the trip list")
        void create_refused() throws Exception {
            when(personalExpenseService.createPersonalExpense(eq(userId), eq(tripId), any()))
                    .thenThrow(new ForbiddenException("Not a member"));
            mockMvc.perform(valid(htmx(post(base() + "/personal-expenses")))).andExpect(status().isForbidden());

            mockMvc.perform(valid(post(base() + "/personal-expenses").with(oidcLogin()))).andExpect(status().isForbidden());

            when(tripService.getTrip(tripId, userId)).thenReturn(null);
            mockMvc.perform(valid(htmx(post(base() + "/personal-expenses")))).andExpect(header().string("HX-Redirect", "/trips"));
        }
    }

    @Nested
    @DisplayName("GET /personal-expenses/{id}/edit, POST /personal-expenses/{id}")
    class EditTests {

        private final UUID id = UUID.randomUUID();

        @Test
        @DisplayName("htmx - the form holding the expense, with the way to delete it")
        void edit_fragment() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));

            String fragment = body(mockMvc.perform(htmx(get(base() + "/personal-expenses/" + id + "/edit")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-form")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"編輯花費\"", "action=\"" + base() + "/personal-expenses/" + id + "\"")
                    .contains("value=\"1500\"", "value=\"一蘭拉麵\"", "加麵")
                    .containsPattern("name=\"category\"[^>]*value=\"FOOD\"[^>]*checked")
                    .contains("action=\"" + base() + "/personal-expenses/" + id + "/delete\"", "hx-confirm=\"刪除這筆花費？\"",
                            "data-testid=\"personal-delete\"")
                    .doesNotContain("<html");
        }

        @Test
        @DisplayName("opened directly - the page with the sheet open")
        void edit_page() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));
            spent(null, BudgetStatus.NONE, mine(id, "一蘭拉麵", "1500"));

            assertThat(body(mockMvc.perform(get(base() + "/personal-expenses/" + id + "/edit").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal"))))
                    .contains("open=\"open\"", "data-testid=\"personal-form\"", "data-testid=\"personal-row\"");
        }

        @Test
        @DisplayName("someone else's expense, or one of another trip - 404")
        void edit_notFound() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId))
                    .thenThrow(new ResourceNotFoundException("PersonalExpense", id.toString()));

            mockMvc.perform(htmx(get(base() + "/personal-expenses/" + id + "/edit"))).andExpect(status().isNotFound());
            mockMvc.perform(htmx(post(base() + "/personal-expenses/" + id)).param("amount", "100")).andExpect(status().isNotFound());
            mockMvc.perform(htmx(post(base() + "/personal-expenses/" + id + "/delete"))).andExpect(status().isNotFound());
            verify(personalExpenseService, never()).updatePersonalExpense(any(), any(), any());
            verify(personalExpenseService, never()).deletePersonalExpense(any(), any());
        }

        @Test
        @DisplayName("saved - the currency is sent only when it changed; the list comes back, the sheet is told to close")
        void update_htmx() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));
            when(personalExpenseService.updatePersonalExpense(eq(id), eq(userId), any())).thenReturn(mine(id, "一蘭拉麵", "1800"));
            spent(null, BudgetStatus.NONE, mine(id, "一蘭拉麵", "1800"));

            MvcResult result = mockMvc.perform(htmx(post(base() + "/personal-expenses/" + id))
                            .param("amount", "1800").param("currency", "JPY").param("description", "一蘭拉麵")
                            .param("category", "FOOD").param("expenseDate", day.toString()).param("notes", ""))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-update"))
                    .andExpect(header().string("HX-Retarget", "#personal-list"))
                    .andReturn();

            ArgumentCaptor<UpdatePersonalExpenseRequest> sent = ArgumentCaptor.forClass(UpdatePersonalExpenseRequest.class);
            verify(personalExpenseService).updatePersonalExpense(eq(id), eq(userId), sent.capture());
            assertThat(sent.getValue().getAmount()).isEqualByComparingTo("1800");
            assertThat(sent.getValue().getCurrency()).isNull();
            assertThat(sent.getValue().getNote()).isEmpty();
            assertThat(sheetDoneMessage(result)).isEqualTo("已更新：一蘭拉麵 ¥1,800");
        }

        @Test
        @DisplayName("something wrong - the form again, still the edit form")
        void update_invalid() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));

            assertThat(body(mockMvc.perform(htmx(post(base() + "/personal-expenses/" + id)).param("amount", "-5").param("description", "拉麵"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-form"))))
                    .contains("金額要大於 0。", "value=\"拉麵\"", "action=\"" + base() + "/personal-expenses/" + id + "\"",
                            "data-testid=\"personal-delete\"");
            verify(personalExpenseService, never()).updatePersonalExpense(any(), any(), any());
        }

        @Test
        @DisplayName("a plain form post - back to the page with the message")
        void update_plain() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));
            when(personalExpenseService.updatePersonalExpense(eq(id), eq(userId), any())).thenReturn(mine(id, "一蘭拉麵", "1800"));

            mockMvc.perform(plain(post(base() + "/personal-expenses/" + id)).param("amount", "1800"))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已更新：一蘭拉麵 ¥1,800"));
        }
    }

    @Nested
    @DisplayName("POST /personal-expenses/{id}/delete")
    class DeleteTests {

        private final UUID id = UUID.randomUUID();

        @Test
        @DisplayName("htmx - deleted: the list without it, the sheet is told to close")
        void delete_htmx() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));
            spent(null, BudgetStatus.NONE);

            MvcResult result = mockMvc.perform(htmx(post(base() + "/personal-expenses/" + id + "/delete")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-update"))
                    .andExpect(header().string("HX-Retarget", "#personal-list"))
                    .andReturn();

            verify(personalExpenseService).deletePersonalExpense(id, userId);
            assertThat(sheetDoneMessage(result)).isEqualTo("已刪除：一蘭拉麵");
            assertThat(result.getResponse().getContentAsString()).contains("data-testid=\"empty-state\"");
        }

        @Test
        @DisplayName("a plain form post - back to the page with the message; no CSRF token - 403")
        void delete_plain() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));

            mockMvc.perform(plain(post(base() + "/personal-expenses/" + id + "/delete")))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "已刪除：一蘭拉麵"));
            mockMvc.perform(post(base() + "/personal-expenses/" + id + "/delete").with(oidcLogin()))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("the service refuses - 403")
        void delete_forbidden() throws Exception {
            when(personalExpenseService.getPersonalExpenseById(id, userId, tripId)).thenReturn(stored(id));
            doThrow(new ForbiddenException("Not your expense")).when(personalExpenseService).deletePersonalExpense(id, userId);

            mockMvc.perform(htmx(post(base() + "/personal-expenses/" + id + "/delete"))).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("the budget")
    class BudgetTests {

        @Test
        @DisplayName("GET /personal-expenses/budget/edit - the form, holding the budget as it is")
        void budget_form() throws Exception {
            spent("50000.00", BudgetStatus.GREEN);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/personal-expenses/budget/edit")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: budget-form")));
            assertThat(fragment)
                    .startsWith("<div class=\"grid gap-4\" data-sheet-title=\"個人預算\"")
                    .contains("action=\"" + base() + "/personal-expenses/budget\"", "name=\"budget\"", "value=\"50000\"")
                    .doesNotContain("<html");

            assertThat(body(mockMvc.perform(get(base() + "/personal-expenses/budget/edit").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal"))))
                    .contains("open=\"open\"", "data-testid=\"budget-form\"", "id=\"personal-list\"");
        }

        @Test
        @DisplayName("POST /personal-expenses/budget - saved: the summary shows it, the sheet is told to close")
        void budget_set() throws Exception {
            spent("50000", BudgetStatus.GREEN, mine(UUID.randomUUID(), "一蘭拉麵", "1500"));

            MvcResult result = mockMvc.perform(htmx(post(base() + "/personal-expenses/budget")).param("budget", "50,000"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/personal-fragments :: personal-update"))
                    .andExpect(header().string("HX-Retarget", "#personal-list"))
                    .andReturn();

            ArgumentCaptor<SetPersonalBudgetRequest> sent = ArgumentCaptor.forClass(SetPersonalBudgetRequest.class);
            verify(personalExpenseService).setPersonalBudget(eq(tripId), eq(userId), sent.capture());
            assertThat(sent.getValue().getBudget()).isEqualByComparingTo("50000");
            assertThat(sheetDoneMessage(result)).isEqualTo("預算設成 ¥50,000");
            assertThat(result.getResponse().getContentAsString()).contains("已使用 3%，還剩 ¥48,500。");

            mockMvc.perform(plain(post(base() + "/personal-expenses/budget")).param("budget", "50000"))
                    .andExpect(redirectedUrl(page()))
                    .andExpect(flash().attribute("success", "預算設成 ¥50,000"));
        }

        @Test
        @DisplayName("something wrong - the form again with what to do, holding what was typed")
        void budget_invalid() throws Exception {
            Map<String, String> cases = new LinkedHashMap<>();
            cases.put("", "請輸入預算。");
            cases.put("很多", "預算請只填數字，例如 50000。");
            cases.put("0", "預算要大於 0。");
            cases.put("-100", "預算要大於 0。");
            cases.put("12345678901", "預算最多 10 位數，小數最多 2 位。");
            cases.put("100.123", "預算最多 10 位數，小數最多 2 位。");
            for (Map.Entry<String, String> wrong : cases.entrySet()) {
                String fragment = body(mockMvc.perform(htmx(post(base() + "/personal-expenses/budget")).param("budget", wrong.getKey()))
                        .andExpect(status().isOk())
                        .andExpect(view().name("expense/personal-fragments :: budget-form")));
                assertThat(fragment).as(wrong.getKey()).contains(wrong.getValue(), "aria-invalid=\"true\"");
                if (!wrong.getKey().isEmpty()) {
                    assertThat(fragment).contains("value=\"" + wrong.getKey() + "\"");
                }
            }
            verify(personalExpenseService, never()).setPersonalBudget(any(), any(), any());
        }

        @Test
        @DisplayName("not a member - 403; a trip that cannot be opened - back to the trip list")
        void budget_refused() throws Exception {
            doThrow(new ForbiddenException("Not a member")).when(personalExpenseService).setPersonalBudget(eq(tripId), eq(userId), any());
            mockMvc.perform(htmx(post(base() + "/personal-expenses/budget")).param("budget", "100")).andExpect(status().isForbidden());

            when(tripService.getTrip(tripId, userId)).thenReturn(null);
            mockMvc.perform(htmx(post(base() + "/personal-expenses/budget")).param("budget", "100")).andExpect(header().string("HX-Redirect", "/trips"));
            mockMvc.perform(htmx(get(base() + "/personal-expenses/budget/edit"))).andExpect(header().string("HX-Redirect", "/trips"));
        }
    }
}
