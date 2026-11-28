package com.wego.controller.web;

import com.wego.config.DemoWriteFilter;
import com.wego.config.SecurityConfig;
import com.wego.security.CustomOAuth2UserService;
import com.wego.service.DemoDataProvider;
import com.wego.service.SettlementViewHelper;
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
 * Tests for {@link DemoSettlementController}: settling the sample trip is the product's own
 * page, rendered for a visitor who is not signed in.
 */
@WebMvcTest(DemoSettlementController.class)
@Import({DemoDataProvider.class, SecurityConfig.class, DemoWriteFilter.class, SettlementViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DemoSettlementController")
class DemoSettlementControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemoDataProvider demoDataProvider;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    @Test
    @DisplayName("GET /demo/trip/settlement - the product's settling page with the sample trip's payments")
    void page_rendersTheProductTemplate() throws Exception {
        ResultActions result = mockMvc.perform(get("/demo/trip/settlement"))
                .andExpect(status().isOk())
                .andExpect(view().name("expense/settlement"))
                .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                .andExpect(model().attribute("isDemo", true))
                .andExpect(model().attribute("tripBase", "/demo/trip"))
                .andExpect(model().attribute("settleBase", "/demo/trip/settlement"));
        String page = result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");

        DemoDataProvider demo = demoDataProvider.on(LocalDate.now(ZoneId.of("Asia/Taipei")));
        SettlementViewHelper.Board board = (SettlementViewHelper.Board) result.andReturn().getModelAndView().getModel().get("board");
        assertThat(board.state()).isEqualTo(SettlementViewHelper.STATE_OPEN);
        assertThat(board.open()).hasSameSizeAs(demo.getDemoSettlement().getSettlements());
        assertThat(board.paid()).isEmpty();
        // what the page says about "you" is about the sample trip's first member
        UUID first = demo.getDemoTrip().getMembers().get(0).getUserId();
        assertThat(board.open()).anyMatch(pay -> pay.note() != null
                && (first.equals(pay.fromId()) || first.equals(pay.toId())));

        assertThat(page)
                .contains("data-page=\"settlement\"", "id=\"settle-board\"", "data-testid=\"settle-card\"")
                .contains("href=\"/demo/trip/expenses\"")
                // what an editor sees; the demo answers each with the sign-in prompt
                .contains("action=\"/demo/trip/settlement/settle\"")
                .doesNotContain("/trips/");
    }

    @Test
    @DisplayName("nothing can be marked as paid on the sample trip")
    void noWriteAddresses() throws Exception {
        int marked = mockMvc.perform(post("/demo/trip/settlement/settle").with(csrf())
                        .param("from", UUID.randomUUID().toString()).param("to", UUID.randomUUID().toString()))
                .andReturn().getResponse().getStatus();
        int takenBack = mockMvc.perform(post("/demo/trip/settlement/unsettle").with(csrf())
                        .param("from", UUID.randomUUID().toString()).param("to", UUID.randomUUID().toString()))
                .andReturn().getResponse().getStatus();

        assertThat(marked).isNotEqualTo(200);
        assertThat(takenBack).isNotEqualTo(200);
    }
}
