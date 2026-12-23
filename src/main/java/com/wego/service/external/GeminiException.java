package com.wego.service.external;

/**
 * Exception thrown when Gemini API operations fail.
 *
 * @contract
 *   - errorCode: Specific error code for categorizing the failure
 *   - message: Human-readable error description
 *
 * @see GeminiClient
 */
public class GeminiException extends ExternalServiceException {

    public GeminiException(String message) {
        super(Reason.FAILED, "GEMINI_ERROR", message, null);
    }

    public GeminiException(String errorCode, String message) {
        super(reasonOf(errorCode), errorCode, message, null);
    }

    public GeminiException(String errorCode, String message, Throwable cause) {
        super(reasonOf(errorCode), errorCode, message, cause);
    }

    public static GeminiException apiError(String reason) {
        return new GeminiException("API_ERROR", "Gemini API error: " + reason);
    }

    public static GeminiException networkError(Throwable cause) {
        return new GeminiException("NETWORK_ERROR",
                "Failed to connect to Gemini API: " + cause.getMessage(), cause);
    }

    public static GeminiException invalidApiKey() {
        return new GeminiException("INVALID_API_KEY",
                "Invalid or missing Gemini API key. Please check your configuration.");
    }

    public static GeminiException timeout() {
        return new GeminiException("TIMEOUT",
                "Gemini API request timed out. Please try again.");
    }

    public static GeminiException circuitBreakerOpen() {
        return new GeminiException("CIRCUIT_BREAKER_OPEN",
                "AI 服務暫時不可用，請稍後再試");
    }

    /** Which of this service's codes mean what to the rest of the application. */
    private static Reason reasonOf(String errorCode) {
        return switch (errorCode) {
            case "TIMEOUT", "CIRCUIT_BREAKER_OPEN" -> Reason.UNAVAILABLE;
            default -> Reason.FAILED;
        };
    }
}
