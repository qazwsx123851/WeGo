package com.wego.service;

import com.wego.config.CacheNames;
import com.wego.dto.response.DirectionResult;
import com.wego.dto.response.PlaceDetails;
import com.wego.dto.response.PlaceSearchResult;
import com.wego.entity.TransportMode;
import com.wego.service.external.GoogleMapsClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * What the pages ask the map about while a person types or picks: places near a point, one
 * place's details, the way between two points. An answer is kept for a few minutes, so the
 * same question is not sent (and paid for) twice.
 *
 * @contract
 *   - pre: what is asked has been checked by the caller (the query's characters, the
 *          coordinates' ranges)
 *   - post: an answer comes from the cache when the same question was answered within the
 *           cache's time, else from the map service and is then kept
 *   - post: a failure of the map service is not kept: it is thrown on
 *           (GoogleMapsException) and the next question asks again
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MapLookupService {

    private final GoogleMapsClient googleMapsClient;
    private final CacheManager cacheManager;

    /**
     * @contract
     *   - post: two searches are the same question when the query and radius are equal and
     *           the point is the same to four decimal places (about 11 m)
     */
    public List<PlaceSearchResult> searchPlaces(String query, double lat, double lng, int radius) {
        String key = String.format(Locale.ROOT, "search:%s:%.4f:%.4f:%d", query, lat, lng, radius);
        return kept(CacheNames.PLACES, key, () -> googleMapsClient.searchPlaces(query, lat, lng, radius));
    }

    public PlaceDetails placeDetails(String placeId) {
        return kept(CacheNames.PLACES, "details:" + placeId, () -> googleMapsClient.getPlaceDetails(placeId));
    }

    /**
     * @contract
     *   - post: two questions are the same when the mode is equal and both points are the
     *           same to four decimal places
     */
    public DirectionResult directions(double originLat, double originLng, double destLat, double destLng,
                                      TransportMode mode) {
        String key = String.format(Locale.ROOT, "%.4f:%.4f:%.4f:%.4f:%s", originLat, originLng, destLat, destLng, mode);
        return kept(CacheNames.DIRECTIONS, key,
                () -> googleMapsClient.getDirections(originLat, originLng, destLat, destLng, mode));
    }

    /** The kept answer to the question, or the answer just asked for, which is then kept. */
    @SuppressWarnings("unchecked")
    private <T> T kept(String cacheName, String key, Supplier<T> ask) {
        Cache cache = cacheManager.getCache(cacheName);
        if (cache == null) {
            return ask.get();
        }
        Cache.ValueWrapper found = cache.get(key);
        if (found != null) {
            log.debug("Kept answer used for {} {}", cacheName, key);
            return (T) found.get();
        }
        T answer = ask.get();
        cache.put(key, answer);
        return answer;
    }
}
