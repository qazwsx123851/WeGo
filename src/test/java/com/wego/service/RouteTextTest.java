package com.wego.service;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.entity.TransportMode;
import com.wego.entity.TransportSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RouteText")
class RouteTextTest {

    private ActivityResponse arrival(TransportMode mode, Integer minutes, Integer meters, TransportSource source) {
        return ActivityResponse.builder().transportMode(mode).transportDurationMinutes(minutes)
                .transportDistanceMeters(meters).transportSource(source).build();
    }

    @Test
    @DisplayName("legTo: the way of travelling, the minutes, and the distance when it is known")
    void legTo_words() {
        RouteText.Leg walk = RouteText.legTo(arrival(TransportMode.WALKING, 6, 450, TransportSource.GOOGLE_API));
        assertThat(walk).isEqualTo(new RouteText.Leg("walk", "步行 6 分，450 m", false));

        assertThat(RouteText.legTo(arrival(TransportMode.TRANSIT, 25, null, TransportSource.GOOGLE_API)).text())
                .isEqualTo("大眾運輸 25 分");
        assertThat(RouteText.legTo(arrival(TransportMode.DRIVING, 70, 0, null)).text()).isEqualTo("開車 70 分");
        assertThat(RouteText.legTo(arrival(TransportMode.FLIGHT, 210, 2100000, TransportSource.MANUAL)))
                .isEqualTo(new RouteText.Leg("plane", "飛機 210 分，2100 km", false));
    }

    @Test
    @DisplayName("legTo: a time from the straight-line distance is an estimate")
    void legTo_estimated() {
        assertThat(RouteText.legTo(arrival(TransportMode.WALKING, 18, 1400, TransportSource.HAVERSINE)).estimated()).isTrue();
        assertThat(RouteText.legTo(arrival(TransportMode.WALKING, 18, 1400, TransportSource.MANUAL)).estimated()).isFalse();
    }

    @Test
    @DisplayName("legTo: nothing to say without a way of travelling or a duration")
    void legTo_nothing() {
        assertThat(RouteText.legTo(arrival(null, 10, 500, null))).isNull();
        assertThat(RouteText.legTo(arrival(TransportMode.NOT_CALCULATED, 10, 500, null))).isNull();
        assertThat(RouteText.legTo(arrival(TransportMode.WALKING, null, 500, null))).isNull();
    }

    @Test
    @DisplayName("distance: metres under a kilometre, then kilometres with at most one decimal")
    void distance() {
        assertThat(RouteText.distance(0)).isEqualTo("0 m");
        assertThat(RouteText.distance(999)).isEqualTo("999 m");
        assertThat(RouteText.distance(1000)).isEqualTo("1 km");
        assertThat(RouteText.distance(1240)).isEqualTo("1.2 km");
        assertThat(RouteText.distance(1250)).isEqualTo("1.3 km");
        assertThat(RouteText.distance(65500)).isEqualTo("65.5 km");
        assertThat(RouteText.distance(20000)).isEqualTo("20 km");
    }

    @Test
    @DisplayName("nameOf: the place's name, or a stand-in when it has none")
    void nameOf() {
        assertThat(RouteText.nameOf(ActivityResponse.builder().place(PlaceResponse.builder().name("淺草寺").build()).build()))
                .isEqualTo("淺草寺");
        assertThat(RouteText.nameOf(ActivityResponse.builder().place(PlaceResponse.builder().name(" ").build()).build()))
                .isEqualTo(RouteText.UNNAMED);
        assertThat(RouteText.nameOf(ActivityResponse.builder().build())).isEqualTo(RouteText.UNNAMED);
    }

    @Test
    @DisplayName("stay: the minutes, or nothing without a duration")
    void stay() {
        assertThat(RouteText.stay(90)).isEqualTo("停留 90 分");
        assertThat(RouteText.stay(0)).isNull();
        assertThat(RouteText.stay(null)).isNull();
    }
}
