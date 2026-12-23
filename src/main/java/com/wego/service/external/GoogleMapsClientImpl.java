package com.wego.service.external;

import com.wego.config.GoogleMapsProperties;
import com.wego.dto.response.DirectionResult;
import com.wego.dto.response.PlaceDetails;
import com.wego.dto.response.PlaceSearchResult;
import com.wego.entity.TransportMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;

/**
 * GoogleMapsClient that asks Google: the way between two points ({@link GoogleRoutes})
 * and places ({@link GooglePlaces}), over what the two have in common
 * ({@link GoogleMapsCalls}: the key, the connection, one circuit breaker).
 *
 * @contract
 *   - pre: GoogleMapsProperties must be configured with valid apiKey
 *   - throws: GoogleMapsException on API errors or invalid responses
 *
 * @see GoogleMapsClient
 */
@Component
@ConditionalOnProperty(
        name = "wego.external-api.google-maps.enabled",
        havingValue = "true"
)
public class GoogleMapsClientImpl implements GoogleMapsClient {

    private final GoogleRoutes routes;
    private final GooglePlaces places;

    /**
     * @contract
     *   - pre: properties != null
     *   - post: Client is ready to make API calls with configured timeouts
     *
     * @param properties Google Maps configuration properties
     * @param restTemplate RestTemplate for HTTP calls (shared, connection-pooled)
     */
    @Autowired
    public GoogleMapsClientImpl(GoogleMapsProperties properties,
                                @Qualifier("externalApiRestTemplate") RestTemplate restTemplate) {
        if (properties == null) {
            throw new IllegalArgumentException("GoogleMapsProperties cannot be null");
        }
        GoogleMapsCalls calls = new GoogleMapsCalls(properties, restTemplate);
        this.routes = new GoogleRoutes(calls);
        this.places = new GooglePlaces(calls);
    }

    @Override
    public DirectionResult getDirections(String origin, String destination, TransportMode mode) {
        return routes.getDirections(origin, destination, mode);
    }

    @Override
    public DirectionResult getDirections(double originLat, double originLng, double destLat, double destLng,
                                         TransportMode mode) {
        return routes.getDirections(originLat, originLng, destLat, destLng, mode);
    }

    @Override
    public List<PlaceSearchResult> searchPlaces(String query, double lat, double lng, int radiusMeters) {
        return places.searchPlaces(query, lat, lng, radiusMeters);
    }

    @Override
    public PlaceDetails getPlaceDetails(String placeId) {
        return places.getPlaceDetails(placeId);
    }
}
