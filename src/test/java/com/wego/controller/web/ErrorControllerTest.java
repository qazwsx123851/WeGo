package com.wego.controller.web;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for ErrorController: which page it puts in the model, and that nothing from
 * the failure itself gets there.
 */
class ErrorControllerTest {

    private ErrorController errorController;
    private Model model;

    @BeforeEach
    void setUp() {
        errorController = new ErrorController();
        model = new ConcurrentModel();
    }

    private ErrorPage handle(MockHttpServletRequest request) {
        assertThat(errorController.handleError(request, model)).isEqualTo("error/error");
        return (ErrorPage) model.getAttribute("errorPage");
    }

    @Test
    @DisplayName("the page is the one for the request's error status")
    void handleError_status_shouldGiveThatPage() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
        request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/trips/nowhere");

        assertThat(handle(request)).isEqualTo(ErrorPage.of(404, "GET", "/trips/nowhere"));
    }

    @Test
    @DisplayName("without a status it is a failure on our side")
    void handleError_noStatus_shouldDefaultTo500() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
        request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/trips");

        ErrorPage page = handle(request);

        assertThat(page.status()).isEqualTo(500);
        assertThat(page.retryHref()).isEqualTo("/trips");
    }

    @Test
    @DisplayName("a status that is not a number is a failure on our side")
    void handleError_statusNotANumber_shouldDefaultTo500() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, "oops");

        assertThat(handle(request).status()).isEqualTo(500);
    }

    @Test
    @DisplayName("a failed POST is not offered again")
    void handleError_post_shouldNotOfferRetry() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/error");
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 500);
        request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/trips/1/todos");

        assertThat(handle(request).retryHref()).isNull();
    }

    @Test
    @DisplayName("the exception and its message stay out of the model")
    void handleError_exception_shouldNotReachTheModel() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
        request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 500);
        request.setAttribute(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("jdbc:postgresql://secret"));
        request.setAttribute(RequestDispatcher.ERROR_MESSAGE, "jdbc:postgresql://secret");

        ErrorPage page = handle(request);

        assertThat(model.asMap()).containsOnlyKeys("errorPage");
        assertThat(page.title() + page.text()).doesNotContain("jdbc");
    }
}
