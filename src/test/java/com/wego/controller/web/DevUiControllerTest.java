package com.wego.controller.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static com.wego.controller.web.LayoutAssertions.NAV_GLOBAL;
import static com.wego.controller.web.LayoutAssertions.NAV_NONE;
import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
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

        String html = result.getResponse().getContentAsString().replaceAll("\\s+", " ");
        assertThat(html).contains("data-ui=\"v3\"");
        assertThat(html).contains("data-testid=\"dev-ui\"");
        assertThat(html).contains("id=\"live-region\"");
    }

    @Test
    @DisplayName("wears the demo trip's navigation bar by default, so the bar shows without a login")
    void show_default_shouldShowTripNav() throws Exception {
        mockMvc.perform(get("/dev/ui").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("devNav", "trip"))
                .andExpect(usesPageLayout(NAV_TRIP, "overview"))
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
                .andExpect(usesPageLayout(NAV_TRIP, "overview"));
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
}
