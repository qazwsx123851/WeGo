package com.wego.controller.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The component page must not exist outside the "dev" and "e2e" profiles.
 *
 * Runs the whole application (with the real SecurityConfig) in the "test" profile, which
 * stands for every profile that is neither of the two — production included.
 *
 * @contract
 *   - DevUiController is not a bean
 *   - /dev/ui answers 404 for a visitor and for a signed-in user (never a login redirect:
 *     the path is permitted, there is just nothing behind it)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DevUiControllerDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("the controller is not registered")
    void controller_otherProfile_shouldNotExist() {
        assertThat(context.getBeanNamesForType(DevUiController.class)).isEmpty();
    }

    @Test
    @DisplayName("/dev/ui is 404 for a visitor")
    void show_otherProfile_visitor_shouldBeNotFound() throws Exception {
        mockMvc.perform(get("/dev/ui"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("/dev/ui is 404 for a signed-in user")
    void show_otherProfile_signedIn_shouldBeNotFound() throws Exception {
        mockMvc.perform(get("/dev/ui").with(oauth2Login()))
                .andExpect(status().isNotFound());
    }
}
