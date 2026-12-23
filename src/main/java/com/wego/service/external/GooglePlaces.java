package com.wego.service.external;

import com.wego.dto.response.PlaceDetails;
import com.wego.dto.response.PlaceSearchResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Places, asked of Google's Places API (New): a text search near a point, and one
 * place's details.
 *
 * @contract
 *   - throws: GoogleMapsException on API errors, and when there is no such place
 *
 * @see <a href="https://developers.google.com/maps/documentation/places/web-service/overview">Places API (New)</a>
 */
@Slf4j
final class GooglePlaces {

    /** The price levels Places API (New) names; one it does not name, or "free", is 0. */
    private static final Map<String, Integer> PRICE_LEVELS = Map.of(
            "PRICE_LEVEL_INEXPENSIVE", 1,
            "PRICE_LEVEL_MODERATE", 2,
            "PRICE_LEVEL_EXPENSIVE", 3,
            "PRICE_LEVEL_VERY_EXPENSIVE", 4);

    private static final String PLACES_TEXT_SEARCH_URL =
            "https://places.googleapis.com/v1/places:searchText";
    private static final String PLACE_DETAILS_URL =
            "https://places.googleapis.com/v1/places/";

    private final GoogleMapsCalls calls;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    GooglePlaces(GoogleMapsCalls calls) {
        this.calls = calls;
        this.restTemplate = calls.restTemplate;
        this.objectMapper = calls.objectMapper;
    }

    /**
     * Uses Places API (New) Text Search endpoint.
     * @see <a href="https://developers.google.com/maps/documentation/places/web-service/text-search">Text Search (New)</a>
     */
    List<PlaceSearchResult> searchPlaces(String query, double lat, double lng, int radiusMeters) {
        GoogleMapsCalls.requireText(query, "Query");
        if (radiusMeters <= 0) {
            throw new IllegalArgumentException("Radius must be positive");
        }
        calls.requireOpen();

        log.debug("Searching places for '{}' near ({}, {}) within {}m", query, lat, lng, radiusMeters);

        return calls.asked("search places", () -> {
            // Build request body for Places API (New)
            ObjectNode requestBody = objectMapper.createObjectNode();
            requestBody.put("textQuery", query);
            requestBody.put("pageSize", 20);
            requestBody.put("languageCode", "zh-TW");

            // Add location bias
            ObjectNode locationBias = objectMapper.createObjectNode();
            ObjectNode circle = objectMapper.createObjectNode();
            ObjectNode center = objectMapper.createObjectNode();
            center.put("latitude", lat);
            center.put("longitude", lng);
            circle.set("center", center);
            circle.put("radius", (double) radiusMeters);
            locationBias.set("circle", circle);
            requestBody.set("locationBias", locationBias);

            // Create headers for Places API (New)
            HttpHeaders headers = calls.headers(
                    "places.id,places.displayName,places.formattedAddress," +
                    "places.location,places.rating,places.userRatingCount," +
                    "places.types,places.photos,places.regularOpeningHours");

            HttpEntity<String> entity = new HttpEntity<>(objectMapper.writeValueAsString(requestBody), headers);
            ResponseEntity<String> response = restTemplate.exchange(
                    PLACES_TEXT_SEARCH_URL, HttpMethod.POST, entity, String.class);

            JsonNode root = objectMapper.readTree(response.getBody());

            // Check for error response
            if (root.has("error")) {
                String errorMessage = root.path("error").path("message").asString("Unknown error");
                String errorStatus = root.path("error").path("status").asString("");
                log.error("Places API error: {} - {}", errorStatus, errorMessage);
                throw GoogleMapsException.apiError(errorMessage);
            }

            List<PlaceSearchResult> results = new ArrayList<>();
            JsonNode placesNode = root.path("places");

            if (placesNode.isMissingNode() || placesNode.isEmpty()) {
                log.debug("No places found for query: {}", query);
                return results;
            }

            for (JsonNode placeNode : placesNode) {
                PlaceSearchResult place = parsePlaceSearchResultNew(placeNode);
                results.add(place);
            }

            log.info("Found {} places for query '{}'", results.size(), query);
            return results;
        });
    }

    /**
     * Uses Places API (New) Place Details endpoint.
     * @see <a href="https://developers.google.com/maps/documentation/places/web-service/place-details">Place Details (New)</a>
     */
    PlaceDetails getPlaceDetails(String placeId) {
        GoogleMapsCalls.requireText(placeId, "Place ID");
        calls.requireOpen();

        log.debug("Getting details for place: {}", placeId);

        return calls.asked("get place details", () -> {
            // Create headers for Places API (New)
            HttpHeaders headers = calls.headers(
                    "id,displayName,formattedAddress,nationalPhoneNumber," +
                    "internationalPhoneNumber,websiteUri,googleMapsUri,location," +
                    "rating,userRatingCount,priceLevel,types,photos,reviews," +
                    "regularOpeningHours,utcOffsetMinutes");

            HttpEntity<String> entity = new HttpEntity<>(headers);
            String url = PLACE_DETAILS_URL + placeId;

            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.GET, entity, String.class);

            JsonNode root = objectMapper.readTree(response.getBody());

            // Check for error response
            if (root.has("error")) {
                String errorMessage = root.path("error").path("message").asString("Unknown error");
                String errorStatus = root.path("error").path("status").asString("");
                if ("NOT_FOUND".equals(errorStatus)) {
                    throw GoogleMapsException.placeNotFound(placeId);
                }
                log.error("Places API error: {} - {}", errorStatus, errorMessage);
                throw GoogleMapsException.apiError(errorMessage);
            }

            PlaceDetails details = parsePlaceDetailsNew(root);

            log.info("Retrieved details for place: {}", placeId);
            return details;
        });
    }

    /**
     * Parses a place search result from Places API (New) JSON response.
     */
    private PlaceSearchResult parsePlaceSearchResultNew(JsonNode node) {
        JsonNode locationNode = node.path("location");
        JsonNode photosNode = node.path("photos");
        JsonNode openingHoursNode = node.path("regularOpeningHours");

        List<String> types = new ArrayList<>();
        for (JsonNode typeNode : node.path("types")) {
            types.add(typeNode.asString(""));
        }

        // In Places API (New), photos have a "name" field that serves as photo reference
        String photoReference = null;
        if (photosNode.isArray() && photosNode.size() > 0) {
            // Format: places/{placeId}/photos/{photoReference}
            String photoName = photosNode.get(0).path("name").asString("");
            if (!photoName.isEmpty()) {
                photoReference = photoName;
            }
        }

        Boolean isOpen = null;
        if (!openingHoursNode.isMissingNode()) {
            isOpen = openingHoursNode.path("openNow").asBoolean(false);
        }

        return PlaceSearchResult.builder()
                .placeId(node.path("id").asString(""))
                .name(node.path("displayName").path("text").asString(""))
                .address(node.path("formattedAddress").asString(""))
                .latitude(locationNode.path("latitude").asDouble(0))
                .longitude(locationNode.path("longitude").asDouble(0))
                .rating(node.path("rating").asDouble(0))
                .userRatingsTotal(node.path("userRatingCount").asInt(0))
                .types(types)
                .photoReference(photoReference)
                .isOpen(isOpen)
                .build();
    }

    /**
     * Parses place details from Places API (New) JSON response.
     */
    private PlaceDetails parsePlaceDetailsNew(JsonNode node) {
        JsonNode locationNode = node.path("location");

        // Parse types
        List<String> types = new ArrayList<>();
        for (JsonNode typeNode : node.path("types")) {
            types.add(typeNode.asString(""));
        }

        // Parse photo references (format: places/{placeId}/photos/{photoReference})
        List<String> photoReferences = new ArrayList<>();
        for (JsonNode photoNode : node.path("photos")) {
            String photoName = photoNode.path("name").asString("");
            if (!photoName.isEmpty()) {
                photoReferences.add(photoName);
            }
        }

        // Parse reviews
        List<PlaceDetails.Review> reviews = new ArrayList<>();
        for (JsonNode reviewNode : node.path("reviews")) {
            PlaceDetails.Review review = PlaceDetails.Review.builder()
                    .authorName(reviewNode.path("authorAttribution").path("displayName").asString(""))
                    .rating(reviewNode.path("rating").asInt(0))
                    .text(reviewNode.path("text").path("text").asString(""))
                    .relativeTimeDescription(reviewNode.path("relativePublishTimeDescription").asString(""))
                    .build();
            reviews.add(review);
        }

        // Parse opening hours
        PlaceDetails.OpeningHours openingHours = null;
        JsonNode openingHoursNode = node.path("regularOpeningHours");
        if (!openingHoursNode.isMissingNode()) {
            List<String> weekdayText = new ArrayList<>();
            for (JsonNode dayNode : openingHoursNode.path("weekdayDescriptions")) {
                weekdayText.add(dayNode.asString(""));
            }

            openingHours = PlaceDetails.OpeningHours.builder()
                    .isOpenNow(openingHoursNode.path("openNow").asBoolean(false))
                    .weekdayText(weekdayText)
                    .build();
        }

        int priceLevel = PRICE_LEVELS.getOrDefault(node.path("priceLevel").asString(""), 0);

        return PlaceDetails.builder()
                .placeId(node.path("id").asString(""))
                .name(node.path("displayName").path("text").asString(""))
                .formattedAddress(node.path("formattedAddress").asString(""))
                .formattedPhoneNumber(node.path("nationalPhoneNumber").asString(""))
                .internationalPhoneNumber(node.path("internationalPhoneNumber").asString(""))
                .website(node.path("websiteUri").asString(""))
                .url(node.path("googleMapsUri").asString(""))
                .latitude(locationNode.path("latitude").asDouble(0))
                .longitude(locationNode.path("longitude").asDouble(0))
                .rating(node.path("rating").asDouble(0))
                .userRatingsTotal(node.path("userRatingCount").asInt(0))
                .priceLevel(priceLevel)
                .types(types)
                .photoReferences(photoReferences)
                .reviews(reviews.isEmpty() ? null : reviews)
                .openingHours(openingHours)
                .utcOffset(node.path("utcOffsetMinutes").asInt(0))
                .build();
    }
}
