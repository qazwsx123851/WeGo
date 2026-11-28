package com.wego.config;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The features that can be turned off, from the setting to what a page tells the script.
 *
 * @contract
 *   - tests: FeatureFlags, the `wego.features` block of application.yml and the list in
 *            fragments/head.html
 */
@DisplayName("Feature flags")
class FeatureFlagsTest {

    @Nested
    @DisplayName("the list a page gives the script")
    class Names {

        @Test
        @DisplayName("names every feature that is on, in alphabetical order")
        void all() {
            assertThat(new FeatureFlags(true, true, true).getEnabledNames())
                    .isEqualTo("assistant-streaming live-updates offline");
        }

        @Test
        @DisplayName("leaves out a feature that is off")
        void some() {
            assertThat(new FeatureFlags(false, true, false).getEnabledNames()).isEqualTo("offline");
            assertThat(new FeatureFlags(true, false, true).getEnabledNames())
                    .isEqualTo("assistant-streaming live-updates");
        }

        @Test
        @DisplayName("is empty when everything is off")
        void none() {
            assertThat(new FeatureFlags(false, false, false).getEnabledNames()).isEmpty();
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @DisplayName("with no setting")
    class Defaults {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private FeatureFlags flags;

        @Test
        @DisplayName("every feature is on")
        void allOn() {
            assertThat(flags.isLiveUpdates()).isTrue();
            assertThat(flags.isOffline()).isTrue();
            assertThat(flags.isAssistantStreaming()).isTrue();
        }

        @Test
        @DisplayName("a page lists them for the script")
        void pageListsThem() throws Exception {
            mockMvc.perform(get("/login"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(
                            "<meta name=\"wego-features\" content=\"assistant-streaming live-updates offline\">")));
        }

        @Test
        @DisplayName("an error page lists them too")
        void errorPage() throws Exception {
            // The page the container shows for an error (MockMvc does not forward to it)
            mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404))
                    .andExpect(content().string(containsString("data-testid=\"error-page\"")))
                    .andExpect(content().string(containsString(
                            "<meta name=\"wego-features\" content=\"assistant-streaming live-updates offline\">")));
        }
    }

    @Nested
    @SpringBootTest(properties = {"WEGO_FEATURE_OFFLINE=false", "WEGO_FEATURE_LIVE_UPDATES=false"})
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @DisplayName("with two environment variables set to false")
    class TurnedOff {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private FeatureFlags flags;

        @Test
        @DisplayName("those two are off, the third stays on")
        void twoOff() {
            assertThat(flags.isLiveUpdates()).isFalse();
            assertThat(flags.isOffline()).isFalse();
            assertThat(flags.isAssistantStreaming()).isTrue();
        }

        @Test
        @DisplayName("a page lists only the one that is on")
        void pageListsOne() throws Exception {
            mockMvc.perform(get("/login"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(
                            "<meta name=\"wego-features\" content=\"assistant-streaming\">")));
        }
    }
}
