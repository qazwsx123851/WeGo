package com.wego.service.external;

/**
 * Exception thrown when Google Maps API operations fail.
 *
 * @contract
 *   - errorCode: Specific error code for categorizing the failure
 *   - message: Human-readable error description
 *   - cause: Optional underlying exception
 *
 * Two of the codes are answers rather than failures: the service was reached and said
 * there is nothing ({@link #NO_ROUTE_FOUND}, {@link #PLACE_NOT_FOUND}). Ask
 * {@link #isNotFound()} instead of comparing the code: the client and the three places
 * that answer a request once spelled these codes differently, and "not found" was
 * reported as a failed gateway.
 */
public class GoogleMapsException extends ExternalServiceException {

    /** No route between the two points for the chosen way of travelling. */
    public static final String NO_ROUTE_FOUND = "NO_ROUTE_FOUND";

    /** No place with this id. */
    public static final String PLACE_NOT_FOUND = "PLACE_NOT_FOUND";

    /**
     * Creates a GoogleMapsException with a message only.
     *
     * @param message The error message
     */
    public GoogleMapsException(String message) {
        super(Reason.FAILED, "GOOGLE_MAPS_ERROR", message, null);
    }

    /**
     * Creates a GoogleMapsException with an error code and message.
     *
     * @param errorCode The specific error code
     * @param message The error message
     */
    public GoogleMapsException(String errorCode, String message) {
        super(reasonOf(errorCode), errorCode, message, null);
    }

    /**
     * Creates a GoogleMapsException with a message and cause.
     *
     * @param message The error message
     * @param cause The underlying exception
     */
    public GoogleMapsException(String message, Throwable cause) {
        super(Reason.FAILED, "GOOGLE_MAPS_ERROR", message, cause);
    }

    /**
     * Creates a GoogleMapsException with an error code, message, and cause.
     *
     * @param errorCode The specific error code
     * @param message The error message
     * @param cause The underlying exception
     */
    public GoogleMapsException(String errorCode, String message, Throwable cause) {
        super(reasonOf(errorCode), errorCode, message, cause);
    }

    /**
     * @contract
     *   - post: true when the service answered that there is no such route or place;
     *           false for every failure to get an answer
     */
    public boolean isNotFound() {
        return isNoRoute() || PLACE_NOT_FOUND.equals(getErrorCode());
    }

    /**
     * @contract
     *   - post: true when the service answered that there is no route
     */
    public boolean isNoRoute() {
        return NO_ROUTE_FOUND.equals(getErrorCode());
    }

    /**
     * The service found no route.
     *
     * @param message What was asked for, for the log
     */
    public static GoogleMapsException noRoute(String message) {
        return new GoogleMapsException(NO_ROUTE_FOUND, message);
    }

    /**
     * The service knows no place with this id.
     */
    public static GoogleMapsException placeNotFound(String placeId) {
        return new GoogleMapsException(PLACE_NOT_FOUND, "Place not found: " + placeId);
    }

    /**
     * Creates a GoogleMapsException for a general API error.
     *
     * @param reason The reason for the API error
     * @return A new GoogleMapsException
     */
    public static GoogleMapsException apiError(String reason) {
        return new GoogleMapsException("API_ERROR", "Google Maps API error: " + reason);
    }

    /**
     * Creates a GoogleMapsException for rate limit exceeded.
     *
     * @return A new GoogleMapsException
     */
    public static GoogleMapsException rateLimitExceeded() {
        return new GoogleMapsException("RATE_LIMIT_EXCEEDED",
                "Google Maps API rate limit exceeded. Please try again later.");
    }

    /**
     * Creates a GoogleMapsException for invalid API key.
     *
     * @return A new GoogleMapsException
     */
    public static GoogleMapsException invalidApiKey() {
        return new GoogleMapsException("INVALID_API_KEY",
                "Invalid or missing Google Maps API key. Please check your configuration.");
    }

    /**
     * Creates a GoogleMapsException for no results found.
     *
     * @param query The search query that returned no results
     * @return A new GoogleMapsException
     */
    public static GoogleMapsException noResults(String query) {
        return new GoogleMapsException("NO_RESULTS",
                "No results found for query: " + query);
    }

    /** Which of this service's codes mean what to the rest of the application. */
    private static Reason reasonOf(String errorCode) {
        return switch (errorCode) {
            case NO_ROUTE_FOUND, PLACE_NOT_FOUND -> Reason.NOT_FOUND;
            case "RATE_LIMIT_EXCEEDED" -> Reason.BUSY;
            default -> Reason.FAILED;
        };
    }
}
