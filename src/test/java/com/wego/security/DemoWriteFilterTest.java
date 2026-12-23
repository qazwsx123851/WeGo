package com.wego.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("DemoWriteFilter")
class DemoWriteFilterTest {

    private final DemoWriteFilter filter = new DemoWriteFilter();

    private MockHttpServletResponse send(MockHttpServletRequest request, MockFilterChain chain) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    @ParameterizedTest(name = "{0} {1} goes on")
    @CsvSource({
            "GET, /demo/trip/todos",
            "HEAD, /demo/trip",
            "OPTIONS, /demo/trip",
            "POST, /trips/1/todos",
            "POST, /api/demo/chat",
            "POST, /demonstration",
            "DELETE, /api/trips/1",
    })
    @DisplayName("reads, and everything outside /demo/, pass through")
    void passesThrough(String method, String path) throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = send(new MockHttpServletRequest(method, path), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest(name = "{0} {1} stops")
    @CsvSource({
            "POST, /demo/trip/todos",
            "POST, /demo/trip/todos/1/status",
            "PUT, /demo/trip",
            "PATCH, /demo/trip/expenses/1",
            "DELETE, /demo/trip/activities/1",
            "POST, /demo",
    })
    @DisplayName("a write under /demo/ never goes on: the visitor is sent to sign in")
    void stopsWrites(String method, String path) throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = send(new MockHttpServletRequest(method, path), chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getRedirectedUrl()).isEqualTo(DemoWriteFilter.LOGIN_URL);
    }

    @Test
    @DisplayName("to htmx: 200, nothing to swap, and the event that shows the sign-in prompt")
    void answersHtmxWithThePromptEvent() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/demo/trip/todos");
        request.addHeader("HX-Request", "true");

        MockHttpServletResponse response = send(request, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("HX-Trigger")).isEqualTo(DemoWriteFilter.PROMPT_EVENT);
        assertThat(response.getHeader("HX-Reswap")).isEqualTo("none");
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("the context path is not part of the address that is checked")
    void respectsTheContextPath() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/app/demo/trip/todos");
        request.setContextPath("/app");

        MockHttpServletResponse response = send(request, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getRedirectedUrl()).isEqualTo("/app" + DemoWriteFilter.LOGIN_URL);
    }
}
