package com.wego.controller.web;

import com.wego.config.SecurityConfig;
import com.wego.security.CustomOAuth2UserService;
import com.wego.domain.trip.TripPhase;
import com.wego.service.DemoDataProvider;
import com.wego.service.MemberViewHelper;
import com.wego.service.TripOverviewViewHelper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.showsAssistant;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Web controller tests for {@link DemoTripController}.
 *
 * <p>Demo routes are public (no auth) so we don't mock OAuth principals.
 * Real {@link DemoDataProvider} bean is imported (deterministic data, no
 * external dependencies) so we don't mock it.
 */
@WebMvcTest(DemoTripController.class)
@Import({DemoDataProvider.class, SecurityConfig.class, TripOverviewViewHelper.class, MemberViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
@DisplayName("DemoTripController")
class DemoTripControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomOAuth2UserService customOAuth2UserService;

    private static TripOverviewViewHelper.Overview overviewOf(MvcResult result) {
        return (TripOverviewViewHelper.Overview) result.getModelAndView().getModel().get("overview");
    }

    @Test
    @DisplayName("GET /demo/trip shows the product's overview, without signing in")
    void showDemoTrip_returnsTheProductsTemplate() throws Exception {
        mockMvc.perform(get("/demo/trip"))
                .andExpect(status().isOk())
                .andExpect(view().name("trip/view"))
                .andExpect(usesPageLayout(NAV_TRIP, "overview"))
                .andExpect(model().attributeExists("trip", "members", "overview"))
                .andExpect(model().attribute("isDemo", true))
                .andExpect(model().attribute("tripBase", "/demo/trip"))
                .andExpect(model().attribute("canEdit", true))
                .andExpect(model().attribute("isOwner", false))
                .andExpect(content().string(containsString("data-testid=\"demo-note\"")))
                .andExpect(content().string(containsString("data-testid=\"trip-overview-page\"")))
                .andExpect(showsAssistant("/api/demo/chat", true));
    }

    @Test
    @DisplayName("the demo trip is always on its second day, so the overview shows a trip under way")
    void showDemoTrip_isUnderWay() throws Exception {
        MvcResult result = mockMvc.perform(get("/demo/trip"))
                .andExpect(content().string(containsString("data-phase=\"during\"")))
                .andExpect(content().string(containsString("data-testid=\"overview-spent\"")))
                .andReturn();

        TripOverviewViewHelper.Overview overview = overviewOf(result);
        assertThat(overview.phase()).isEqualTo(TripPhase.DURING);
        assertThat(overview.during().day()).isEqualTo(2);
        assertThat(overview.during().stops()).isEqualTo(7);
        assertThat(overview.during().spentCount()).isEqualTo(3);
        assertThat(overview.during().spent()).isEqualTo("¥25,200");
    }

    @Test
    @DisplayName("today's documents: the ticket of one of today's stops, leading to that document in the demo")
    void showDemoTrip_todaysDocuments() throws Exception {
        MvcResult result = mockMvc.perform(get("/demo/trip"))
                .andExpect(content().string(containsString("data-testid=\"overview-ticket\"")))
                .andExpect(content().string(containsString("href=\"/demo/trip/documents/00000000-0000-0000-0000-000000000303\"")))
                .andReturn();

        assertThat(overviewOf(result).during().tickets())
                .extracting(TripOverviewViewHelper.Ticket::title, TripOverviewViewHelper.Ticket::sub, TripOverviewViewHelper.Ticket::icon)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("\u6e0b\u8c37 Sky \u5165\u5834\u5238", "\u5716\u7247\u3000\u6e0b\u8c37 Sky \u5c55\u671b\u53f0", "ticket"));
    }

    @Test
    @DisplayName("…also for a reader on the other side of the date line")
    void showDemoTrip_followsTheReadersDay() throws Exception {
        for (String zone : new String[] {"Pacific/Kiritimati", "Etc/GMT+12"}) {
            MvcResult result = mockMvc.perform(get("/demo/trip").cookie(new Cookie(ViewerTime.COOKIE, zone)))
                    .andExpect(status().isOk())
                    .andReturn();

            assertThat(overviewOf(result).during()).as(zone).isNotNull();
            assertThat(overviewOf(result).during().day()).as(zone).isEqualTo(2);
        }
    }

    @Test
    @DisplayName("every link of the page stays inside the demo")
    void showDemoTrip_linksStayInTheDemo() throws Exception {
        mockMvc.perform(get("/demo/trip"))
                .andExpect(content().string(not(containsString("href=\"/trips"))))
                .andExpect(content().string(containsString("href=\"/demo/trip/expenses\"")))
                .andExpect(content().string(containsString("href=\"/demo/trip/activities?day=2\"")))
                .andExpect(content().string(containsString("href=\"/demo/trip/members\"")));
    }

    @Test
    @DisplayName("the members' sheet over the demo's overview: everyone, an invite to ask for, nobody to manage")
    void showDemoMembers() throws Exception {
        String html = mockMvc.perform(get("/demo/trip/members"))
                .andExpect(status().isOk())
                .andExpect(view().name("trip/view"))
                .andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");

        assertThat(html).contains("data-testid=\"trip-overview-page\"").contains("data-testid=\"member-sheet\"");
        assertThat(html).containsPattern("<wego-sheet id=\"route-sheet\"[^>]*open=\"open\"[^>]*data-close-href=\"/demo/trip\"");
        assertThat(html).contains("<b>小明</b><span>（你）</span>").contains("建立者");
        // The form that the sign-in prompt answers; nothing under /demo is ever written
        assertThat(html).contains("hx-post=\"/demo/trip/members/invite\"");
        assertThat(html).doesNotContain("/demo/trip/members/0").doesNotContain("member-leave").doesNotContain("member-waiting-form");
    }

    @Test
    @DisplayName("asked by htmx: the sheet's content alone")
    void showDemoMembers_fragment() throws Exception {
        String html = mockMvc.perform(get("/demo/trip/members").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("member/fragments :: list"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("data-sheet-address=\"/demo/trip/members\"").doesNotContain("<html");
    }
}
