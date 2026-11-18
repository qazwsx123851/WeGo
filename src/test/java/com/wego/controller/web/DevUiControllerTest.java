package com.wego.controller.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
        // No navigation bar on this page
        assertThat(html).contains("data-nav=\"none\"");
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
