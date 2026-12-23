package com.wego.controller.api;

import com.wego.dto.ApiResponse;
import com.wego.service.external.ExchangeRateException;
import com.wego.service.external.GoogleMapsException;
import com.wego.service.external.StorageException;
import com.wego.service.external.WeatherException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.UnauthorizedException;
import com.wego.exception.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ApiExceptionHandler.
 */
class ApiExceptionHandlerTest {

    private ApiExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new ApiExceptionHandler();
    }

    @Test
    @DisplayName("Should handle ResourceNotFoundException with 404")
    void handleResourceNotFound_shouldReturn404() {
        ResourceNotFoundException ex = new ResourceNotFoundException("User", "123");

        ResponseEntity<ApiResponse<Void>> response = handler.handleResourceNotFound(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getErrorCode()).isEqualTo("USER_NOT_FOUND");
    }

    @Test
    @DisplayName("Should handle UnauthorizedException with 401")
    void handleUnauthorized_shouldReturn401() {
        UnauthorizedException ex = new UnauthorizedException("Not logged in");

        ResponseEntity<ApiResponse<Void>> response = handler.handleUnauthorized(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getErrorCode()).isEqualTo("AUTH_REQUIRED");
        assertThat(response.getBody().getMessage()).isEqualTo("Not logged in");
    }

    @Test
    @DisplayName("Should handle ForbiddenException with 403")
    void handleForbidden_shouldReturn403() {
        ForbiddenException ex = new ForbiddenException("Cannot delete trip");

        ResponseEntity<ApiResponse<Void>> response = handler.handleForbidden(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getErrorCode()).isEqualTo("ACCESS_DENIED");
    }

    @Test
    @DisplayName("Should handle BusinessException with 400")
    void handleBusinessException_shouldReturn400() {
        BusinessException ex = new BusinessException("INVALID_DATA", "Invalid input");

        ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getErrorCode()).isEqualTo("INVALID_DATA");
    }

    @Test
    @DisplayName("Should handle MethodArgumentNotValidException with 400")
    void handleValidationErrors_shouldReturn400WithDetails() {
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        FieldError fieldError1 = new FieldError("object", "email", "must not be blank");
        FieldError fieldError2 = new FieldError("object", "name", "must not be null");

        when(ex.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError1, fieldError2));

        ResponseEntity<ApiResponse<Void>> response = handler.handleValidationErrors(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getErrorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().getMessage()).contains("must not be blank");
    }

    @Test
    @DisplayName("Should handle ConstraintViolationException with 400")
    @SuppressWarnings("unchecked")
    void handleConstraintViolation_shouldReturn400WithDetails() {
        ConstraintViolation<?> violation = mock(ConstraintViolation.class);
        Path path = mock(Path.class);

        when(path.toString()).thenReturn("email");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("must be a valid email");

        Set<ConstraintViolation<?>> violations = new HashSet<>();
        violations.add(violation);

        ConstraintViolationException ex = new ConstraintViolationException(violations);

        ResponseEntity<ApiResponse<Void>> response = handler.handleConstraintViolation(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getErrorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().getMessage()).contains("email");
    }

    @Test
    @DisplayName("Should handle generic Exception with 500")
    void handleGenericException_shouldReturn500() {
        Exception ex = new RuntimeException("Unexpected error");

        ResponseEntity<ApiResponse<Void>> response = handler.handleGenericException(ex, new MockHttpServletResponse());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getErrorCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.getBody().getMessage()).isEqualTo("An unexpected error occurred");
    }

    @Test
    @DisplayName("Should write nothing when the response has already started (a stream whose browser went away)")
    void handleGenericException_shouldLeaveAStartedResponseAlone() {
        MockHttpServletResponse started = new MockHttpServletResponse();
        started.setCommitted(true);

        assertThat(handler.handleGenericException(new java.io.IOException("Broken pipe"), started)).isNull();
    }

    @Test
    @DisplayName("Should answer 503 when a stream times out before anything was sent, and nothing after")
    void handleAsyncTimeout() {
        var timeout = new org.springframework.web.context.request.async.AsyncRequestTimeoutException();

        ResponseEntity<ApiResponse<Void>> response = handler.handleAsyncTimeout(timeout, new MockHttpServletResponse());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody().getErrorCode()).isEqualTo("TIMEOUT");

        MockHttpServletResponse started = new MockHttpServletResponse();
        started.setCommitted(true);
        assertThat(handler.handleAsyncTimeout(timeout, started)).isNull();
    }

    @Test
    @DisplayName("Google Maps: \"no such place\" and \"no route\" are 404; a failure to get an answer is 502")
    void handleGoogleMaps() {
        var noPlace = handler.handleExternalService(GoogleMapsException.placeNotFound("ChIJ-unknown"));
        assertThat(noPlace.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noPlace.getBody().getErrorCode()).isEqualTo("PLACE_NOT_FOUND");

        var noRoute = handler.handleExternalService(GoogleMapsException.noRoute("no route"));
        assertThat(noRoute.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noRoute.getBody().getErrorCode()).isEqualTo("NO_ROUTE_FOUND");

        var failed = handler.handleExternalService(GoogleMapsException.apiError("HTTP error at https://maps.example/?key=secret"));
        assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(failed.getBody().getErrorCode()).isEqualTo("API_ERROR");
        assertThat(failed.getBody().getMessage()).as("what upstream said stays in the log").doesNotContain("secret", "http");
    }

    @Test
    @DisplayName("every outside service is answered by its reason: refused 400, busy 429, unavailable 503, failed 502")
    void handleExternalService_byReason() {
        var refused = handler.handleExternalService(ExchangeRateException.invalidCurrency("XXX"));
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(refused.getBody().getErrorCode()).isEqualTo("INVALID_CURRENCY");
        assertThat(refused.getBody().getMessage()).as("about what was asked: sent as it is").contains("XXX");

        assertThat(handler.handleExternalService(ExchangeRateException.rateLimitExceeded()).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(handler.handleExternalService(GoogleMapsException.rateLimitExceeded()).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(handler.handleExternalService(ExchangeRateException.serviceUnavailable()).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(handler.handleExternalService(ExchangeRateException.cacheExpired()).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(handler.handleExternalService(WeatherException.dateOutOfRange()).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(handler.handleExternalService(StorageException.fileNotFound("a.pdf")).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(handler.handleExternalService(StorageException.uploadFailed("bucket down")).getStatusCode())
                .isEqualTo(HttpStatus.BAD_GATEWAY);
    }
}
