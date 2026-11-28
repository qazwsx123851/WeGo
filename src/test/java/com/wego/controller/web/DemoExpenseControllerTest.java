package com.wego.controller.web;

import com.wego.config.DemoWriteFilter;
import com.wego.config.SecurityConfig;
import com.wego.dto.response.ExpenseResponse;
import com.wego.security.CustomOAuth2UserService;
import com.wego.service.DemoDataProvider;
import com.wego.service.ExpenseChartViewHelper;
import com.wego.service.ExpenseViewHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for {@link DemoExpenseController}: the sample trip's expenses are the product's own
 * templates, rendered for a visitor who is not signed in.
 */
@WebMvcTest(DemoExpenseController.class)
@Import({DemoDataProvider.class, SecurityConfig.class, DemoWriteFilter.class, ExpenseViewHelper.class,
        ExpenseChartViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DemoExpenseController")
class DemoExpenseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemoDataProvider demoDataProvider;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private DemoDataProvider today() {
        return demoDataProvider.on(LocalDate.now(ZoneId.of("Asia/Taipei")));
    }

    @Test
    @DisplayName("GET /demo/trip/expenses - the product's expense page with the sample trip's expenses")
    void list_rendersTheProductTemplate() throws Exception {
        ResultActions result = mockMvc.perform(get("/demo/trip/expenses"))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                .andExpect(model().attributeExists("trip", "board", "members"))
                .andExpect(model().attribute("isDemo", true))
                .andExpect(model().attribute("tripBase", "/demo/trip"))
                .andExpect(model().attribute("canEdit", true))
                .andExpect(model().attribute("personalHref", "/demo/trip/personal-expenses"));
        String page = body(result);

        ExpenseViewHelper.Board board = (ExpenseViewHelper.Board) result.andReturn().getModelAndView().getModel().get("board");
        assertThat(board.count()).isEqualTo(today().getDemoExpenses().size()).isPositive();
        assertThat(board.summary().open()).isEqualTo(today().getDemoSettlement().getSettlements().size());

        ExpenseResponse first = today().getDemoExpenses().get(0);
        assertThat(page)
                .contains("data-page=\"expenses\"", "id=\"expense-summary\"", "id=\"expense-list\"", "data-testid=\"expense-group\"")
                .contains(first.getDescription())
                // every link stays inside the demo
                .contains("href=\"/demo/trip/expenses/" + first.getId() + "\"", "href=\"/demo/trip/expenses/create\"",
                        "href=\"/demo/trip/personal-expenses\"")
                .doesNotContain("/trips/")
                // settling and the statistics are the sample trip's own
                .contains("data-testid=\"expense-open\"", "href=\"/demo/trip/settlement\"", "href=\"/demo/trip/expenses/statistics\"");
    }

    @Test
    @DisplayName("GET /demo/trip/expenses/statistics - the statistics in the sheet, from the sample trip's expenses")
    void statistics() throws Exception {
        ResultActions result = mockMvc.perform(get("/demo/trip/expenses/statistics").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/fragments :: stats"));
        String fragment = body(result);

        ExpenseChartViewHelper.Stats stats =
                (ExpenseChartViewHelper.Stats) result.andReturn().getModelAndView().getModel().get("stats");
        assertThat(stats.shares()).isNotEmpty();
        assertThat(stats.daily().any()).isTrue();
        assertThat(stats.payers()).isNotEmpty();
        assertThat(fragment)
                .contains("data-testid=\"expense-stats-box\"", "錢花在哪裡", "每天花多少", "誰先付了多少", "data-testid=\"daily-chart\"")
                .doesNotContain("<html", "/trips/", "<canvas");

        String page = body(mockMvc.perform(get("/demo/trip/expenses/statistics"))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "expenses")));
        assertThat(page).contains("open=\"open\"", "data-close-href=\"/demo/trip/expenses\"", "data-testid=\"expense-stats-box\"");
    }

    @Test
    @DisplayName("GET /demo/trip/expenses/{id} - the expense in the sheet: a fragment for htmx, the page with the sheet open otherwise")
    void detail() throws Exception {
        ExpenseResponse expense = today().getDemoExpenses().get(0);

        String fragment = body(mockMvc.perform(get("/demo/trip/expenses/{id}", expense.getId()).header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/fragments :: detail")));
        assertThat(fragment)
                .contains("data-testid=\"expense-detail\"", expense.getDescription())
                // what an editor sees; the demo answers each with the sign-in prompt
                .contains("href=\"/demo/trip/expenses/" + expense.getId() + "/edit\"")
                .contains("action=\"/demo/trip/expenses/" + expense.getId() + "/delete\"")
                .doesNotContain("<html", "/trips/");

        String page = body(mockMvc.perform(get("/demo/trip/expenses/{id}", expense.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "expenses")));
        assertThat(page).contains("open=\"open\"", "data-close-href=\"/demo/trip/expenses\"", "id=\"expense-list\"");
    }

    @Test
    @DisplayName("every expense of the sample trip renders in the sheet")
    void detail_everyExpense() throws Exception {
        for (ExpenseResponse expense : today().getDemoExpenses()) {
            mockMvc.perform(get("/demo/trip/expenses/{id}", expense.getId()).header("HX-Request", "true"))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("GET /demo/trip/expenses/{id} for an expense the sample trip does not have - 404")
    void detail_unknown_returns404() throws Exception {
        mockMvc.perform(get("/demo/trip/expenses/{id}", UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("the demo has no address that records or edits: the form's addresses are not found, and nothing can be posted")
    void noWriteAddresses() throws Exception {
        ExpenseResponse expense = today().getDemoExpenses().get(0);

        mockMvc.perform(get("/demo/trip/expenses/{id}/edit", expense.getId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/demo/trip/expenses/create")).andExpect(status().isNotFound());
        int deleted = mockMvc.perform(post("/demo/trip/expenses/{id}/delete", expense.getId()).with(csrf()))
                .andReturn().getResponse().getStatus();
        int recorded = mockMvc.perform(post("/demo/trip/expenses").param("amount", "100").with(csrf()))
                .andReturn().getResponse().getStatus();
        assertThat(deleted).isNotEqualTo(200);
        assertThat(recorded).isNotEqualTo(200);
    }
}
