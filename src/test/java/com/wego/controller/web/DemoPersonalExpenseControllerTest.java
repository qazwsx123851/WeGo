package com.wego.controller.web;

import com.wego.config.DemoWriteFilter;
import com.wego.config.SecurityConfig;
import com.wego.security.CustomOAuth2UserService;
import com.wego.service.DemoDataProvider;
import com.wego.service.ExpenseChartViewHelper;
import com.wego.service.PersonalExpenseViewHelper;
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
 * Tests for {@link DemoPersonalExpenseController}: the sample trip's personal spending is
 * the product's own page, rendered for a visitor who is not signed in.
 */
@WebMvcTest(DemoPersonalExpenseController.class)
@Import({DemoDataProvider.class, SecurityConfig.class, DemoWriteFilter.class, PersonalExpenseViewHelper.class,
        ExpenseChartViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DemoPersonalExpenseController")
class DemoPersonalExpenseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemoDataProvider demoDataProvider;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    @Test
    @DisplayName("GET /demo/trip/personal-expenses - the product's page with the sample figures: budget, categories, days")
    void page_rendersTheProductTemplate() throws Exception {
        ResultActions result = mockMvc.perform(get("/demo/trip/personal-expenses"))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/personal"))
                .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                .andExpect(model().attribute("isDemo", true))
                .andExpect(model().attribute("tripBase", "/demo/trip"))
                .andExpect(model().attribute("personalBase", "/demo/trip/personal-expenses"));
        String page = result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");

        DemoDataProvider demo = demoDataProvider.on(LocalDate.now(ZoneId.of("Asia/Taipei")));
        PersonalExpenseViewHelper.Board board =
                (PersonalExpenseViewHelper.Board) result.andReturn().getModelAndView().getModel().get("board");
        assertThat(board.failed()).isFalse();
        assertThat(board.count()).isEqualTo(demo.getDemoPersonalExpenses().size()).isPositive();
        assertThat(board.budget().set()).isTrue();
        assertThat(board.shares()).isNotEmpty();
        assertThat(board.daily().any()).isTrue();

        assertThat(page)
                .contains("data-page=\"expenses\"", "id=\"personal-summary\"", "id=\"personal-list\"")
                .contains("role=\"progressbar\"", "data-testid=\"personal-shares\"", "data-testid=\"daily-chart\"")
                .contains("id=\"expense-tab-personal\" aria-selected=\"true\"")
                // every link stays inside the demo
                .contains("href=\"/demo/trip/expenses\"", "href=\"/demo/trip/personal-expenses/create\"",
                        "href=\"/demo/trip/personal-expenses/budget/edit\"")
                .doesNotContain("/trips/", "<canvas", "chart.js");
    }

    @Test
    @DisplayName("the demo has no address that records, edits or sets the budget")
    void noWriteAddresses() throws Exception {
        mockMvc.perform(get("/demo/trip/personal-expenses/create")).andExpect(status().isNotFound());
        mockMvc.perform(get("/demo/trip/personal-expenses/budget/edit")).andExpect(status().isNotFound());
        int recorded = mockMvc.perform(post("/demo/trip/personal-expenses").param("amount", "100").with(csrf()))
                .andReturn().getResponse().getStatus();
        int budget = mockMvc.perform(post("/demo/trip/personal-expenses/budget").param("budget", "100").with(csrf()))
                .andReturn().getResponse().getStatus();
        assertThat(recorded).isNotEqualTo(200);
        assertThat(budget).isNotEqualTo(200);
    }
}
