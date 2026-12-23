package com.wego.service;

import com.wego.config.CacheNames;
import com.wego.dto.response.DirectionResult;
import com.wego.dto.response.PlaceDetails;
import com.wego.dto.response.PlaceSearchResult;
import com.wego.entity.TransportMode;
import com.wego.service.external.GoogleMapsClient;
import com.wego.service.external.GoogleMapsException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MapLookupServiceTest {

    private final GoogleMapsClient maps = mock(GoogleMapsClient.class);
    private final MapLookupService lookups = new MapLookupService(maps,
            new ConcurrentMapCacheManager(CacheNames.PLACES, CacheNames.DIRECTIONS));

    @Test
    @DisplayName("the same search is asked once; a point that differs past the fourth decimal is the same search")
    void search_keptOnce() {
        List<PlaceSearchResult> found = List.of(mock(PlaceSearchResult.class));
        when(maps.searchPlaces("拉麵", 35.68951, 139.69171, 1500)).thenReturn(found);

        assertThat(lookups.searchPlaces("拉麵", 35.68951, 139.69171, 1500)).isSameAs(found);
        assertThat(lookups.searchPlaces("拉麵", 35.68949, 139.69173, 1500)).isSameAs(found);

        verify(maps, times(1)).searchPlaces(any(), anyDouble(), anyDouble(), anyInt());
    }

    @Test
    @DisplayName("another query, point or radius is another search")
    void search_anotherQuestion() {
        lookups.searchPlaces("拉麵", 35.6895, 139.6917, 1500);
        lookups.searchPlaces("咖啡", 35.6895, 139.6917, 1500);
        lookups.searchPlaces("拉麵", 35.6995, 139.6917, 1500);
        lookups.searchPlaces("拉麵", 35.6895, 139.6917, 3000);

        verify(maps, times(4)).searchPlaces(any(), anyDouble(), anyDouble(), anyInt());
    }

    @Test
    @DisplayName("a place's details and a way between two points are kept the same way")
    void detailsAndDirections_kept() {
        PlaceDetails details = mock(PlaceDetails.class);
        DirectionResult way = mock(DirectionResult.class);
        when(maps.getPlaceDetails("ChIJ-temple")).thenReturn(details);
        when(maps.getDirections(35.1, 139.1, 35.2, 139.2, TransportMode.WALKING)).thenReturn(way);

        assertThat(lookups.placeDetails("ChIJ-temple")).isSameAs(details);
        assertThat(lookups.placeDetails("ChIJ-temple")).isSameAs(details);
        assertThat(lookups.directions(35.1, 139.1, 35.2, 139.2, TransportMode.WALKING)).isSameAs(way);
        assertThat(lookups.directions(35.1, 139.1, 35.2, 139.2, TransportMode.WALKING)).isSameAs(way);
        lookups.directions(35.1, 139.1, 35.2, 139.2, TransportMode.DRIVING);

        verify(maps, times(1)).getPlaceDetails(any());
        verify(maps, times(2)).getDirections(anyDouble(), anyDouble(), anyDouble(), anyDouble(), any());
    }

    @Test
    @DisplayName("a failure is not kept: the next question asks again")
    void failure_notKept() {
        PlaceDetails details = mock(PlaceDetails.class);
        when(maps.getPlaceDetails("ChIJ-temple"))
                .thenThrow(GoogleMapsException.apiError("down"))
                .thenReturn(details);

        assertThatThrownBy(() -> lookups.placeDetails("ChIJ-temple")).isInstanceOf(GoogleMapsException.class);
        assertThat(lookups.placeDetails("ChIJ-temple")).isSameAs(details);
    }

    @Test
    @DisplayName("without the cache every question goes to the map service")
    void noCache() {
        CacheManager none = mock(CacheManager.class);
        MapLookupService uncached = new MapLookupService(maps, none);

        uncached.placeDetails("ChIJ-temple");
        uncached.placeDetails("ChIJ-temple");

        verify(maps, times(2)).getPlaceDetails("ChIJ-temple");
    }
}
