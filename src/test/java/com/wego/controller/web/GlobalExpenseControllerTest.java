package com.wego.controller.web;

import com.wego.dto.response.TripExpenseSummaryResponse;
import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import com.wego.service.GlobalExpenseService;
import com.wego.service.GlobalExpenseViewHelper;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_GLOBAL;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for GlobalExpenseController: the expense page across trips, rendered.
 */
@WebMvcTest(GlobalExpenseController.class)
@Import(GlobalExpenseViewHelper.class)
@ActiveProfiles("test")
class GlobalExpenseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TripService tripService;

    @MockBean
    private GlobalExpenseService globalExpenseService;

    private UUID userId;
    private UserPrincipal testPrincipal;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        testPrincipal = new UserPrincipal(User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .provider("google")
                .providerId("google-id")
                .build());
    }

    private RequestPostProcessor oauth2Login() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private TripExpenseSummaryResponse trip(UUID id, String title, String currency, String total, int count, String balance) {
        return TripExpenseSummaryResponse.builder().tripId(id).tripTitle(title).baseCurrency(currency)
                .totalExpenses(new BigDecimal(total)).expenseCount(count).userBalance(new BigDecimal(balance)).build();
    }

    @Test
    @DisplayName("GET /expenses: both figures, and each trip leads to its own expense page")
    void showExpenseOverview_listsTrips() throws Exception {
        UUID tokyo = UUID.randomUUID();
        UUID tainan = UUID.randomUUID();
        UUID even = UUID.randomUUID();
        when(globalExpenseService.getTripSummaries(userId)).thenReturn(List.of(
                trip(tokyo, "東京四天", "TWD", "48000", 12, "3200"),
                trip(tainan, "台南兩天", "TWD", "6000", 4, "-1050"),
                trip(even, "宜蘭一天", "TWD", "900", 1, "0")));

        ResultActions result = mockMvc.perform(get("/expenses").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/global-overview"))
                .andExpect(usesPageLayout(NAV_GLOBAL, "expenses"));
        String page = body(result);

        assertThat(page).contains("data-ui=\"v3\"").contains("data-page=\"all-expenses\"");
        assertThat(page).contains("你可以收回</dt> <dd>NT$3,200</dd>").contains("你還要付</dt> <dd>NT$1,050</dd>");
        assertThat(page).contains("href=\"/trips/" + tokyo + "/expenses\"")
                .contains("href=\"/trips/" + tainan + "/expenses\"")
                .contains("href=\"/trips/" + even + "/expenses\"");
        assertThat(page).contains("data-testid=\"expense-overview-open\"").contains("data-testid=\"expense-overview-even\"");
        assertThat(page).contains("花了 NT$48,000　12 筆");
        assertThat(page).doesNotContain("data-testid=\"empty-state\"");
        // The words of the old page are gone
        assertThat(page).doesNotContain("分帳");
    }

    @Test
    @DisplayName("GET /expenses: nothing either way is said in words, without figures")
    void showExpenseOverview_allEven() throws Exception {
        when(globalExpenseService.getTripSummaries(userId)).thenReturn(List.of(
                trip(UUID.randomUUID(), "宜蘭一天", "TWD", "900", 1, "0")));

        String page = body(mockMvc.perform(get("/expenses").with(oauth2Login())).andExpect(status().isOk()));

        assertThat(page).contains("你沒有要收或要付的錢");
        assertThat(page).doesNotContain("data-testid=\"expense-overview-figure\"");
    }

    @Test
    @DisplayName("GET /expenses: no shared expenses yet: the empty state leads to the trips")
    void showExpenseOverview_empty() throws Exception {
        when(globalExpenseService.getTripSummaries(userId)).thenReturn(List.of());

        String page = body(mockMvc.perform(get("/expenses").with(oauth2Login())).andExpect(status().isOk()));

        assertThat(page).contains("data-testid=\"empty-state\"").contains("還沒有花費")
                .contains("data-testid=\"expense-overview-trips\"");
        assertThat(page).doesNotContain("data-testid=\"expense-overview-summary\"");
    }

    @Test
    @DisplayName("GET /expenses: signing in is required")
    void showExpenseOverview_notAuthenticated_shouldRedirect() throws Exception {
        mockMvc.perform(get("/expenses"))
                .andExpect(status().is3xxRedirection());
    }
}
