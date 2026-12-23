package com.wego.controller.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static com.wego.controller.web.WebTestSupport.body;
import static com.wego.controller.web.LayoutAssertions.NAV_GLOBAL;
import static com.wego.controller.web.LayoutAssertions.NAV_NONE;
import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.showsLayoutAndNav;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for DevUiController with the "dev" profile on, where the component page exists.
 * {@link DevUiControllerDisabledTest} covers every other profile.
 *
 * @contract
 *   - the page renders with the real layout and fragments (a template error fails here)
 *   - every icon in the sprite is listed
 *   - every fragment of fragments/ui is rendered, once, and completely on the server
 */
@WebMvcTest(DevUiController.class)
@ActiveProfiles({"test", "dev"})
class DevUiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("renders the component page in the rebuilt UI's scope")
    void show_devProfile_shouldRenderPage() throws Exception {
        MvcResult result = mockMvc.perform(get("/dev/ui").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(view().name("dev/ui"))
                .andExpect(model().attributeExists("icons"))
                .andReturn();

        String html = body(result);
        assertThat(html).doesNotContain("data-ui=");
        assertThat(html).contains("data-testid=\"dev-ui\"");
        assertThat(html).contains("id=\"live-region\"");
    }

    @Test
    @DisplayName("wears the demo trip's navigation bar by default, so the bar shows without a login")
    void show_default_shouldShowTripNav() throws Exception {
        mockMvc.perform(get("/dev/ui").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("devNav", "trip"))
                .andExpect(showsLayoutAndNav(NAV_TRIP, "overview"))
                .andExpect(content().string(containsString("href=\"/demo/trip/activities\"")));
    }

    @Test
    @DisplayName("?nav=global shows the global bar, ?nav=none no bar, anything else the trip bar")
    void show_navParameter_shouldChooseTheBar() throws Exception {
        mockMvc.perform(get("/dev/ui").param("nav", "global").with(oauth2Login()))
                .andExpect(usesPageLayout(NAV_GLOBAL, "trips"));
        mockMvc.perform(get("/dev/ui").param("nav", "none").with(oauth2Login()))
                .andExpect(usesPageLayout(NAV_NONE));
        mockMvc.perform(get("/dev/ui").param("nav", "\"><script>").with(oauth2Login()))
                .andExpect(model().attribute("devNav", "trip"))
                .andExpect(showsLayoutAndNav(NAV_TRIP, "overview"));
    }

    @Test
    @DisplayName("lists every icon of the sprite, each drawn from the sprite")
    void show_shouldListEveryIcon() throws Exception {
        MvcResult result = mockMvc.perform(get("/dev/ui").with(oauth2Login()))
                .andExpect(status().isOk())
                .andReturn();

        @SuppressWarnings("unchecked")
        List<String> icons = (List<String>) result.getModelAndView().getModel().get("icons");
        assertThat(icons).contains("plane", "pin", "receipt", "file", "list", "user", "x", "check", "alert");
        assertThat(icons).doesNotHaveDuplicates();

        // The sprite URL carries a content hash when resource versioning is on
        String html = result.getResponse().getContentAsString();
        for (String icon : icons) {
            assertThat(html).containsPattern("/images/icons(-[0-9a-f]+)?\\.svg#i-" + icon + "\"");
        }
    }

    @Test
    @DisplayName("renders the controls, lists and states of fragments/ui, each once and without script")
    void show_shouldRenderControlsListsAndStates() throws Exception {
        String html = mockMvc.perform(get("/dev/ui").with(oauth2Login()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");

        for (String section : List.of("buttons", "forms", "segmented", "amount", "dates", "page-header",
                "cards", "route", "rows", "todos", "flap", "states")) {
            assertThat(html).as("section %s", section).contains("data-testid=\"dev-" + section + "\"");
        }
        // Nothing of Thymeleaf is left in the output
        assertThat(html).doesNotContain("th:");

        // A fragment selector also matches tag names: a fragment called "button" would bring
        // every <button> of its file along. Each of these is in the page exactly once.
        for (String testId : List.of("dev-btn-accent-md", "dev-btn-icon-only", "dev-btn-link", "dev-field-note",
                "dev-field-currency", "dev-summary", "dev-meter")) {
            assertThat(html.split("data-testid=\"" + testId + "\"", -1)).as(testId).hasSize(2);
        }

        // What must be right before any script runs
        assertThat(html).contains("data-testid=\"dev-amount-input-symbol\">¥<");           // the currency's sign
        assertThat(html).contains("data-field-count>9/50<");                                // characters used
        assertThat(html).contains("aria-invalid=\"true\" aria-describedby=\"dev-field-invalid-msg\"");
        assertThat(html).contains("<wego-flap value=\"NRT\">NRT</wego-flap>");              // the value as text
        assertThat(html).contains("data-date-start id=\"dev-dates-range-start\" name=\"startDate\" value=\"2026-04-10\"");
        assertThat(html).containsPattern("<li class=\"ui-stop\"[^>]*data-id=\"narita\"[^>]*data-line=\"move\"");
        // Five members: three avatars and the rest as a number
        assertThat(html).contains("aria-label=\"成員：小明、大雄、阿哲、小美、怡君\"").contains(">+2<");
    }
}
