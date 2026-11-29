package com.wego.config;

import jakarta.servlet.ServletContext;
import jakarta.servlet.SessionTrackingMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The session settings, read back from the running server rather than from
 * the configuration file: they used to sit under spring.session.*, which
 * nothing reads without Spring Session, so the server ran on its defaults.
 *
 * @contract
 *   - a visitor's session lasts 30 minutes; a signed-in one 7 days
 *   - the session cookie is HttpOnly and SameSite=Lax (Secure is production's, over https)
 *   - the session id is never put in an address
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("Session settings on the running server")
class SessionSettingsTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ServletContext servletContext;

    @Value("${wego.session.signed-in-timeout}")
    private Duration signedInTimeout;

    @Test
    @DisplayName("a visitor's session lasts 30 minutes, a signed-in one 7 days")
    void timeouts() {
        assertThat(servletContext.getSessionTimeout()).isEqualTo(30);
        assertThat(signedInTimeout).isEqualTo(Duration.ofDays(7));
    }

    @Test
    @DisplayName("the session id is carried by the cookie only, never in an address")
    void cookieOnly() {
        assertThat(servletContext.getEffectiveSessionTrackingModes())
                .containsExactly(SessionTrackingMode.COOKIE);
    }

    @Test
    @DisplayName("the session cookie is HttpOnly and SameSite=Lax")
    void cookieAttributes() throws Exception {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        HttpResponse<Void> response = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/trips")).GET().build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(302);
        List<String> cookies = response.headers().allValues("Set-Cookie");
        String session = cookies.stream().filter(c -> c.startsWith("JSESSIONID=")).findFirst().orElse("");
        assertThat(session).as("Set-Cookie: %s", cookies)
                .contains("HttpOnly")
                .contains("SameSite=Lax")
                .doesNotContain("Secure");
    }

    @Test
    @DisplayName("the 404 page a visitor gets has no session id in its links")
    void notFoundPage_hasPlainLinks() throws Exception {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/no-such-page-here")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("data-testid=\"error-home\"").doesNotContain("jsessionid");
    }
}
