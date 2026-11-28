package com.wego.exception;

import jakarta.servlet.http.HttpServletResponse;
import com.wego.dto.ApiResponse;
import com.wego.service.external.ExchangeRateException;
import com.wego.service.external.GoogleMapsException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

/**
 * Global exception handler for REST API controllers only.
 *
 * Converts exceptions to standardized ApiResponse format.
 * Only applies to controllers in the api package.
 *
 * @contract
 *   - post: All exceptions return ApiResponse with appropriate HTTP status
 *   - calledBy: Spring exception handling mechanism
 */
@Slf4j
@RestControllerAdvice(basePackages = "com.wego.controller.api")
public class GlobalExceptionHandler {

    /**
     * Handles ResourceNotFoundException.
     *
     * @contract
     *   - post: Returns 404 NOT_FOUND with error details
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleResourceNotFound(ResourceNotFoundException ex) {
        log.warn("Resource not found: {}", ex.getMessage());
        return ResponseEntity
            .status(HttpStatus.NOT_FOUND)
            .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage()));
    }

    /**
     * Handles UnauthorizedException.
     *
     * @contract
     *   - post: Returns 401 UNAUTHORIZED with error details
     */
    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnauthorized(UnauthorizedException ex) {
        log.warn("Unauthorized access: {}", ex.getMessage());
        return ResponseEntity
            .status(HttpStatus.UNAUTHORIZED)
            .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage()));
    }

    /**
     * Handles ForbiddenException.
     *
     * @contract
     *   - post: Returns 403 FORBIDDEN with error details
     */
    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiResponse<Void>> handleForbidden(ForbiddenException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        return ResponseEntity
            .status(HttpStatus.FORBIDDEN)
            .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage()));
    }

    /**
     * Too many requests from this caller.
     *
     * @contract
     *   - post: Returns 429 TOO_MANY_REQUESTS with the message written for the user
     */
    @ExceptionHandler(RateLimitedException.class)
    public ResponseEntity<ApiResponse<Void>> handleRateLimited(RateLimitedException ex) {
        log.warn("Rate limited: {}", ex.getMessage());
        return ResponseEntity
            .status(HttpStatus.TOO_MANY_REQUESTS)
            .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage()));
    }

    /**
     * The assistant did not answer.
     *
     * @contract
     *   - post: Returns 504 GATEWAY_TIMEOUT when the model took too long, 503 SERVICE_UNAVAILABLE otherwise
     *   - post: The body never carries the underlying error
     */
    @ExceptionHandler(AssistantUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> handleAssistantUnavailable(AssistantUnavailableException ex) {
        return ex.isTimedOut()
            ? ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                .body(ApiResponse.error("ASSISTANT_TIMEOUT", "助手等了很久都沒有回覆，等一下再試。"))
            : ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error("ASSISTANT_UNAVAILABLE", "助手現在沒辦法回答，等一下再試。"));
    }

    /**
     * Handles BusinessException.
     *
     * @contract
     *   - post: Returns 400 BAD_REQUEST with error details
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex) {
        log.warn("Business error: {} - {}", ex.getErrorCode(), ex.getMessage());
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse.error(ex.getErrorCode(), ex.getMessage()));
    }

    /**
     * Handles validation errors from @Valid annotations.
     *
     * @contract
     *   - post: Returns 400 BAD_REQUEST with validation error details
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationErrors(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .collect(Collectors.joining(", "));

        log.warn("Validation error: {}", message);
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse.error("VALIDATION_ERROR", message));
    }

    /**
     * Handles constraint violation errors.
     *
     * @contract
     *   - post: Returns 400 BAD_REQUEST with constraint violation details
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations().stream()
            .map(v -> v.getPropertyPath() + ": " + v.getMessage())
            .collect(Collectors.joining(", "));

        log.warn("Constraint violation: {}", message);
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse.error("VALIDATION_ERROR", message));
    }

    /**
     * The body of a request could not be read: it is not JSON, it is empty, or a field has
     * a value of the wrong kind. That is the sender's mistake, not a failure here.
     *
     * @contract
     *   - post: 400 BAD_REQUEST, VALIDATION_ERROR; the message says nothing of the parser
     *   - post: logged as a warning with the reason, without a stack trace
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        log.warn("Unreadable request body: {}", ex.getMostSpecificCause().getClass().getSimpleName());
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse.error("VALIDATION_ERROR", "The request body could not be read"));
    }

    /**
     * Handles missing request parameter errors.
     *
     * @contract
     *   - post: Returns 400 BAD_REQUEST with parameter name
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingParameter(MissingServletRequestParameterException ex) {
        String message = "Required parameter '" + ex.getParameterName() + "' is missing";
        log.warn("Missing parameter: {}", message);
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse.error("VALIDATION_ERROR", message));
    }

    /**
     * Handles method argument type mismatch errors.
     *
     * @contract
     *   - post: Returns 400 BAD_REQUEST with type information
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String message = "Parameter '" + ex.getName() + "' has invalid value: " + ex.getValue();
        log.warn("Type mismatch: {}", message);
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse.error("VALIDATION_ERROR", message));
    }

    /**
     * Handles Google Maps API exceptions.
     *
     * @contract
     *   - PLACE_NOT_FOUND, NO_ROUTE_FOUND -> 404 NOT_FOUND
     *   - Other errors -> 502 BAD_GATEWAY
     */
    @ExceptionHandler(GoogleMapsException.class)
    public ResponseEntity<ApiResponse<Void>> handleGoogleMapsException(GoogleMapsException ex) {
        String errorCode = ex.getErrorCode();
        log.error("Google Maps API error: {} - {}", errorCode, ex.getMessage());

        HttpStatus status;
        if ("PLACE_NOT_FOUND".equals(errorCode) || "NO_ROUTE_FOUND".equals(errorCode)) {
            status = HttpStatus.NOT_FOUND;
        } else {
            status = HttpStatus.BAD_GATEWAY;
        }

        return ResponseEntity
            .status(status)
            .body(ApiResponse.error(errorCode, ex.getMessage()));
    }

    /**
     * Handles Exchange Rate API exceptions.
     *
     * @contract
     *   - INVALID_CURRENCY, UNSUPPORTED_CURRENCY -> 400 BAD_REQUEST
     *   - RATE_LIMIT_EXCEEDED -> 429 TOO_MANY_REQUESTS
     *   - CACHE_EXPIRED, SERVICE_UNAVAILABLE -> 503 SERVICE_UNAVAILABLE
     *   - Other errors -> 502 BAD_GATEWAY
     */
    @ExceptionHandler(ExchangeRateException.class)
    public ResponseEntity<ApiResponse<Void>> handleExchangeRateException(ExchangeRateException ex) {
        String errorCode = ex.getErrorCode();
        log.error("ExchangeRate API error: {} - {}", errorCode, ex.getMessage());

        HttpStatus status = switch (errorCode) {
            case "INVALID_CURRENCY", "UNSUPPORTED_CURRENCY" -> HttpStatus.BAD_REQUEST;
            case "RATE_LIMIT_EXCEEDED" -> HttpStatus.TOO_MANY_REQUESTS;
            case "CACHE_EXPIRED", "SERVICE_UNAVAILABLE" -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.BAD_GATEWAY;
        };

        String clientMessage = switch (errorCode) {
            case "INVALID_CURRENCY", "UNSUPPORTED_CURRENCY" -> ex.getMessage();
            case "RATE_LIMIT_EXCEEDED" -> "Exchange rate service is busy. Please try again later.";
            default -> "Exchange rate service encountered an error. Please try again later.";
        };

        return ResponseEntity
            .status(status)
            .body(ApiResponse.error(errorCode, clientMessage));
    }

    /**
     * Handles static resource not found exceptions.
     * Silently returns 404 for browser-initiated requests (e.g., Chrome DevTools).
     *
     * @contract
     *   - post: Returns 404 NOT_FOUND without logging as error
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Void> handleNoResourceFound(NoResourceFoundException ex) {
        // Silently return 404 for missing static resources (e.g., .well-known/*)
        log.debug("Static resource not found: {}", ex.getResourcePath());
        return ResponseEntity.notFound().build();
    }

    /**
     * A stream (the assistant's answer) ran into its time limit.
     *
     * @contract
     *   - post: nothing is written when the stream has started: it just ends
     *   - post: 503 when nothing was sent yet
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public ResponseEntity<ApiResponse<Void>> handleAsyncTimeout(AsyncRequestTimeoutException ex,
                                                                HttpServletResponse response) {
        if (response.isCommitted()) {
            return null;
        }
        return ResponseEntity
            .status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(ApiResponse.error("TIMEOUT", "等了很久都沒有結果，等一下再試。"));
    }

    /**
     * Handles all other unexpected exceptions.
     *
     * @contract
     *   - post: Returns 500 INTERNAL_SERVER_ERROR with generic message
     *   - post: Logs full stack trace for debugging
     *   - post: when the response has already started (a stream whose browser went away:
     *           the container reports the failed write here), nothing is written and
     *           nothing is logged as an error — an error body cannot be added to a
     *           response that is half sent
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGenericException(Exception ex, HttpServletResponse response) {
        if (response.isCommitted()) {
            log.debug("A response that had started ended early: {}", ex.toString());
            return null;
        }
        log.error("Unexpected error occurred", ex);
        return ResponseEntity
            .status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ApiResponse.error("INTERNAL_ERROR", "An unexpected error occurred"));
    }
}
