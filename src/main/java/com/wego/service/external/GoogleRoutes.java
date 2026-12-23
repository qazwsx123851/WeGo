package com.wego.service.external;

import com.wego.config.GoogleMapsProperties;
import com.wego.dto.response.DirectionResult;
import com.wego.entity.TransportMode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;

/**
 * The way between two points, asked of Google: the Routes API (computeRouteMatrix) for
 * coordinates, the older Distance Matrix API for addresses and when the Routes API is
 * switched off.
 *
 * @contract
 *   - post: with the Routes API, a TRANSIT question with no route is asked again as
 *           DRIVING when configured (the answer is marked fromFallback)
 *   - throws: GoogleMapsException on API errors, and when there is no route
 *
 * @see <a href="https://developers.google.com/maps/documentation/routes">Routes API</a>
 */
@Slf4j
final class GoogleRoutes {

    private static final String DISTANCE_MATRIX_URL =
            "https://maps.googleapis.com/maps/api/distancematrix/json";

    private static final String ROUTES_API_URL =
            "https://routes.googleapis.com/distanceMatrix/v2:computeRouteMatrix";

    private final GoogleMapsCalls calls;
    private final GoogleMapsProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    GoogleRoutes(GoogleMapsCalls calls) {
        this.calls = calls;
        this.properties = calls.properties;
        this.restTemplate = calls.restTemplate;
        this.objectMapper = calls.objectMapper;
    }

    /**
     * Note: Routes API is only used for coordinate-based queries.
     * Address-based queries still use Distance Matrix API as Routes API
     * has limited support for place names.
     */
    DirectionResult getDirections(String origin, String destination, TransportMode mode) {
        GoogleMapsCalls.requireText(origin, "Origin");
        GoogleMapsCalls.requireText(destination, "Destination");
        calls.requireOpen();

        log.debug("Getting directions from '{}' to '{}' via {}", origin, destination, mode);

        // Address-based queries use legacy Distance Matrix API
        // (Routes API works better with coordinates)
        String baseUrl = buildDistanceMatrixUrlBase(
                encodeUrl(origin),
                encodeUrl(destination),
                mode
        );

        return executeDirectionsRequest(baseUrl, mode);
    }

    /**
     * When useRoutesApi is enabled, uses Routes API with fallback chain:
     * 1. Try Routes API with requested mode
     * 2. If TRANSIT fails, fallback to DRIVING (if configured)
     * 3. If all fail, throw GoogleMapsException
     */
    DirectionResult getDirections(
            double originLat, double originLng,
            double destLat, double destLng,
            TransportMode mode
    ) {
        calls.requireOpen();
        log.debug("Getting directions from ({}, {}) to ({}, {}) via {}",
                originLat, originLng, destLat, destLng, mode);

        // Use Routes API if enabled
        if (properties.isUseRoutesApi()) {
            return getDirectionsViaRoutesApi(originLat, originLng, destLat, destLng, mode);
        }

        // Legacy: Use Distance Matrix API
        String origin = originLat + "," + originLng;
        String destination = destLat + "," + destLng;
        String baseUrl = buildDistanceMatrixUrlBase(origin, destination, mode);
        return executeDirectionsRequest(baseUrl, mode);
    }

    /**
     * Gets directions using the new Routes API (computeRouteMatrix).
     *
     * Implements fallback chain: TRANSIT → DRIVING when configured.
     *
     * @contract
     *   - pre: valid coordinates
     *   - post: Returns DirectionResult with apiSource = ROUTES_API
     *   - throws: GoogleMapsException if no route found after fallbacks
     */
    private DirectionResult getDirectionsViaRoutesApi(
            double originLat, double originLng,
            double destLat, double destLng,
            TransportMode mode
    ) {
        log.debug("[Routes API] Getting directions from ({}, {}) to ({}, {}) via {}",
                originLat, originLng, destLat, destLng, mode);

        try {
            DirectionResult result = executeRoutesApiRequest(originLat, originLng, destLat, destLng, mode);
            log.info("[Routes API] Success: {} ({}) via {}",
                    result.getDistanceText(), result.getDurationText(), mode);
            return result;

        } catch (GoogleMapsException e) {
            // Check if we should fallback to DRIVING for TRANSIT failures
            if (mode == TransportMode.TRANSIT &&
                    properties.getRoutesApi().isFallbackToDriving() &&
                    e.isNoRoute()) {

                log.warn("[Routes API] TRANSIT failed ({}), falling back to DRIVING", e.getMessage());
                try {
                    DirectionResult fallbackResult = executeRoutesApiRequest(
                            originLat, originLng, destLat, destLng, TransportMode.DRIVING);
                    fallbackResult.setFromFallback(true);
                    log.info("[Routes API] DRIVING fallback success: {} ({})",
                            fallbackResult.getDistanceText(), fallbackResult.getDurationText());
                    return fallbackResult;
                } catch (GoogleMapsException fallbackEx) {
                    log.error("[Routes API] DRIVING fallback also failed: {}", fallbackEx.getMessage());
                    throw e; // Throw original exception
                }
            }
            throw e;
        }
    }

    /**
     * Executes a request to the Routes API computeRouteMatrix endpoint.
     *
     * @contract
     *   - pre: valid coordinates and mode
     *   - post: Returns DirectionResult
     *   - throws: GoogleMapsException on API error or no route
     */
    private DirectionResult executeRoutesApiRequest(
            double originLat, double originLng,
            double destLat, double destLng,
            TransportMode mode
    ) {
        return calls.asked("get directions", () -> {
            // Build request body
            ObjectNode requestBody = objectMapper.createObjectNode();

            // Origins array
            ArrayNode origins = objectMapper.createArrayNode();
            ObjectNode originWaypoint = objectMapper.createObjectNode();
            ObjectNode originLocation = objectMapper.createObjectNode();
            ObjectNode originLatLng = objectMapper.createObjectNode();
            originLatLng.put("latitude", originLat);
            originLatLng.put("longitude", originLng);
            originLocation.set("latLng", originLatLng);
            originWaypoint.set("waypoint", objectMapper.createObjectNode().set("location", originLocation));
            origins.add(originWaypoint);
            requestBody.set("origins", origins);

            // Destinations array
            ArrayNode destinations = objectMapper.createArrayNode();
            ObjectNode destWaypoint = objectMapper.createObjectNode();
            ObjectNode destLocation = objectMapper.createObjectNode();
            ObjectNode destLatLng = objectMapper.createObjectNode();
            destLatLng.put("latitude", destLat);
            destLatLng.put("longitude", destLng);
            destLocation.set("latLng", destLatLng);
            destWaypoint.set("waypoint", objectMapper.createObjectNode().set("location", destLocation));
            destinations.add(destWaypoint);
            requestBody.set("destinations", destinations);

            // Travel mode
            String travelMode = mapTransportModeToRoutesApi(mode);
            requestBody.put("travelMode", travelMode);

            // Add departure time for TRANSIT (required for transit routes)
            if (mode == TransportMode.TRANSIT) {
                // Use current time + 10 minutes to ensure we get valid transit schedules
                String departureTime = Instant.now().plusSeconds(600).toString();
                requestBody.put("departureTime", departureTime);

                // Add transit preferences
                ObjectNode transitPreferences = objectMapper.createObjectNode();
                ArrayNode allowedModes = objectMapper.createArrayNode();
                for (String transitMode : properties.getRoutesApi().getDefaultTransitModes()) {
                    allowedModes.add(transitMode);
                }
                transitPreferences.set("allowedTravelModes", allowedModes);
                transitPreferences.put("routingPreference",
                        properties.getRoutesApi().getDefaultRoutingPreference());
                requestBody.set("transitPreferences", transitPreferences);
            }

            // Set routing preference for non-transit
            if (mode != TransportMode.TRANSIT) {
                requestBody.put("routingPreference", "TRAFFIC_AWARE");
            }

            // Create headers
            HttpHeaders headers = calls.headers(
                    "originIndex,destinationIndex,status,condition,distanceMeters,duration");

            HttpEntity<String> entity = new HttpEntity<>(
                    objectMapper.writeValueAsString(requestBody), headers);

            log.debug("[Routes API] Request body: {}", objectMapper.writeValueAsString(requestBody));

            ResponseEntity<String> response = restTemplate.exchange(
                    ROUTES_API_URL, HttpMethod.POST, entity, String.class);

            log.debug("[Routes API] Response: {}", response.getBody());

            // Parse response (array of elements)
            JsonNode root = objectMapper.readTree(response.getBody());

            // Routes API returns an array - get first element
            JsonNode firstElement;
            if (root.isArray() && root.size() > 0) {
                firstElement = root.get(0);
            } else {
                throw GoogleMapsException.noRoute("No route elements returned");
            }

            // Check status
            JsonNode statusNode = firstElement.path("status");
            if (!statusNode.isMissingNode()) {
                String statusCode = statusNode.path("code").asString("");
                if (!statusCode.isEmpty() && !"0".equals(statusCode)) {
                    String message = statusNode.path("message").asString("Unknown error");
                    throw new GoogleMapsException("API_ERROR", message);
                }
            }

            // Check condition
            String condition = firstElement.path("condition").asString("");
            if ("ROUTE_NOT_FOUND".equals(condition)) {
                throw GoogleMapsException.noRoute("No route found between the specified locations");
            }

            // Extract distance and duration
            int distanceMeters = firstElement.path("distanceMeters").asInt(0);
            String durationStr = firstElement.path("duration").asString("0s");

            // Parse duration (format: "123s" for seconds)
            int durationSeconds = parseDurationString(durationStr);

            DirectionResult result = DirectionResult.builder()
                    .originAddress(String.format("%.6f, %.6f", originLat, originLng))
                    .destinationAddress(String.format("%.6f, %.6f", destLat, destLng))
                    .distanceMeters(distanceMeters)
                    .distanceText(formatDistance(distanceMeters))
                    .durationSeconds(durationSeconds)
                    .durationText(formatDuration(durationSeconds))
                    .transportMode(mode)
                    .apiSource(DirectionResult.ApiSource.ROUTES_API)
                    .build();
            return result;
        });
    }

    /** The mode as the Distance Matrix API names it. Only modes that can be calculated get here. */
    private static String distanceMatrixMode(TransportMode mode) {
        return mode.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Maps WeGo TransportMode to Routes API travelMode string.
     */
    private String mapTransportModeToRoutesApi(TransportMode mode) {
        return switch (mode) {
            case WALKING -> "WALK";
            case BICYCLING -> "BICYCLE";
            case DRIVING -> "DRIVE";
            case TRANSIT -> "TRANSIT";
            default -> "DRIVE";
        };
    }

    /**
     * Parses duration string from Routes API (format: "123s").
     */
    private int parseDurationString(String duration) {
        if (duration == null || duration.isEmpty()) {
            return 0;
        }
        // Remove 's' suffix and parse
        String numericPart = duration.replaceAll("[^0-9]", "");
        try {
            return Integer.parseInt(numericPart);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Formats distance in meters to human-readable text.
     */
    private String formatDistance(int meters) {
        if (meters < 1000) {
            return meters + " m";
        }
        return String.format("%.1f km", meters / 1000.0);
    }

    /**
     * Formats duration in seconds to human-readable text.
     */
    private String formatDuration(int seconds) {
        int hours = seconds / 3600;
        int minutes = (seconds % 3600) / 60;
        if (hours > 0) {
            return String.format("%d 小時 %d 分", hours, minutes);
        }
        return String.format("%d 分鐘", minutes);
    }

    /**
     * Builds the Distance Matrix API URL (without API key for safety).
     */
    private String buildDistanceMatrixUrlBase(String origin, String destination, TransportMode mode) {
        return String.format(
                "%s?origins=%s&destinations=%s&mode=%s",
                DISTANCE_MATRIX_URL,
                origin,
                destination,
                distanceMatrixMode(mode)
        );
    }

    /**
     * Appends API key to URL. Should only be used immediately before making request.
     */
    private String appendApiKey(String baseUrl) {
        return baseUrl + "&key=" + properties.getApiKey();
    }

    /**
     * Executes a directions request and parses the response.
     * @param baseUrl URL without API key (safe to log)
     */
    private DirectionResult executeDirectionsRequest(String baseUrl, TransportMode mode) {
        return calls.asked("get directions", () -> {
            String url = appendApiKey(baseUrl);
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            JsonNode root = objectMapper.readTree(response.getBody());

            String status = root.path("status").asString("");
            validateApiStatus(status, root);

            JsonNode rowsNode = root.path("rows");
            if (rowsNode.isEmpty()) {
                throw GoogleMapsException.noResults("directions");
            }

            JsonNode elementNode = rowsNode.get(0).path("elements").get(0);
            String elementStatus = elementNode.path("status").asString("");

            if ("ZERO_RESULTS".equals(elementStatus) || "NOT_FOUND".equals(elementStatus)) {
                throw GoogleMapsException.noRoute("No route found between the specified locations");
            }

            if (!"OK".equals(elementStatus)) {
                throw GoogleMapsException.apiError("Element status: " + elementStatus);
            }

            int distanceMeters = elementNode.path("distance").path("value").asInt(0);
            String distanceText = elementNode.path("distance").path("text").asString("");
            int durationSeconds = elementNode.path("duration").path("value").asInt(0);
            String durationText = elementNode.path("duration").path("text").asString("");

            String originAddress = root.path("origin_addresses").get(0).asString("");
            String destinationAddress = root.path("destination_addresses").get(0).asString("");

            log.info("Calculated route: {} ({}) via {}", distanceText, durationText, mode);

            DirectionResult result = DirectionResult.builder()
                    .originAddress(originAddress)
                    .destinationAddress(destinationAddress)
                    .distanceMeters(distanceMeters)
                    .distanceText(distanceText)
                    .durationSeconds(durationSeconds)
                    .durationText(durationText)
                    .transportMode(mode)
                    .apiSource(DirectionResult.ApiSource.DISTANCE_MATRIX)
                    .build();
            return result;
        });
    }

    /**
     * Validates the API response status.
     */
    private void validateApiStatus(String status, JsonNode root) {
        switch (status) {
            case "OK":
                return;
            case "ZERO_RESULTS":
                return; // Valid response, just no results
            case "REQUEST_DENIED":
                String errorMessage = root.path("error_message").asString("API key is invalid");
                log.error("Google Maps API request denied: {}", errorMessage);
                throw GoogleMapsException.invalidApiKey();
            case "OVER_QUERY_LIMIT":
                log.warn("Google Maps API rate limit exceeded");
                throw GoogleMapsException.rateLimitExceeded();
            case "INVALID_REQUEST":
                String invalidMsg = root.path("error_message").asString("Invalid request parameters");
                throw GoogleMapsException.apiError(invalidMsg);
            default:
                throw GoogleMapsException.apiError("Unknown status: " + status);
        }
    }

    /**
     * URL-encodes a string.
     */
    private String encodeUrl(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.toString());
        } catch (UnsupportedEncodingException e) {
            // Should never happen with UTF-8
            return value;
        }
    }
}
