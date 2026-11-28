package com.wego.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * The Content-Security-Policy every response carries, with the real SecurityConfig.
 * The policy may only get stricter: a test here fails when a source is added.
 * The other security headers are asserted by value too, so that a framework upgrade
 * cannot change them unnoticed.
 *
 * @contract
 *   - tests: SecurityConfig#CONTENT_SECURITY_POLICY and that it is sent
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Content-Security-Policy")
class ContentSecurityPolicyTest {

    private static final String HEADER = "Content-Security-Policy";

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/", "/login", "/demo/trip", "/no-such-page-here", "/api/health", "/trips"})
    @DisplayName("is on every response: pages, the sample trip, errors, the API, redirects")
    void everyResponseCarriesThePolicy(String path) throws Exception {
        String policy = mockMvc.perform(get(path)).andReturn().getResponse().getHeader(HEADER);

        assertThat(policy).isEqualTo(SecurityConfig.CONTENT_SECURITY_POLICY);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/", "/api/health", "/trips"})
    @DisplayName("the other security headers are on every response, with these exact values")
    void theOtherSecurityHeaders(String path) throws Exception {
        MockHttpServletResponse response = mockMvc.perform(get(path).secure(true)).andReturn().getResponse();

        assertThat(response.getHeader("X-Frame-Options")).isEqualTo("SAMEORIGIN");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("strict-origin-when-cross-origin");
        assertThat(response.getHeader("Permissions-Policy")).isEqualTo("geolocation=(self), camera=(), microphone=()");
        // Only sent over https
        assertThat(response.getHeader("Strict-Transport-Security")).isEqualTo("max-age=31536000 ; includeSubDomains");
    }

    @Test
    @DisplayName("scripts come from this origin only: no inline script, no eval, no CDN")
    void scriptsAreThisOriginOnly() {
        assertThat(directives().get("script-src")).containsExactly("'self'");
        assertThat(directives()).doesNotContainKeys("script-src-elem", "script-src-attr");
    }

    @Test
    @DisplayName("styles: the built stylesheet and Google Fonts; inline only as an attribute")
    void stylesAreTheStylesheetAndFonts() {
        assertThat(directives().get("style-src")).containsExactly("'self'", "https://fonts.googleapis.com");
        assertThat(directives().get("style-src-attr")).containsExactly("'unsafe-inline'");
        assertThat(directives().get("font-src")).containsExactly("'self'", "https://fonts.gstatic.com");
    }

    @Test
    @DisplayName("requests made in script, frames, workers, plugins, <base> and forms stay here")
    void theRestStaysOnThisOrigin() {
        Map<String, List<String>> directives = directives();

        assertThat(directives.get("default-src")).containsExactly("'self'");
        assertThat(directives.get("connect-src")).containsExactly("'self'");
        assertThat(directives.get("frame-src")).containsExactly("'self'", "https://*.supabase.co");
        assertThat(directives.get("worker-src")).containsExactly("'self'");
        assertThat(directives.get("object-src")).containsExactly("'none'");
        assertThat(directives.get("base-uri")).containsExactly("'self'");
        assertThat(directives.get("form-action")).containsExactly("'self'");
        assertThat(directives.get("frame-ancestors")).containsExactly("'self'");
    }

    @Test
    @DisplayName("nothing is allowed that this list does not name")
    void noOtherSources() {
        Map<String, List<String>> directives = directives();

        assertThat(directives.keySet()).containsExactlyInAnyOrder(
                "default-src", "script-src", "style-src", "style-src-attr", "font-src", "img-src",
                "connect-src", "frame-src", "worker-src", "object-src", "base-uri", "form-action",
                "frame-ancestors");
        // Images are the one place any https origin is allowed (covers, avatars, map tiles)
        assertThat(directives.get("img-src")).containsExactly("'self'", "https:", "data:", "blob:");
        assertThat(SecurityConfig.CONTENT_SECURITY_POLICY)
                .doesNotContain("unsafe-eval")
                .doesNotContain("cdn.jsdelivr.net")
                .doesNotContain("unpkg.com")
                .doesNotContain("google.com")
                .doesNotContain("*;")
                .doesNotContain("http:");
        assertThat(directives.entrySet())
                .filteredOn(entry -> entry.getValue().contains("'unsafe-inline'"))
                .extracting(Map.Entry::getKey)
                .containsExactly("style-src-attr");
    }

    private static Map<String, List<String>> directives() {
        Map<String, List<String>> directives = new LinkedHashMap<>();
        for (String directive : SecurityConfig.CONTENT_SECURITY_POLICY.split(";")) {
            String[] parts = directive.trim().split("\\s+");
            directives.put(parts[0], Arrays.asList(parts).subList(1, parts.length));
        }
        return directives;
    }
}
