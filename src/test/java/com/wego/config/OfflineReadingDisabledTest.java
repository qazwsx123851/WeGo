package com.wego.config;

import com.wego.controller.web.OfflineReading;
import com.wego.entity.User;
import com.wego.repository.UserRepository;
import com.wego.security.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reading without a connection, turned off (wego.features.offline=false): the app is as
 * it was without the feature, and devices that have the worker are told to drop it.
 *
 * @contract
 *   - tests: OfflineReading, ServiceWorkerController and the layout with the feature off
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "wego.features.offline=false")
@DisplayName("Reading without a connection, turned off")
class OfflineReadingDisabledTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository users;

    @Test
    @DisplayName("pages are not marked as keepable, register no worker, and say the feature is off")
    void pages() throws Exception {
        User owner = users.save(User.builder()
                .email("off-" + UUID.randomUUID() + "@example.com").nickname("小明")
                .provider("google").providerId("off-" + UUID.randomUUID())
                .build());

        mockMvc.perform(get("/trips").with(oauth2Login().oauth2User(new UserPrincipal(owner))))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andExpect(content().string(not(containsString("name=\"wego-offline\""))))
                .andExpect(content().string(containsString("<meta name=\"wego-features\" content=\"assistant-streaming live-updates\">")));
    }

    @Test
    @DisplayName("/sw.js is the worker that throws everything away and removes itself")
    void worker() throws Exception {
        String script = mockMvc.perform(get("/sw.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/javascript;charset=UTF-8"))
                .andReturn().getResponse().getContentAsString();

        assertThat(script).contains("unregister").contains("wego-");
        assertThat(script).as("it answers no request: no fetch listener").doesNotContain("\"fetch\"").doesNotContain("'fetch'");
    }

    @Test
    @DisplayName("/offline does not exist")
    void fallback() throws Exception {
        mockMvc.perform(get("/offline")).andExpect(status().isNotFound());
    }
}
